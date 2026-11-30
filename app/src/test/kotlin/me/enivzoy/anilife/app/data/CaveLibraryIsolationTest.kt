package me.enivzoy.anilife.app.data

import me.enivzoy.anilife.core.model.AnimeCard
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CaveLibraryIsolationTest {
	@Test
	fun caveAndMainLibrariesPersistIndependently() {
		val root = Files.createTempDirectory("separate-libraries")
		try {
			val mainFile = root.resolve("library.properties").toFile()
			val caveFile = root.resolve("cave-library.properties").toFile()
			val main = LocalLibraryStore(mainFile)
			val cave = LocalLibraryStore(caveFile)
			val regular = AnimeCard(id = 1, title = "Regular")
			val adult = AnimeCard(id = 2, title = "Cave title", isAdult = true)
			main.add(regular)
			cave.add(adult)
			assertEquals(listOf(regular), LocalLibraryStore(mainFile).entries.value)
			assertEquals(listOf(adult), LocalLibraryStore(caveFile).entries.value)
			cave.remove(adult.id)
			assertTrue(LocalLibraryStore(caveFile).entries.value.isEmpty())
			assertEquals(listOf(regular), LocalLibraryStore(mainFile).entries.value)
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
