package me.enivzoy.anilife.app.thumbnails

import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.jupiter.api.io.TempDir

class ThumbnailRepositoryTest {
    @TempDir
    lateinit var root: Path

    @Test
    fun repeatedPrepareStartsOnlyOneGeneratorPerMedia() {
        val file = Files.createTempFile(root, "episode", ".mp4")
        val media = localMedia(file)
        val producer = FakeProducer(blockUntilRelease = true, complete = true)
        val repository = repository(producer)
        try {
            repository.prepare(media, 0)
            repository.prepare(media, 0)
            repository.prepare(media, 0)
            await(timeoutMs = 5_000) { producer.calls.get() >= 1 }
            Thread.sleep(150)
            assertEquals(1, producer.calls.get())
            producer.release.complete(Unit)
            await { repository.timelinesState.value[media.fingerprint]?.index?.complete == true }
            assertEquals(1, repository.timelinesState.value[media.fingerprint]?.index?.entries?.size)
        } finally {
            repository.close()
        }
    }

    @Test
    fun completedDiskIndexIsReusedWithoutGeneration() {
        val file = Files.createTempFile(root, "episode", ".mp4")
        val media = localMedia(file)
        val firstProducer = FakeProducer(complete = true)
        val first = repository(firstProducer)
        try {
            first.prepare(media, 0)
            await { first.timelinesState.value[media.fingerprint]?.index?.complete == true }
            assertEquals(1, firstProducer.calls.get())
        } finally {
            first.close()
        }
        val secondProducer = FakeProducer(complete = true)
        val second = repository(secondProducer)
        try {
            second.prepare(media, 0)
            await { second.timelinesState.value[media.fingerprint]?.index?.entries?.isNotEmpty() == true }
            assertEquals(0, secondProducer.calls.get())
        } finally {
            second.close()
        }
    }

    @Test
    fun cancellingPreparationCancelsTheGenerator() {
        val file = Files.createTempFile(root, "episode", ".mp4")
        val media = localMedia(file)
        val producer = FakeProducer(blockUntilRelease = true, complete = true)
        val repository = repository(producer)
        try {
            repository.prepare(media, 0)
            await { producer.calls.get() == 1 }
            repository.cancel(media.fingerprint)
            await { producer.cancelled.isCompleted }
        } finally {
            repository.close()
        }
    }

    @Test
    fun cachedSpriteSheetDecodesWithoutStartingAGenerator() {
        val fingerprint = "f".repeat(64)
        val directory = Files.createDirectories(root.resolve(fingerprint))
        val image = BufferedImage(812, 462, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = Color(32, 80, 160)
            fillRect(0, 0, image.width, image.height)
            dispose()
        }
        ImageIO.write(image, "jpg", directory.resolve("sheet-000.jpg").toFile())
        val entry = ThumbnailEntry(12_000, 0, 2, 2, 160, 90)
        val index = ThumbnailIndex(
            fingerprint = fingerprint,
            durationMs = 60_000,
            generatedAt = 1,
            complete = true,
            sheets = listOf(ThumbnailSheetInfo(0, "sheet-000.jpg", 812, 462)),
            entries = listOf(entry),
        )
        ThumbnailDiskCache(root.toFile()).save(index, directory)
        val producer = FakeProducer(complete = true)
        val repository = repository(producer)
        try {
            val media = ThumbnailMedia(
                fingerprint, null, "https://example.test/episode.mp4", emptyMap(), 60_000,
                null, "mp4", "provider", "server", "Sub", "Episode", 1.0, 1L,
            )
            repository.prepare(media, 0)
            await { repository.timelinesState.value[fingerprint]?.index?.entries?.isNotEmpty() == true }
            await {
                repository.ensureSheet(fingerprint, entry)
                repository.image(fingerprint, entry)?.width == 812
            }
            assertNotNull(repository.image(fingerprint, entry))
            assertEquals(0, producer.calls.get())
        } finally {
            repository.close()
        }
    }

