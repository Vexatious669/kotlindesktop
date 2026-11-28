package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DownloadCoverStorageTest {
	@Test
	fun keepsCoversInTheSeriesResourcesFolder() {
		val root = Files.createTempDirectory("anilife-cover-test")
		try {
			val series = DownloadCoverStore.seriesDirectory(root, "A Series")

			assertEquals(series.resolve("Resources").resolve("Covers"), DownloadCoverStore.coverDirectory(series))
			assertEquals("A Series", series.fileName.toString())
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun importsAndSelectsCustomImageWithinSeriesCoverFolder() {
		val root = Files.createTempDirectory("anilife-cover-test")
		try {
			val series = DownloadCoverStore.seriesDirectory(root, "A Series")
			val source = root.resolve("custom.png").also { Files.write(it, byteArrayOf(1, 2, 3)) }

			val imported = DownloadCoverStore.importCover(series, source)

			assertTrue(imported.parent == DownloadCoverStore.coverDirectory(series))
			assertEquals(imported, DownloadCoverStore.selectedCover(series))
			assertEquals(listOf(imported), DownloadCoverStore.listCovers(series))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun rejectsUnsupportedImagesAndSelectionsOutsideTheCoverFolder() {
		val root = Files.createTempDirectory("anilife-cover-test")
		try {
			val series = DownloadCoverStore.seriesDirectory(root, "A Series")
			val invalidImage = root.resolve("cover.txt").also { Files.writeString(it, "not an image") }
			val outsideImage = root.resolve("cover.png").also { Files.write(it, byteArrayOf(1)) }

			assertFailsWith<IllegalArgumentException> { DownloadCoverStore.importCover(series, invalidImage) }
			assertFailsWith<IllegalArgumentException> { DownloadCoverStore.selectCover(series, outsideImage) }
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
