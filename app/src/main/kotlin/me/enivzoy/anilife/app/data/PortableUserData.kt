package me.enivzoy.anilife.app.data

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/** The root for portable user data. On other platforms each store retains its previous fallback. */
fun portableUserDataDirectory(continueLegacyFallback: Boolean = false): File = portableUserDataDirectory(
    System.getProperty("os.name"), System.getenv("APPDATA"), System.getenv("LOCALAPPDATA"),
    File(System.getProperty("user.home")), continueLegacyFallback,
)

internal fun portableUserDataDirectory(
    osName: String, roaming: String?, local: String?, home: File, continueLegacyFallback: Boolean = false,
): File {
    val base = if (osName.startsWith("Windows", ignoreCase = true)) {
        roaming?.takeIf(String::isNotBlank)?.let(::File) ?: File(home, "AppData/Roaming")
    } else {
        local?.takeIf(String::isNotBlank)?.let(::File)
            ?: if (continueLegacyFallback) home else File(home, ".local/share")
    }
    return File(base, "AniLife")
}

internal fun resolvePortableFontPath(path: String, osName: String, root: File): String {
    if (!osName.startsWith("Windows", ignoreCase = true)) return path
    val parts = path.replace('\\', '/').split('/')
    if (parts.size < 3 || !parts[parts.size - 3].equals("AniLife", true) ||
        !parts[parts.size - 2].equals("fonts", true) || parts.last().isBlank()) return path
    val portable = File(File(root, "fonts"), parts.last())
    return if (portable.isFile) portable.absolutePath else path
}

/**
 * Run before constructing any portable store, after obtaining the application single-instance lock.
 * An IOException means startup must not open these stores; retry on a subsequent launch. The
 * original files are never removed. Non-Windows systems do not run this migration.
 */
object PortableUserDataMigration {
    enum class Result { MIGRATED, ALREADY_MIGRATED, NOT_APPLICABLE }

    private const val MARKER = ".portable-data-migration-v1"
    private const val LOCK = ".portable-data-migration-v1.lock"
    private val files = setOf(
        "settings.properties", "library.properties", "continue.properties", "autodetect.properties",
        "downloads.properties", "notices.properties", "presets.json",
    )
    private val accountFile = Regex("anilist-(list|progress)-[0-9]+\\.properties")
    private val directories = setOf("providers", "fonts")

    @Synchronized
    @Throws(IOException::class)
    fun migrate(): Result {
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return Result.NOT_APPLICABLE
        val home = File(System.getProperty("user.home"))
        val local = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(::File)
        val legacyRoot = File(local ?: File(home, ".local/share"), "AniLife").toPath()
        val legacyContinue = if (local == null) File(home, "AniLife/continue.properties").toPath() else null
        return migrateRoots(legacyRoot, portableUserDataDirectory().toPath(), legacyContinue)
    }

    /** Explicit roots are useful for controlled recovery and testing; roots are AniLife directories. */
    @Synchronized
    @Throws(IOException::class)
    fun migrate(local: Path, roaming: Path): Result = migrateRoots(local, roaming, null)

    private fun migrateRoots(local: Path, roaming: Path, legacyContinue: Path?): Result {
        val source = local.toAbsolutePath().normalize()
        val target = roaming.toAbsolutePath().normalize()
        if (source.startsWith(target) || target.startsWith(source)) throw IOException("Migration roots overlap")
        Files.createDirectories(target)
        FileChannel.open(target.resolve(LOCK), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            val lock = try { channel.tryLock() } catch (e: java.nio.channels.OverlappingFileLockException) { null }
                ?: throw IOException("Portable data migration is already running")
            lock.use {
                val marker = target.resolve(MARKER)
                val markerAttributes = attributesOrNull(marker)
                if (markerAttributes != null) {
                    if (!markerAttributes.isRegularFile || markerAttributes.isSymbolicLink) throw IOException("Invalid migration marker: $marker")
                    return Result.ALREADY_MIGRATED
                }
                val sourceAttributes = attributesOrNull(source)
                if (sourceAttributes != null) {
                    if (!sourceAttributes.isDirectory || sourceAttributes.isSymbolicLink) throw IOException("Invalid migration source: $source")
                    Files.newDirectoryStream(source).use { entries ->
                        for (entry in entries) {
                            val name = entry.fileName.toString()
                            if (name in files || accountFile.matches(name)) copyFile(entry, target.resolve(name))
                            else if (name in directories) copyDirectory(entry, target.resolve(name))
                        }
                    }
                }
                if (legacyContinue != null && attributesOrNull(legacyContinue) != null) {
                    copyFile(legacyContinue, target.resolve("continue.properties"))
                }
                Files.createFile(marker)
                return Result.MIGRATED
            }
        }
    }

    private fun attributesOrNull(path: Path): BasicFileAttributes? = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    } catch (_: NoSuchFileException) {
        null
    }

    private fun copyDirectory(source: Path, target: Path) {
        val attributes = attributesOrNull(source) ?: throw IOException("Migration source disappeared: $source")
        if (!attributes.isDirectory || attributes.isSymbolicLink) throw IOException("Invalid migration directory: $source")
        val existing = attributesOrNull(target)
        if (existing == null) Files.createDirectory(target)
        else if (!existing.isDirectory || existing.isSymbolicLink) throw IOException("Invalid migration destination: $target")
        Files.newDirectoryStream(source).use { entries ->
            for (entry in entries) {
                val child = attributesOrNull(entry) ?: throw IOException("Migration source disappeared: $entry")
                if (child.isDirectory && !child.isSymbolicLink) copyDirectory(entry, target.resolve(entry.fileName))
                else copyFile(entry, target.resolve(entry.fileName))
            }
        }
    }

    private fun copyFile(source: Path, target: Path) {
        val before = attributesOrNull(source) ?: throw IOException("Migration source disappeared: $source")
        if (!before.isRegularFile || before.isSymbolicLink) throw IOException("Invalid migration file: $source")
        val existing = attributesOrNull(target)
        if (existing != null) {
            if (!existing.isRegularFile || existing.isSymbolicLink) throw IOException("Invalid migration destination: $target")
            return
        }
        val staged = Files.createTempFile(target.parent, ".portable-migration-", ".part")
        try {
            Files.copy(source, staged, java.nio.file.StandardCopyOption.REPLACE_EXISTING, NOFOLLOW_LINKS)
            val after = attributesOrNull(source) ?: throw IOException("Migration source disappeared: $source")
            if (!after.isRegularFile || after.isSymbolicLink || before.size() != after.size() || before.lastModifiedTime() != after.lastModifiedTime()) {
                throw IOException("Migration source changed during copy: $source")
            }
            try {
                Files.move(staged, target)
            } catch (_: FileAlreadyExistsException) {
                val destination = attributesOrNull(target)
                if (destination == null || !destination.isRegularFile || destination.isSymbolicLink) throw IOException("Invalid migration destination: $target")
            }
        } finally {
            Files.deleteIfExists(staged)
        }
    }
}
