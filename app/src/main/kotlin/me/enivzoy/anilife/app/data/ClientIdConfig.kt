package me.enivzoy.anilife.app.data

import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException

internal fun configuredClientId(key: String): String {
	val environment = System.getenv(key)?.trim().orEmpty()
	if (environment.isNotBlank()) return environment
	val files = buildList {
		add(File(System.getProperty("user.dir"), ".env"))
		if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
			val local = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(::File)
			if (local != null) add(File(local, "AniLife/.env"))
		}
	}
	return readClientIdFromFiles(key, files)
}

internal fun readClientIdFromFiles(key: String, files: List<File>): String {
	for (file in files.distinct()) {
		val lines = try {
			Files.readAllLines(file.toPath())
		} catch (_: NoSuchFileException) {
			continue
		}
		val value = lines.firstOrNull { it.trimStart().startsWith("$key=") }
			?.substringAfter('=')?.trim()?.trim('"', '\'')
		if (!value.isNullOrBlank()) return value
	}
	return ""
}
