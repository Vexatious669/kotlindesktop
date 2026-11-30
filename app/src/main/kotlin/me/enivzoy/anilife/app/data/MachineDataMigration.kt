package me.enivzoy.anilife.app.data

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.SimpleFileVisitor
import java.nio.file.FileVisitResult
import java.nio.file.attribute.BasicFileAttributes

internal fun migrateMachineData(roaming: Path, local: Path) {
	val source = roaming.toAbsolutePath().normalize()
	val target = local.toAbsolutePath().normalize()
	if (source == target) return
	if (source.startsWith(target) || target.startsWith(source)) throw IOException("Migration roots overlap")
	Files.createDirectories(target)
	FileChannel.open(target.resolve(".machine-data-migration.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
		val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
			?: throw IOException("Machine data migration is already running")
		lock.use { copyMachineData(source, target) }
	}
}

private fun machineFileAttributes(path: Path): BasicFileAttributes? = try {
	Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
} catch (_: NoSuchFileException) {
	null
}

private fun copyMachineData(roaming: Path, local: Path) {
	val marker = local.resolve(".machine-data-migrated")
	val markerAttributes = machineFileAttributes(marker)
	if (markerAttributes != null) {
		if (!markerAttributes.isRegularFile || markerAttributes.isSymbolicLink) throw IOException("Invalid migration marker: $marker")
		return
	}
	val entries = listOf("runtime", "disco", "buckshot_ost.mp3", "bin/yt-dlp.exe")
	for (entry in entries) {
		val source = roaming.resolve(entry)
		if (machineFileAttributes(source) == null) continue
		Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
			override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
				val target = local.resolve(roaming.relativize(dir))
				if (Files.isSymbolicLink(target)) throw IOException("Migration destination is a symbolic link: $target")
				Files.createDirectories(target)
				return FileVisitResult.CONTINUE
			}

			override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
				if (!attrs.isRegularFile || attrs.isSymbolicLink) throw IOException("Cannot migrate non-regular file: $file")
				val target = local.resolve(roaming.relativize(file))
				var parent = target.parent
				while (parent != null && parent.startsWith(local)) {
					if (Files.isSymbolicLink(parent)) throw IOException("Migration destination is a symbolic link: $parent")
					parent = parent.parent
				}
				val existing = machineFileAttributes(target)
				if (existing != null) {
					if (!existing.isRegularFile || existing.isSymbolicLink) throw IOException("Invalid migration destination: $target")
					return FileVisitResult.CONTINUE
				}
				Files.createDirectories(target.parent)
				val temporary = Files.createTempFile(target.parent, ".anilife-migrate-", ".tmp")
				try {
					Files.copy(file, temporary, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
					try {
						Files.move(temporary, target)
					} catch (_: FileAlreadyExistsException) {
						// Another instance has already migrated this file.
					}
				} finally {
					Files.deleteIfExists(temporary)
				}
				return FileVisitResult.CONTINUE
			}
		})
	}
	Files.createDirectories(local)
	try {
		Files.createFile(marker)
	} catch (_: FileAlreadyExistsException) {
		// Another instance completed the same migration.
	}
}
