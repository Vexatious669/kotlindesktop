package me.enivzoy.anilife.app.data

import java.nio.file.Files
import java.nio.file.Path

internal object CaveDownloadArea {
	private const val MARKER = ".anilife-collection"
	private const val FOLDER = "Anime Collection"

	fun prepare(downloadRoot: Path): Path {
		val root = downloadRoot.toAbsolutePath().normalize().resolve(FOLDER)
		Files.createDirectories(root)
		val marker = root.resolve(MARKER)
		if (!Files.exists(marker)) {
			require(Files.list(root).use { !it.findAny().isPresent }) {
				"The Anime Collection folder already contains files. Choose a different download folder before using Cave downloads."
			}
			Files.createFile(marker)
		}
		require(Files.isRegularFile(marker)) { "Couldn't identify the Cave download folder." }
		return root
	}

	fun contains(path: Path): Boolean {
		var current: Path? = path.toRealPath()
		while (current != null) {
			if (Files.isRegularFile(current.resolve(MARKER))) return true
			current = current.parent
		}
		return false
	}
}