    @Test
    fun rapidRemoteWindowRequestsCoalesceIntoOneWindow() {
        val fingerprint = "e".repeat(64)
        val media = ThumbnailMedia(
            fingerprint, null, "https://example.test/episode.mp4", emptyMap(), 600_000,
            null, "mp4", "provider", "server", "Sub", "Episode", 1.0, 1L,
        )
        val producer = FakeProducer(complete = false)
        val repository = repository(producer)
        try {
            repository.prepare(media, 0)
            await { repository.timelinesState.value[fingerprint]?.index?.windows?.isNotEmpty() == true }
            repeat(12) { repository.requestWindow(media, 500_000) }
            await(timeoutMs = 5_000) { producer.calls.get() == 2 }
            Thread.sleep(600)
            assertEquals(2, producer.calls.get())
            assertEquals(2, repository.timelinesState.value[fingerprint]?.index?.windows?.size)
        } finally {
            repository.close()
        }
    }

    @Test
    fun hoverFrameUsesAShortWindowAndAppendsAPreview() {
        val fingerprint = "d".repeat(64)
        val media = ThumbnailMedia(
            fingerprint, null, "https://example.test/episode.mp4", emptyMap(), 600_000,
            null, "mp4", "provider", "server", "Sub", "Episode", 1.0, 1L,
        )
        val producer = FakeProducer(complete = false)
        val repository = repository(producer)
        try {
            repository.prepare(media, 0)
            await { repository.timelinesState.value[fingerprint]?.index?.windows?.isNotEmpty() == true }
            repository.requestFrame(media, 500_000)
            await { producer.requests.size >= 2 }
            val frame = producer.requests.last()
            assertEquals(499_000L, frame.startMs)
            assertEquals(3_000L, frame.lengthMs)
            assertEquals("hover-frame", frame.sourceLabel)
            await {
                repository.timelinesState.value[fingerprint]?.index?.entries
                    ?.any { it.timestampMs == 499_000L } == true
            }
        } finally {
            repository.close()
        }
    }

    @Test
    fun remoteWindowIsBoundedAroundTheRequestedPosition() {
        val middle = remoteThumbnailWindow(1_800_000, 3_600_000)
        assertEquals(1_770_000, middle.startMs)
        assertEquals(1_860_000, middle.endMs)
        val end = remoteThumbnailWindow(3_590_000, 3_600_000)
        assertEquals(3_560_000, end.startMs)
        assertEquals(3_600_000, end.endMs)
        val unknownDuration = remoteThumbnailWindow(10_000, 0)
        assertEquals(0, unknownDuration.startMs)
        assertEquals(90_000, unknownDuration.endMs)
    }

    private fun repository(producer: FakeProducer): ThumbnailRepository =
        ThumbnailRepository(
            cache = ThumbnailDiskCache(root.toFile()),
            generator = producer,
            trackLoader = ThumbnailTrackLoader(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )

    private fun localMedia(path: Path): ThumbnailMedia = ThumbnailMedia(
        fingerprint = localThumbnailFingerprint(path),
        localPath = path,
        remoteUrl = null,
        headers = emptyMap(),
        durationMs = 60_000,
        providerTrack = null,
        format = "mp4",
        provider = "provider",
        server = "server",
        audio = "Sub",
        title = "Episode",
        episode = 1.0,
        seriesId = 1L,
    )

    private fun await(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        runBlocking {
            withTimeout(timeoutMs) {
                while (!condition()) delay(20)
            }
        }
    }

    private class FakeProducer(
        private val blockUntilRelease: Boolean = false,
        private val complete: Boolean,
    ) : ThumbnailProducer {
        val calls = AtomicInteger()
        val requests = java.util.Collections.synchronizedList(mutableListOf<ThumbnailGenerationRequest>())
        val release = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()

        override fun available(): Boolean = true

        override suspend fun generate(
            request: ThumbnailGenerationRequest,
            outputDirectory: Path,
            onSheet: suspend (GeneratedThumbnailSheet) -> Unit,
        ): ThumbnailGenerationResult {
            calls.incrementAndGet()
            requests += request
            try {
                if (blockUntilRelease) release.await()
                val id = request.sheetIdOffset
                val file = "sheet-%03d.jpg".format(id)
                Files.createDirectories(outputDirectory)
                Files.write(outputDirectory.resolve(file), byteArrayOf(1, 2, 3))
                val entry = ThumbnailEntry(request.startMs, id, 2, 2, 160, 90)
                val sheet = GeneratedThumbnailSheet(ThumbnailSheetInfo(id, file, 812, 462), listOf(entry))
                onSheet(sheet)
                return ThumbnailGenerationResult(listOf(sheet), complete)
            } catch (cancelledException: CancellationException) {
                cancelled.complete(Unit)
                throw cancelledException
            }
        }

        override fun destroyActive() = Unit
    }
}