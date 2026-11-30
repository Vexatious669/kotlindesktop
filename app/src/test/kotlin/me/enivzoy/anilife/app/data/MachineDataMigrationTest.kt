package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MachineDataMigrationTest {
	@Test
	fun copiesKnownMachineDataWithoutOverwritingOrDeletingAndRunsOnce() {
		val root = Files.createTempDirectory("anilife-machine-migration")
		try {
			val roaming = root.resolve("roaming")
			val local = root.resolve("local")
			Files.createDirectories(roaming.resolve("runtime/mpv"))
			Files.writeString(roaming.resolve("runtime/mpv/library"), "old")
			Files.writeString(roaming.resolve("runtime/use-jre"), "yes")
			Files.createDirectories(roaming.resolve("disco"))
			Files.writeString(roaming.resolve("disco/track.mp3"), "audio")
			Files.writeString(roaming.resolve("unrelated.txt"), "keep")
			Files.createDirectories(local.resolve("runtime/mpv"))
			Files.writeString(local.resolve("runtime/mpv/library"), "new")

			migrateMachineData(roaming, local)
			assertEquals("new", Files.readString(local.resolve("runtime/mpv/library")))
			assertEquals("old", Files.readString(roaming.resolve("runtime/mpv/library")))
			assertEquals("yes", Files.readString(local.resolve("runtime/use-jre")))
			assertEquals("audio", Files.readString(local.resolve("disco/track.mp3")))
			assertFalse(Files.exists(local.resolve("unrelated.txt")))
			Files.delete(local.resolve("runtime/use-jre"))
			migrateMachineData(roaming, local)
			assertFalse(Files.exists(local.resolve("runtime/use-jre")))
			assertTrue(Files.exists(local.resolve(".machine-data-migrated")))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun failureLeavesSourceAndAllowsRetry() {
		val root = Files.createTempDirectory("anilife-machine-retry")
		try {
			val roaming = root.resolve("roaming")
			val local = root.resolve("local")
			Files.createDirectories(roaming.resolve("runtime"))
			Files.writeString(roaming.resolve("runtime/use-jre"), "yes")
			Files.createDirectories(local)
			Files.writeString(local.resolve("runtime"), "blocking file")
			assertFailsWith<java.io.IOException> { migrateMachineData(roaming, local) }
			assertFalse(Files.exists(local.resolve(".machine-data-migrated")))
			assertEquals("yes", Files.readString(roaming.resolve("runtime/use-jre")))
			Files.delete(local.resolve("runtime"))
			migrateMachineData(roaming, local)
			assertEquals("yes", Files.readString(local.resolve("runtime/use-jre")))
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
