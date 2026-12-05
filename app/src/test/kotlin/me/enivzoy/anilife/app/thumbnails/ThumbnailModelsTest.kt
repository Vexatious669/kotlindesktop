package me.enivzoy.anilife.app.thumbnails

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThumbnailModelsTest {
    private val fingerprint = "a".repeat(64)
    private val sheet = ThumbnailSheetInfo(0, "sheet-000.jpg", 812, 462)
    private val entries = listOf(
        ThumbnailEntry(0, 0, 2, 2, 160, 90),
        ThumbnailEntry(10_000, 0, 164, 2, 160, 90),
        ThumbnailEntry(20_000, 0, 2, 164, 160, 90),
    )

    @Test
    fun coveringLookupUsesTheLastOrCurrentCue() {
        val index = ThumbnailIndex(fingerprint, 60_000, 0, false, listOf(sheet), entries)
        assertEquals(10_000, index.frameAt(14_000)?.timestampMs)
        assertEquals(10_000, index.frameAt(16_000)?.timestampMs)
        assertNull(index.frameAt(-1_000))
        assertEquals(20_000, index.frameAt(99_000)?.timestampMs)
        assertNull(index.frameAt(99_000, 15_000))
        assertNull(ThumbnailIndex(fingerprint, 60_000, 0, false, listOf(sheet), emptyList()).frameAt(0))
    }

    @Test
    fun cueEndTimesPreventUsingTheNextCueEarly() {
        val cueSheet = ThumbnailSheetInfo(0, "sheet.jpg", 812, 462)
        val cues = listOf(
            ThumbnailEntry(0, 0, 2, 2, 160, 90, endMs = 10_000),
            ThumbnailEntry(20_000, 0, 164, 2, 160, 90, endMs = 30_000),
        )
        val index = ThumbnailIndex(fingerprint, 60_000, 0, false, listOf(cueSheet), cues)
        assertEquals(0, index.frameAt(9_000)?.timestampMs)
        assertEquals(0, index.frameAt(15_000, 15_000)?.timestampMs)
        assertNull(index.frameAt(15_000, 3_000))
        assertEquals(20_000, index.frameAt(25_000)?.timestampMs)
    }

    @Test
    fun spriteCellsFollowTheTileLayout() {
        val grid = SpriteGrid()
        assertEquals(812, grid.sheetWidth)
        assertEquals(462, grid.sheetHeight)
        assertEquals(ThumbnailCell(2, 2, 160, 90), grid.cell(0))
        assertEquals(ThumbnailCell(164, 2, 160, 90), grid.cell(1))
        assertEquals(ThumbnailCell(2, 94, 160, 90), grid.cell(5))
        assertEquals(ThumbnailCell(650, 370, 160, 90), grid.cell(24))
    }

    @Test
    fun webVttParsesRelativeSpritesAndXYWHCues() {
        val body = """
            WEBVTT

            00:00:00.000 --> 00:00:05.000
            sprites.jpg#xywh=0,0,160,90

            00:00:05.000 --> 00:00:10.000
            sprites.jpg#xywh=160,0,160,90

            00:01:01.500 --> 00:01:06.500
            https://cdn.example/other.jpg
        """.trimIndent()
        val cues = ThumbnailTrackParser.parseWebVtt(body, "https://cdn.example/tracks/thumb.vtt")
        assertEquals(3, cues.size)
        assertEquals("https://cdn.example/tracks/sprites.jpg", cues[0].url)
        assertEquals(0, cues[0].startMs)
        assertEquals(160, cues[1].x)
        assertEquals(61_500, cues[2].startMs)
        assertNull(cues[2].x)
    }

    @Test
    fun webVttAcceptsPixelFragmentsAndRejectsNonWebVttBodies() {
        val body = """
            WEBVTT

            00:00:00.000 --> 00:00:10.000
            sprites.jpg#xywh=pixel:10,20,160,90
        """.trimIndent()
        val cues = ThumbnailTrackParser.parseWebVtt(body, "https://cdn.example/thumb.vtt")
        assertEquals(1, cues.size)
        assertEquals(10, cues.single().x)
        assertEquals(20, cues.single().y)
        assertTrue(ThumbnailTrackParser.parseWebVtt("<html>error</html>", "https://cdn.example/thumb.vtt").isEmpty())
    }

    @Test
    fun webVttRejectsNonHttpImageUrls() {
        val body = """
            WEBVTT

            00:00:00.000 --> 00:00:10.000
            file:///tmp/sprite.jpg#xywh=0,0,160,90
        """.trimIndent()
        assertTrue(ThumbnailTrackParser.parseWebVtt(body, "https://cdn.example/thumb.vtt").isEmpty())
    }

    @Test
    fun providerHintsSupportVttSpriteMapsAndIgnorePlainThumbnails() {
        val vtt = ThumbnailTrackParser.hint(mapOf("url" to "https://cdn/thumb.vtt"))
        assertEquals(ThumbnailTrackKind.VTT, vtt?.kind)
        val sprite = ThumbnailTrackParser.hint(
            mapOf("url" to "https://cdn/sprite.jpg", "columns" to 5, "rows" to 4, "interval" to 10, "tileWidth" to 160),
        )
        assertEquals(ThumbnailTrackKind.SPRITE_SHEET, sprite?.kind)
        assertEquals(5, sprite?.columns)
        assertEquals(4, sprite?.rows)
        assertEquals(10_000L, sprite?.intervalMs)
        assertEquals(160, sprite?.tileWidth)
        assertNull(ThumbnailTrackParser.hint(mapOf("thumbnail" to "https://cdn/cover.jpg")))
    }

    @Test
    fun hlsImageStreamsExposePlaylistsAndTileLayouts() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=1920x1080
            video.m3u8
            #EXT-X-IMAGE-STREAM-INF:BANDWIDTH=12000,RESOLUTION=160x90,URI="images/thumbnails.m3u8"
        """.trimIndent()
        assertEquals(
            "https://cdn.example/show/images/thumbnails.m3u8",
            ThumbnailTrackParser.hlsImageStreamUri(master, "https://cdn.example/show/master.m3u8"),
        )
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:10
            #EXT-X-TILES:RESOLUTION=160x90,LAYOUT=5x4,DURATION=10.0
            #EXTINF:10.0,
            sheet-0.jpg
            #EXTINF:10.0,
            sheet-1.jpg
        """.trimIndent()
        val parsed = ThumbnailTrackParser.parseHlsImagePlaylist(playlist, "https://cdn.example/show/images/thumbnails.m3u8")
        assertEquals(2, parsed?.segments?.size)
        assertEquals(10_000L, parsed?.tiles?.intervalMs)
        assertEquals(5, parsed?.tiles?.columns)
        assertEquals(4, parsed?.tiles?.rows)
        assertEquals("https://cdn.example/show/images/sheet-1.jpg", parsed?.segments?.get(1)?.url)
    }

    @Test
    fun hlsMastersChooseTheLowestBandwidthVideoVariant() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="Japanese",DEFAULT=YES,URI="audio/ja/index.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=5500000,RESOLUTION=1920x1080,AUDIO="aac"
            index-f1.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720,AUDIO="aac"
            index-f2.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="aac"
            index-f3.m3u8
        """.trimIndent()
        val variants = ThumbnailTrackParser.parseHlsVariants(master, "https://cdn.example/show/master.m3u8")
        assertEquals(3, variants.size)
        val selected = variants.minByOrNull { it.bandwidth ?: Long.MAX_VALUE }
        assertEquals("https://cdn.example/show/index-f3.m3u8", selected?.url)
        assertEquals(800_000L, selected?.bandwidth)
        assertEquals(360, selected?.height)
    }

    @Test
    fun fingerprintsUseStableIdentityInsteadOfSignedUrls() {
        val first = remoteThumbnailFingerprint(1, 2.0, "provider", "server", "Sub", "hls", "Title")
        val second = remoteThumbnailFingerprint(1, 2.0, "provider", "server", "Sub", "hls", "Title")
        val other = remoteThumbnailFingerprint(1, 2.0, "provider", "server", "Dub", "hls", "Title")
        assertEquals(first, second)
        assertNotEquals(first, other)
        assertEquals(64, first.length)
    }

    @Test
    fun localFingerprintChangesWhenTheFileChanges() {
        val file = Files.createTempFile("anilife-thumb", ".mp4")
        try {
            Files.write(file, ByteArray(8) { 1 })
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(1_000_000))
            val first = localThumbnailFingerprint(file)
            assertEquals(first, localThumbnailFingerprint(file))
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(2_000_000))
            assertNotEquals(first, localThumbnailFingerprint(file))
        } finally {
            Files.deleteIfExists(file)
        }
    }
}