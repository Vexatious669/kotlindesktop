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
        store.register(outside)

        assertEquals(setOf(first, second), store.list().toSet())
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