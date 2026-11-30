package me.enivzoy.anilife.app.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.enivzoy.anilife.mpv.Event
import me.enivzoy.anilife.mpv.Mpv
import me.enivzoy.anilife.mpv.defaultPlayerOptions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MpvExternalAudioTest {
    @TempDir
    lateinit var root: Path

    @Test
    fun externalAudioIsAttachedToASeparateVideoStream() = runBlocking {
        val library = System.getenv("ANILIFE_TEST_MPV_LIBRARY")
        val ffmpegDir = System.getenv("ANILIFE_TEST_FFMPEG_DIR")
        assumeTrue(!library.isNullOrBlank() && !ffmpegDir.isNullOrBlank(), "Opt-in mpv/ffmpeg test")
        val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
        val ffmpeg = Path.of(ffmpegDir, "ffmpeg$suffix").toString()
        val video = root.resolve("video.mkv")
        val audio = root.resolve("audio.mka")
        capture(listOf(ffmpeg, "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=blue:s=320x180:r=24:d=1", "-c:v", "libx264", video.toString()))
        capture(listOf(ffmpeg, "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=1", "-c:a", "aac", audio.toString()))
        val options = defaultPlayerOptions().filterNot { it.first == "vo" || it.first == "ao" || it.first == "pause" } +
            listOf("vo" to "null", "ao" to "null", "pause" to "yes")
        val mpv = Mpv(libraryPath = library, initialOptions = options)
        try {
            val loaded = CompletableDeferred<Unit>()
            mpv.startEvents { event -> if (event is Event.FileLoaded) loaded.complete(Unit) }
            mpv.loadfile(video.toString())
            withTimeout(5_000) { loaded.await() }
            mpv.addExternalAudio(audio.toString())
            var aid: String? = null
            for (attempt in 0 until 20) {
                aid = mpv.getStringProperty("aid")
                if (aid != null && aid != "no") break
                delay(100)
            }
            assertTrue(aid != null && aid != "no", "Expected an external audio track, got aid=$aid")
        } finally {
            mpv.shutdown()
        }
    }

    private fun capture(command: List<String>) {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), "ffmpeg timed out")
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.exitValue(), output)
    }
}