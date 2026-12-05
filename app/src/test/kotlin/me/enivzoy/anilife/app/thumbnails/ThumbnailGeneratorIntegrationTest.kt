package me.enivzoy.anilife.app.thumbnails

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThumbnailGeneratorIntegrationTest {
    @TempDir
    lateinit var root: Path

    @Test
    fun oneFfmpegRunProducesTimestampedSpriteSheets() = runBlocking {
        val ffmpeg = ThumbnailTools.ffmpeg()
        assumeTrue(ffmpeg != null, "Managed FFmpeg is required")
        val tool = requireNotNull(ffmpeg)
        val sample = root.resolve("sample.mp4")
        val generated = ProcessBuilder(
            tool,
            "-hide_banner", "-loglevel", "error", "-y",
            "-f", "lavfi", "-i", "testsrc=duration=20:size=320x180:rate=30",
            "-c:v", "libx264", "-g", "60", "-pix_fmt", "yuv420p", sample.toString(),
        ).redirectErrorStream(true).start()
        assertEquals(0, generated.waitFor(), generated.inputStream.bufferedReader().readText())
        val output = Files.createDirectories(root.resolve("out"))
        val media = ThumbnailMedia(
            fingerprint = "a".repeat(64),
            localPath = sample,
            remoteUrl = null,
            headers = emptyMap(),
            durationMs = 20_000,
            providerTrack = null,
            format = "mp4",
            provider = "local",
            server = "local",
            audio = "Sub",
            title = "Sample",
            episode = 1.0,
            seriesId = 1L,
        )
        val sheets = mutableListOf<GeneratedThumbnailSheet>()
        val result = withTimeout(60_000) {
            ThumbnailGenerator(tool, ThumbnailTools.ffprobe()).generate(
                ThumbnailGenerationRequest(media, keyframesOnly = true, maxSheets = 4),
                output,
            ) { sheets += it }
        }
        assertTrue(result.complete)
        assertTrue(sheets.isNotEmpty())
        val entries = sheets.flatMap(GeneratedThumbnailSheet::entries).sortedBy(ThumbnailEntry::timestampMs)
        assertTrue(entries.size >= 8)
        assertEquals(0, entries.first().timestampMs)
        assertTrue(entries.any { it.timestampMs >= 10_000 })
        assertTrue(entries.all { it.x >= 0 && it.y >= 0 && it.width == 160 && it.height == 90 })
        assertTrue(sheets.all { Files.exists(output.resolve(it.sheet.file)) })
        assertTrue(Files.size(output.resolve(sheets.first().sheet.file)) > 0)
    }
}