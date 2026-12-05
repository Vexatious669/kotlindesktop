package me.enivzoy.anilife.app.data

import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Comparator
import java.util.UUID

private val recapLogger = KotlinLogging.logger {}

internal data class RecapSummary(val count: Int, val bytes: Long) {
    fun label(): String = when {
        count == 0 -> "No generated recaps."
        bytes >= 1024L * 1024L * 1024L -> "$count recap${if (count == 1) "" else "s"} · %.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "$count recap${if (count == 1) "" else "s"} · %.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "$count recap${if (count == 1) "" else "s"} · ${bytes / 1024L} KB"
    }
}

internal data class RecapClearResult(val count: Int, val bytes: Long)

/**
 * Tracks recap files AniLife generated under the user's download folder. The index is kept
 * outside the download folder so changing the configured folder never hides old recaps.
 */
internal class RecapStore(private val file: File = indexFile()) {
    private val lock = Any()
    private val paths = linkedSetOf<Path>()

    init {
        load()
    }

    fun register(path: Path): Path {
        val normalized = path.toAbsolutePath().normalize()
        if (!isRecapFile(normalized)) return normalized
        synchronized(lock) {
            paths.add(normalized)
            write()
        }
        return normalized
    }

    fun list(): List<Path> = synchronized(lock) {
        pruneMissing()
        paths.toList()
    }

    fun summary(): RecapSummary = synchronized(lock) {
        pruneMissing()
        RecapSummary(paths.size, paths.sumOf { runCatching { Files.size(it) }.getOrDefault(0L) })
    }

    fun delete(path: Path): Boolean = synchronized(lock) {
        val normalized = path.toAbsolutePath().normalize()
        val known = paths.firstOrNull { localDownloadPathKey(it) == localDownloadPathKey(normalized) }
        if (known == null) return@synchronized false
        paths.remove(known)
        val deleted = runCatching { Files.deleteIfExists(known) }.getOrDefault(false)
        removeEmptyParents(known)
        write()
        deleted
    }

    fun clear(): RecapClearResult = synchronized(lock) {
        var count = 0
        var bytes = 0L
        val iterator = paths.iterator()
        while (iterator.hasNext()) {
            val path = iterator.next()
            iterator.remove()
            if (!isRecapFile(path)) continue
            val size = runCatching { Files.size(path) }.getOrDefault(0L)
            if (runCatching { Files.deleteIfExists(path) }.getOrDefault(false)) {
                count++
                bytes += size
                removeEmptyParents(path)
            }
        }
        write()
        RecapClearResult(count, bytes)
    }

    private fun load() {
        if (!file.isFile) return
        runCatching {
            file.readLines(Charsets.UTF_8).forEach { line ->
                val path = runCatching { Path.of(line.trim()) }.getOrNull() ?: return@forEach
                if (line.isNotBlank()) paths.add(path.toAbsolutePath().normalize())
            }
        }.onFailure { failure ->
            recapLogger.warn(failure) { "Could not read the recap index; ignoring it." }
        }
    }

    private fun pruneMissing() {
        if (paths.removeIf { !isRecapFile(it) }) write()
    }

    private fun write() {
        val target = file.absoluteFile
        val parent = target.parentFile ?: return
        runCatching {
            Files.createDirectories(parent.toPath())
            val temporary = File(parent, "${target.name}.${UUID.randomUUID()}.tmp")
            try {
                temporary.writeText(paths.joinToString("\n"), Charsets.UTF_8)
                try {
                    Files.move(
                        temporary.toPath(),
                        target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(temporary.toPath())
            }
        }.onFailure { failure ->
            recapLogger.warn(failure) { "Could not persist the recap index." }
        }
    }

    private fun removeEmptyParents(path: Path) {
        var parent = path.parent
        repeat(2) {
            val current = parent ?: return
            val empty = runCatching { Files.list(current).use { !it.findAny().isPresent } }.getOrDefault(false)
            if (!empty) return
            runCatching { Files.deleteIfExists(current) }
            parent = current.parent
        }
    }

    companion object {
        private fun isRecapFile(path: Path): Boolean =
            Files.isRegularFile(path) &&
                path.fileName?.toString()?.endsWith(".mp4", ignoreCase = true) == true &&
                path.parent?.fileName?.toString() == "Recaps"

        private fun indexFile(): File = File(portableUserDataDirectory(), "recaps.properties")
    }
}

internal val RecapStoreInstance: RecapStore by lazy {
    RecapStore().also { store -> store.cleanupLegacyDirectory() }
}

/** Removes hidden UUID-named recaps left by the pre-1.1.6 implementation. */
internal fun RecapStore.cleanupLegacyDirectory() {
    val legacy = dependencyDirectory().toPath().parent?.resolve("recap") ?: return
    if (!Files.isDirectory(legacy)) return
    runCatching {
        Files.list(legacy).use { entries ->
            entries.forEach { entry ->
                val name = entry.fileName.toString()
                if ((name.startsWith("recap-") && name.endsWith(".mp4")) || name.startsWith(".mashup-")) {
                    runCatching {
                        if (Files.isDirectory(entry)) {
                            Files.walk(entry).use { paths ->
                                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                            }
                        } else {
                            Files.deleteIfExists(entry)
                        }
                    }.onFailure { failure -> recapLogger.warn(failure) { "Could not remove legacy recap $entry" } }
                }
            }
        }
    }.onFailure { failure -> recapLogger.warn(failure) { "Could not scan the legacy recap directory." } }
}