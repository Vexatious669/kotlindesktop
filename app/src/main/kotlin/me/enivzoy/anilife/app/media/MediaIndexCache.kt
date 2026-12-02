package me.enivzoy.anilife.app.media

import me.enivzoy.anilife.app.data.portableUserDataDirectory
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * On-disk cache for the mutable pointer and immutable releases.
 *
 * The pointer is written only after the release manifest it names has been verified. Release
 * files are content-addressed and are verified again when read, so a partially written or
 * externally modified cache cannot be promoted to an active release.
 */
class MediaIndexCache(private val root: Path = defaultRoot().toPath()) {
    private val pointerFile: Path = root.resolve("pointer.json")
    private val releasesRoot: Path = root.resolve("releases")

    fun readPointer(): ByteArray? {
        val size = try {
            if (Files.isRegularFile(pointerFile)) Files.size(pointerFile) else return null
        } catch (_: Exception) {
            return null
        }
        if (size > MAX_POINTER_BYTES) return null
        return readFile(pointerFile)
    }

    fun writePointer(raw: ByteArray) = writeAtomic(pointerFile, raw)

    fun readReleaseManifest(releaseId: String, expectedSha256: String): ByteArray? {
        require(MediaIndexContract.isReleaseId(releaseId)) { "Invalid release id." }
        val file = releaseRoot(releaseId).resolve("manifest.json")
        val size = try {
            if (Files.isRegularFile(file)) Files.size(file) else return null
        } catch (_: Exception) {
            return null
        }
        if (size > MAX_MANIFEST_BYTES) return null
        val bytes = readFile(file) ?: return null
        if (MediaIndexContract.sha256Hex(bytes) != expectedSha256) {
            deleteQuietly(file)
            return null
        }
        return bytes
    }

    fun writeReleaseManifest(releaseId: String, raw: ByteArray, expectedSha256: String) {
        require(MediaIndexContract.sha256Hex(raw) == expectedSha256) {
            "Refusing to cache a release manifest with the wrong hash."
        }
        writeAtomic(releaseRoot(releaseId).resolve("manifest.json"), raw)
    }

    fun readVerified(releaseId: String, path: String, sha256: String, bytes: Long): ByteArray? {
        require(MediaIndexContract.isReleaseId(releaseId)) { "Invalid release id." }
        val file = MediaIndexContract.resolveWithin(releaseRoot(releaseId), path)
        val size = try {
            if (Files.isRegularFile(file)) Files.size(file) else return null
        } catch (_: Exception) {
            return null
        }
        if (size != bytes) {
            deleteQuietly(file)
            return null
        }
        val existing = readFile(file) ?: return null
        if (existing.size.toLong() != bytes || MediaIndexContract.sha256Hex(existing) != sha256) {
            deleteQuietly(file)
            return null
        }
        return existing
    }

    fun writeVerified(
        releaseId: String,
        path: String,
        sha256: String,
        bytes: Long,
        raw: ByteArray,
    ) {
        require(MediaIndexContract.isReleaseId(releaseId)) { "Invalid release id." }
        require(raw.size.toLong() == bytes) { "Refusing to cache a file with the wrong size." }
        require(MediaIndexContract.sha256Hex(raw) == sha256) {
            "Refusing to cache a file with the wrong hash."
        }
        writeAtomic(MediaIndexContract.resolveWithin(releaseRoot(releaseId), path), raw)
    }

    fun cachedReleaseIds(): List<String> {
        if (!Files.isDirectory(releasesRoot)) return emptyList()
        return Files.list(releasesRoot).use { stream ->
            stream.filter { Files.isDirectory(it) }
                .map { it.fileName.toString() }
                .filter(MediaIndexContract::isReleaseId)
                .sorted()
                .toList()
        }
    }

    internal fun cacheRoot(): Path = root

    fun pruneReleases(keep: Set<String>) {
        if (!Files.isDirectory(releasesRoot)) return
        val stale = Files.list(releasesRoot).use { stream ->
            stream.filter { Files.isDirectory(it) }
                .map { it.fileName.toString() }
                .filter(MediaIndexContract::isReleaseId)
                .filter { it !in keep }
                .toList()
        }
        stale.forEach { releaseId ->
            deleteRecursively(MediaIndexContract.resolveWithin(releasesRoot, releaseId))
        }
    }

    private fun releaseRoot(releaseId: String): Path =
        MediaIndexContract.resolveWithin(releasesRoot, releaseId)

    private fun readFile(path: Path): ByteArray? = try {
        if (Files.isRegularFile(path)) Files.readAllBytes(path) else null
    } catch (_: Exception) {
        null
    }

    private fun writeAtomic(target: Path, raw: ByteArray) {
        val parent = target.parent ?: throw IllegalArgumentException("Cache target has no parent: $target")
        Files.createDirectories(parent)
        val temporary = parent.resolve("${target.fileName}.${UUID.randomUUID()}.tmp")
        try {
            Files.write(temporary, raw)
            try {
                Files.move(
                    temporary,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun deleteQuietly(path: Path) {
        try {
            Files.deleteIfExists(path)
        } catch (_: Exception) {
            // A cache file that cannot be removed is retried on the next read.
        }
    }

    private fun deleteRecursively(directory: Path) {
        if (!Files.exists(directory) || Files.isSymbolicLink(directory)) return
        Files.walk(directory).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { entry ->
                try {
                    Files.deleteIfExists(entry)
                } catch (_: Exception) {
                    // Best-effort retention. An undeletable old release only costs disk space.
                }
            }
        }
    }

    companion object {
        private const val MAX_POINTER_BYTES = 1L * 1024 * 1024
        private const val MAX_MANIFEST_BYTES = 8L * 1024 * 1024
        fun defaultRoot(): File = File(portableUserDataDirectory(), "media-index")
    }
}