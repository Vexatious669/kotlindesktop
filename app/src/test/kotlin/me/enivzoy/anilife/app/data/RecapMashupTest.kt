package me.enivzoy.anilife.app.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RecapMashupTest {
    @TempDir lateinit var root: Path
    private val suffix = if (System.getProperty("os.name").startsWith("Windows", true)) ".exe" else ""
    private val runtime = dependencyDirectory().toPath().resolve("ffmpeg")
    private val ffmpeg get() = runtime.resolve("ffmpeg$suffix").toString()
    private val ffprobe get() = runtime.resolve("ffprobe$suffix").toString()

    @Test
    fun preflightUsesOverrideAndRejectsMissingTools() {
        val old = System.getProperty("AniLife.ffmpeg.dir")
        try {
            System.setProperty("AniLife.ffmpeg.dir", root.toString())
            assertFailsWith<IllegalStateException> { RecapMashup.preflight() }
            assumeRuntime()
            System.setProperty("AniLife.ffmpeg.dir", runtime.toString())
            RecapMashup.preflight()
        } finally {
            if (old == null) System.clearProperty("AniLife.ffmpeg.dir") else System.setProperty("AniLife.ffmpeg.dir", old)
        }
    }

    @Test
    fun rendersInOrderWithFourOriginalAudioMomentsMusicAndSilentSource() = runBlocking {
        assumeRuntime()
        val blue = sample("blue.mp4", "blue", true, 260)
        val red = sample("red.mp4", "red", false, 260)
        val updates = mutableListOf<String>()
        val destination = root.resolve("recap.mp4")
        val output = withTimeout(240_000) { RecapMashup.render(listOf(blue, red), destination, updates::add) }
        try {
            assertTrue(Files.isRegularFile(output))
            assertEquals(root, output.parent)
            val duration = capture(listOf(ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "default=nw=1:nk=1", output.toString())).trim().toDouble()
            val one = 40.0 + 40.0 / RECAP_SPEED
            assertTrue(kotlin.math.abs(duration - 2 * one) < 1.0, "duration=$duration")
            val streams = capture(listOf(ffprobe, "-v", "error", "-show_entries", "stream=codec_type,width,height,sample_rate,channels", "-of", "default=nw=1", output.toString()))
            assertTrue("width=1280" in streams && "height=720" in streams && "sample_rate=48000" in streams && "channels=2" in streams, streams)
            assertTrue(updates.any { "episode 1 of 2" in it } && updates.any { "episode 2 of 2" in it } && updates.any { "Joining" in it } && updates.any { "Finalizing" in it }, updates.toString())
            val pcm = root.resolve("audio.raw")
            capture(listOf(ffmpeg, "-v", "error", "-y", "-i", output.toString(), "-vn", "-ac", "1", "-ar", "8000", "-f", "f32le", pcm.toString()))
            val samples = ByteBuffer.wrap(Files.readAllBytes(pcm)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            fun stats(second: Int): Pair<Double, Double> {
                var energy = 0.0; var re = 0.0; var im = 0.0
                for (i in 0 until 8000) {
                    val x = samples.get(second * 8000 + i).toDouble()
                    energy += x * x
                    val angle = 2 * PI * 880 * i / 8000
                    re += x * cos(angle); im += x * sin(angle)
                }
                return sqrt(energy / 8000) to (2 * sqrt(re * re + im * im) / 8000)
            }
            val first = (0 until 50).map(::stats)
            val second = (53 until 101).map(::stats)
            assertTrue(first.count { it.second > 0.025 } >= 32, "Expected ~40s original tone: $first")
            assertTrue(first.count { it.second < 0.01 && it.first > 0.005 } >= 3, "Expected background music: $first")
            assertTrue(second.count { it.first < 0.002 } >= 30, "Expected silent original moments: $second")
            assertTrue(second.count { it.first > 0.005 } >= 3, "Expected music between moments: $second")
            val firstFrame = root.resolve("first.rgb")
            val lastFrame = root.resolve("last.rgb")
            frame(output, 5, firstFrame); frame(output, 60, lastFrame)
            val before = Files.readAllBytes(firstFrame).map { it.toInt() and 255 }
            val after = Files.readAllBytes(lastFrame).map { it.toInt() and 255 }
            assertTrue(before[2] > before[0] && after[0] > after[2], "Episode order is wrong: $before $after")
        } finally { Files.deleteIfExists(output) }
    }

    @Test
    fun rejectsInvalidAndShortEpisodesWithoutPublishing() = runBlocking {
        assumeRuntime()
        val destination = root.resolve("bad-recap.mp4")
        assertFailsWith<IllegalArgumentException> { RecapMashup.render(emptyList(), destination) {} }
        assertFailsWith<IllegalArgumentException> { RecapMashup.render(listOf(root.resolve("missing")), destination) {} }
        val short = sample("short.mp4", "blue", false, 219)
        assertFailsWith<IllegalArgumentException> { RecapMashup.render(listOf(short), destination) {} }
        val bad = Files.writeString(root.resolve("bad.mp4"), "not a video")
        assertFailsWith<IllegalStateException> { RecapMashup.render(listOf(bad), destination) {} }
        assertFalse(Files.exists(destination))
    }

    @Test
    fun cancellationTerminatesRenderAndCleansArtifacts() = runBlocking {
        assumeRuntime()
        val input = sample("long.mp4", "blue", true, 260)
        val destination = root.resolve("cancelled-recap.mp4")
        val rendering = CompletableDeferred<Unit>()
        val job = launch { RecapMashup.render(listOf(input), destination) { if (it.startsWith("Rendering")) rendering.complete(Unit) } }
        withTimeout(30_000) { rendering.await() }
        delay(300)
        withTimeout(30_000) { job.cancelAndJoin() }
        assertFalse(Files.exists(destination))
        val workLeftovers = Files.list(root).use { entries ->
            entries.anyMatch { it.fileName.toString().startsWith(".mashup-") }
        }
        assertFalse(workLeftovers)
    }

    @Test
    fun recapDestinationIsReadableUniqueAndSanitized() {
        val now = LocalDateTime.of(2026, 12, 5, 14, 30, 0)
        val first = recapDestination(root, "A/B: C?", now)
        assertEquals("A_B_ C_", first.parent.parent.fileName.toString())
        assertTrue(first.fileName.toString().startsWith("A_B_ C_ - Recap 2026-12-05 14.30.00"))
        Files.createDirectories(first.parent)
        Files.writeString(first, "x")
        val second = recapDestination(root, "A/B: C?", now)
        assertNotEquals(first, second)
        assertTrue(first.parent.fileName.toString() == "Recaps")
    }

    @Test
    fun successfulOutputsAreUniqueAndLeaveSourceUntouched() = runBlocking {
        assumeRuntime()
        val input = sample("source.mp4", "blue", false, 220)
        val original = Files.readAllBytes(input)
        val firstDestination = recapDestination(root, "Source")
        val first = withTimeout(120_000) { RecapMashup.render(listOf(input), firstDestination) {} }
        try {
            val secondDestination = recapDestination(root, "Source")
            val second = withTimeout(120_000) { RecapMashup.render(listOf(input), secondDestination) {} }
            try {
                assertTrue(first != second && Files.isRegularFile(first) && Files.isRegularFile(second))
                assertTrue(original.contentEquals(Files.readAllBytes(input)))
            } finally { Files.deleteIfExists(second) }
        } finally { Files.deleteIfExists(first) }
    }

    @Test
    fun existingOutputIsNotOverwrittenAtPublication() = runBlocking {
        assumeRuntime()
        val input = sample("collision.mp4", "blue", false, 220)
        val destination = root.resolve("collision-recap.mp4")
        assertFailsWith<java.nio.file.FileAlreadyExistsException> {
            withTimeout(120_000) {
                RecapMashup.render(listOf(input), destination) {
                    if (it.startsWith("Finalizing")) Files.writeString(destination, "existing recap")
                }
            }
        }
        assertEquals("existing recap", Files.readString(destination))
    }

    @Test
    fun callbackFailureBeforePublicationLeavesNoOutput() = runBlocking {
        assumeRuntime()
        val input = sample("finalize.mp4", "blue", false, 220)
        val destination = root.resolve("callback-recap.mp4")
        assertFailsWith<IllegalStateException> {
            withTimeout(120_000) { RecapMashup.render(listOf(input), destination) { if (it.startsWith("Finalizing")) error("callback failed") } }
        }
        assertFalse(Files.exists(destination))
    }

    private fun assumeRuntime() { assumeTrue(Files.isRegularFile(Path.of(ffmpeg)) && Files.isRegularFile(Path.of(ffprobe)), "Managed FFmpeg required") }
    private fun sample(name: String, color: String, audio: Boolean, duration: Int): Path {
        val path = root.resolve(name)
        val cmd = mutableListOf(ffmpeg, "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=$color:s=160x90:r=2:d=$duration")
        if (audio) cmd.addAll(listOf("-f", "lavfi", "-i", "sine=frequency=880:sample_rate=48000:duration=$duration", "-c:a", "aac"))
        cmd.addAll(listOf("-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", path.toString()))
        capture(cmd)
        return path
    }
    private fun frame(input: Path, at: Int, result: Path) {
        capture(listOf(ffmpeg, "-v", "error", "-y", "-ss", at.toString(), "-i", input.toString(), "-frames:v", "1", "-vf", "scale=1:1", "-f", "rawvideo", "-pix_fmt", "rgb24", result.toString()))
    }
    private fun capture(command: List<String>): String {
        val log = root.resolve("tool.log")
        val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start()
        try {
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), "Timed out: ${command.first()}")
            val output = Files.readString(log)
            assertEquals(0, process.exitValue(), output)
            return output
        } finally { if (process.isAlive) { process.destroyForcibly(); process.waitFor() } }
    }
}