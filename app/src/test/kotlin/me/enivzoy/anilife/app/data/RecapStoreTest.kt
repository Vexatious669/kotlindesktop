package me.enivzoy.anilife.app.data

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecapStoreTest {
    @TempDir lateinit var root: Path

    @Test
    fun tracksAndClearsOnlyGeneratedRecapFiles() {
        val store = RecapStore(root.resolve("recaps.properties").toFile())
        val recaps = Files.createDirectories(root.resolve("Series/Recaps"))
        val first = Files.writeString(recaps.resolve("Series - Recap 2026-12-05.mp4"), "first")
        val second = Files.writeString(recaps.resolve("Series - Recap 2026-12-06.mp4"), "second")
        val outside = Files.writeString(root.resolve("keep.mp4"), "keep")

        store.register(first)
        store.register(second)
        kotlin.test.assertFailsWith<IllegalArgumentException> { store.register(outside) }

        assertEquals(setOf(first, second), store.list().toSet())
        assertEquals(setOf(first, second), RecapStore(root.resolve("recaps.properties").toFile()).list().toSet())
        assertEquals(2, store.summary().count)
        assertEquals(11L, store.summary().bytes)

        val result = store.clear()
        assertEquals(2, result.count)
        assertEquals(11L, result.bytes)
        assertFalse(Files.exists(first))
        assertFalse(Files.exists(second))
        assertTrue(Files.exists(outside))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun legacyRecapsAreDiscoveredWithoutDeletingFiles() {
        val legacy = Files.createDirectories(root.resolve("legacy"))
        val old = Files.writeString(legacy.resolve("recap-12345678-1234-1234-1234-123456789abc.mp4"), "old")
        val unrelated = Files.writeString(legacy.resolve("recap-not-generated.mp4"), "keep")
        val workspace = Files.createDirectory(legacy.resolve(".mashup-active"))
        val store = RecapStore(root.resolve("index").toFile(), legacy)
        store.discoverLegacyRecaps()
        assertEquals(listOf(old), store.list())
        assertTrue(Files.exists(old))
        assertEquals(1, store.clear().count)
        assertFalse(Files.exists(old))
        assertTrue(Files.exists(unrelated))
        assertTrue(Files.exists(workspace))
    }

    @Test
    fun indexWriteFailureDoesNotDeleteOutput() {
        val notDirectory = Files.writeString(root.resolve("not-a-directory"), "x")
        val recap = Files.writeString(Files.createDirectories(root.resolve("Series/Recaps")).resolve("recap.mp4"), "video")
        val store = RecapStore(notDirectory.resolve("index").toFile())

        kotlin.test.assertFailsWith<java.io.IOException> { store.register(recap) }
        assertTrue(Files.exists(recap))
    }

    @Test
    fun invalidIndexIsReportedRatherThanOverwritten() {
        val index = root.resolve("index")
        Files.writeString(index, "invalid\u0000path")
        kotlin.test.assertFailsWith<java.nio.file.InvalidPathException> { RecapStore(index.toFile()) }
        assertEquals("invalid\u0000path", Files.readString(index))
    }

    @Test
    fun missingFilesArePrunedFromTheIndex() {
        val index = root.resolve("recaps.properties").toFile()
        val recaps = Files.createDirectories(root.resolve("Series/Recaps"))
        val file = Files.writeString(recaps.resolve("Series - Recap.mp4"), "x")
        RecapStore(index).register(file)
        Files.delete(file)

        val reopened = RecapStore(index)
        assertTrue(reopened.list().isEmpty())
        assertEquals(0, reopened.summary().count)
        assertFalse(index.readText().contains(file.toString()))
    }
}