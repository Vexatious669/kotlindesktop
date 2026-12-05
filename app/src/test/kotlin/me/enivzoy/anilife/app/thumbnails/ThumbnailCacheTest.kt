package me.enivzoy.anilife.app.thumbnails

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class ThumbnailCacheTest {
    @TempDir
    lateinit var root: Path

    private val fingerprint = "b".repeat(64)

    @Test
    fun indexAndSheetRoundTripThroughDisk() {
        val cache = ThumbnailDiskCache(root.toFile())
        val directory = cache.directory(fingerprint)!!
        val sheetBytes = byteArrayOf(1, 2, 3, 4)
        assertNotNull(cache.writeSheet(fingerprint, "sheet-000.jpg", sheetBytes))
        val index = ThumbnailIndex(
            fingerprint = fingerprint,
            durationMs = 60_000,
            generatedAt = 123,
            complete = false,
            sheets = listOf(ThumbnailSheetInfo(0, "sheet-000.jpg", 812, 462)),
            entries = listOf(ThumbnailEntry(0, 0, 2, 2, 160, 90), ThumbnailEntry(30_000, 0, 164, 2, 160, 90)),
            windows = listOf(ThumbnailWindow(0, 30_000)),
            source = "local",
        )
        cache.save(index, directory)
        val restored = cache.load(fingerprint)
        assertNotNull(restored)
        assertEquals(2, restored.entries.size)
        assertFalse(restored.complete)
        assertEquals(ThumbnailWindow(0, 30_000), restored.windows.single())
        assertEquals(sheetBytes.toList(), cache.readSheet(fingerprint, restored.sheets.single())?.toList())
    }

    @Test
    fun invalidVersionsAndOutOfBoundsCoordinatesAreRejected() {
        val cache = ThumbnailDiskCache(root.toFile())
        val directory = Files.createDirectories(root.resolve(fingerprint))
        Files.writeString(
            directory.resolve("index.json"),
            """{"version":99,"fingerprint":"$fingerprint","durationMs":1000,"generatedAt":0,"complete":true,"sheets":[{"id":0,"file":"sheet.jpg","width":100,"height":100}],"entries":[{"timestampMs":0,"sheetId":0,"x":0,"y":0,"width":10,"height":10}]}""",
        )
        assertNull(cache.load(fingerprint))

        val index = ThumbnailIndex(
            fingerprint = fingerprint,
            durationMs = 60_000,
            generatedAt = 0,
            complete = true,
            sheets = listOf(ThumbnailSheetInfo(0, "sheet.jpg", 100, 100)),
            entries = listOf(
                ThumbnailEntry(0, 0, 0, 0, 10, 10),
                ThumbnailEntry(10_000, 0, 95, 95, 10, 10),
                ThumbnailEntry(20_000, 7, 0, 0, 10, 10),
            ),
        )
        cache.save(index, directory)
        val restored = cache.load(fingerprint)
        assertNotNull(restored)
        assertEquals(listOf(0L), restored.entries.map(ThumbnailEntry::timestampMs))
    }

    @Test
    fun sheetNamesCannotEscapeTheMediaDirectory() {
        val cache = ThumbnailDiskCache(root.toFile())
        assertNull(cache.sheetFile(fingerprint, ThumbnailSheetInfo(0, "../escape.jpg", 10, 10)))
    }

    @Test
    fun cacheEvictsOldMediaDirectoriesButKeepsTheCurrentOne() {
        val cache = ThumbnailDiskCache(root.toFile(), maxBytes = 10, maxDirectories = 1)
        val oldFingerprint = "c".repeat(64)
        val newFingerprint = "d".repeat(64)
        val oldDirectory = cache.directory(oldFingerprint)!!
        val newDirectory = cache.directory(newFingerprint)!!
        cache.writeSheet(oldFingerprint, "sheet-000.jpg", ByteArray(20))
        cache.writeSheet(newFingerprint, "sheet-000.jpg", ByteArray(20))
        val old = ThumbnailIndex(
            oldFingerprint, 1_000, 0, true,
            listOf(ThumbnailSheetInfo(0, "sheet-000.jpg", 10, 10)),
            listOf(ThumbnailEntry(0, 0, 0, 0, 10, 10)),
        )
        val new = old.copy(fingerprint = newFingerprint, entries = listOf(ThumbnailEntry(0, 0, 0, 0, 10, 10)))
        cache.save(old, oldDirectory)
        Thread.sleep(20)
        cache.save(new, newDirectory)
        assertTrue(Files.exists(newDirectory.resolve("index.json")))
        assertFalse(Files.exists(oldDirectory))
    }
}