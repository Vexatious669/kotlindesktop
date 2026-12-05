package me.enivzoy.anilife.app.thumbnails

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThumbnailCommandTest {
    private val generator = ThumbnailGenerator(ffmpeg = "ffmpeg", ffprobe = null)

    @Test
    fun remoteHlsCommandsAllowDisguisedSegmentExtensions() {
        val command = generator.buildCommand(
            executable = "ffmpeg",
            media = media("https://cdn.example/master.m3u8", "hls"),
            filter = "fps=1/10",
            outputPattern = "sheet-%03d.jpg",
            startMs = 0,
            lengthMs = 30_000,
            maxSheets = 2,
            skipNonKeyframes = false,
            sheetIdOffset = 0,
        )
        assertTrue(command.containsAll(listOf("-allowed_segment_extensions", "ALL", "-extension_picky", "0")))
        assertFalse(command.contains("-readrate"))
        assertFalse(command.contains("-threads"))
    }

    @Test
    fun resolvedVariantIsUsedInsteadOfTheMasterPlaylist() {
        val master = media("https://cdn.example/master.m3u8", "hls")
        val command = generator.buildCommand(
            executable = "ffmpeg",
            media = master.copy(resolvedUrl = "https://cdn.example/index-f3.m3u8"),
            filter = "fps=1/10",
            outputPattern = "sheet-%03d.jpg",
            startMs = 0,
            lengthMs = 6_000,
            maxSheets = 1,
            skipNonKeyframes = true,
            sheetIdOffset = 0,
        )
        assertTrue(command.contains("https://cdn.example/index-f3.m3u8"))
        assertFalse(command.contains("https://cdn.example/master.m3u8"))
        assertTrue(command.containsAll(listOf("-skip_frame", "nokey")))
    }

    @Test
    fun directRemoteCommandsDoNotPassHlsOptions() {
        val command = generator.buildCommand(
            executable = "ffmpeg",
            media = media("https://cdn.example/episode.mp4", "mp4"),
            filter = "fps=1/10",
            outputPattern = "sheet-%03d.jpg",
            startMs = 0,
            lengthMs = 30_000,
            maxSheets = 2,
            skipNonKeyframes = false,
            sheetIdOffset = 0,
        )
        assertFalse(command.contains("-allowed_segment_extensions"))
        assertFalse(command.contains("-extension_picky"))
    }

    private fun media(url: String, format: String) = ThumbnailMedia(
        fingerprint = "a".repeat(64),
        localPath = null,
        remoteUrl = url,
        headers = emptyMap(),
        durationMs = 60_000,
        providerTrack = null,
        format = format,
        provider = "provider",
        server = "server",
        audio = "Sub",
        title = "Episode",
        episode = 1.0,
        seriesId = 1L,
    )
}