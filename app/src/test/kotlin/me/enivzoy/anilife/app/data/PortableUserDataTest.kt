package me.enivzoy.anilife.app.data

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import java.io.IOException

class PortableUserDataTest {
    private val root = Path.of("build", "portable-data-tests", UUID.randomUUID().toString()).toAbsolutePath()
    private val local = root.resolve("local")
    private val roaming = root.resolve("roaming")

    @AfterTest
    fun cleanup() { root.toFile().deleteRecursively() }

    private fun put(path: Path, value: String) {
        Files.createDirectories(path.parent)
        Files.writeString(path, value)
    }

    @Test
    fun pathsHonorWindowsRoamingAndPreviousNonWindowsFallbacks() {
        val home = File("home")
        assertEquals(File("roaming", "AniLife"), portableUserDataDirectory("Windows 11", "roaming", "local", home))
        assertEquals(File(home, "AppData/Roaming/AniLife"), portableUserDataDirectory("Windows", " ", "local", home))
        assertEquals(File("local", "AniLife"), portableUserDataDirectory("Linux", "roaming", "local", home))
        assertEquals(File(home, ".local/share/AniLife"), portableUserDataDirectory("Linux", null, null, home))
        assertEquals(File(home, "AniLife"), portableUserDataDirectory("Linux", null, null, home, true))
    }

    @Test
    fun copiesOnlySelectedDataAndNeverOverwritesOrDeletes() {
        put(local.resolve("settings.properties"), "old settings")
        put(roaming.resolve("settings.properties"), "new settings")
        put(local.resolve("library.properties"), "library")
        put(local.resolve("continue.properties"), "history")
        put(local.resolve("anilist-list-42.properties"), "list")
        put(local.resolve("anilist-progress-42.properties"), "progress")
        put(local.resolve("providers/nested/custom.wasm"), "provider")
        put(local.resolve("fonts/custom.ttf"), "font")
        listOf("anilist-session.bin", "discord-oauth.bin", "mal-session.properties", "home-cache.json", "window.properties", "response-cache/entry.json", "runtime/mpv.dll").forEach { put(local.resolve(it), "local") }
        assertEquals(PortableUserDataMigration.Result.MIGRATED, PortableUserDataMigration.migrate(local, roaming))
        assertEquals("new settings", Files.readString(roaming.resolve("settings.properties")))
        assertEquals("old settings", Files.readString(local.resolve("settings.properties")))
        listOf("library.properties", "continue.properties", "anilist-list-42.properties", "anilist-progress-42.properties", "providers/nested/custom.wasm", "fonts/custom.ttf").forEach {
            assertEquals(Files.readString(local.resolve(it)), Files.readString(roaming.resolve(it)))
        }
        listOf("anilist-session.bin", "discord-oauth.bin", "mal-session.properties", "home-cache.json", "window.properties", "response-cache", "runtime").forEach { assertFalse(Files.exists(roaming.resolve(it))) }
        Files.delete(roaming.resolve("library.properties"))
        assertEquals(PortableUserDataMigration.Result.ALREADY_MIGRATED, PortableUserDataMigration.migrate(local, roaming))
        assertFalse(Files.exists(roaming.resolve("library.properties")))
    }

    @Test
    fun failureLeavesMarkerAbsentAndRetryCompletes() {
        put(local.resolve("providers/custom.wasm"), "module")
        put(roaming.resolve("providers"), "blocking file")
        assertFailsWith<IOException> { PortableUserDataMigration.migrate(local, roaming) }
        assertFalse(Files.exists(roaming.resolve(".portable-data-migration-v1")))
        Files.delete(roaming.resolve("providers"))
        assertEquals(PortableUserDataMigration.Result.MIGRATED, PortableUserDataMigration.migrate(local, roaming))
        assertEquals("module", Files.readString(roaming.resolve("providers/custom.wasm")))
        assertTrue(Files.exists(local.resolve("providers/custom.wasm")))
    }

    @Test
    fun concurrentCallsSerializeAndDoNotResurrectData() {
        put(local.resolve("library.properties"), "saved")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val tasks = (1..2).map { executor.submit<PortableUserDataMigration.Result> { PortableUserDataMigration.migrate(local, roaming) } }
            assertEquals(setOf(PortableUserDataMigration.Result.MIGRATED, PortableUserDataMigration.Result.ALREADY_MIGRATED), tasks.map { it.get() }.toSet())
        } finally { executor.shutdownNow() }
    }

    @Test
    fun managedFontReferencesResolveAfterMigrationOrProfileChange() {
        put(roaming.resolve("fonts/custom.ttf"), "font")
        val old = "C:\\Users\\old\\AppData\\Local\\AniLife\\fonts\\custom.ttf"
        assertEquals(roaming.resolve("fonts/custom.ttf").toFile().absolutePath, resolvePortableFontPath(old, "Windows", roaming.toFile()))
        assertEquals(old, resolvePortableFontPath(old, "Linux", roaming.toFile()))
        assertEquals("C:\\other\\custom.ttf", resolvePortableFontPath("C:\\other\\custom.ttf", "Windows", roaming.toFile()))
    }

    @Test
    fun lockedMigrationReportsFailureAndCanBeRetried() {
        Files.createDirectories(roaming)
        put(local.resolve("settings.properties"), "settings")
        java.nio.channels.FileChannel.open(roaming.resolve(".portable-data-migration-v1.lock"), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                assertFailsWith<IOException> { PortableUserDataMigration.migrate(local, roaming) }
                assertFalse(Files.exists(roaming.resolve(".portable-data-migration-v1")))
            }
        }
        assertEquals(PortableUserDataMigration.Result.MIGRATED, PortableUserDataMigration.migrate(local, roaming))
    }

    @Test
    fun invalidMarkerIsAnErrorNotSuccess() {
        Files.createDirectories(roaming.resolve(".portable-data-migration-v1"))
        assertFailsWith<IOException> { PortableUserDataMigration.migrate(local, roaming) }
    }

    @Test
    fun overlappingRootsFailWithoutCreatingMarker() {
        assertFailsWith<IOException> { PortableUserDataMigration.migrate(local, local.resolve("child")) }
        assertFalse(Files.exists(local.resolve("child/.portable-data-migration-v1")))
    }
}
