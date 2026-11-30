package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ClientIdConfigTest {
	@Test
	fun readsFirstConfiguredValueAndSkipsMissingFiles() {
		val root = Files.createTempDirectory("client-id-config")
		try {
			val launch = root.resolve("launch.env")
			val local = root.resolve("local.env")
			Files.writeString(local, "MAL_CLIENT_ID='local-id'\nANILIST_CLIENT_ID=ani-id\n")
			val files = listOf(launch.toFile(), local.toFile())
			assertEquals("local-id", readClientIdFromFiles("MAL_CLIENT_ID", files))
			Files.writeString(launch, "MAL_CLIENT_ID=launch-id\n")
			assertEquals("launch-id", readClientIdFromFiles("MAL_CLIENT_ID", files))
			assertEquals("ani-id", readClientIdFromFiles("ANILIST_CLIENT_ID", files))
			assertEquals("", readClientIdFromFiles("MISSING", files))
			Files.delete(launch)
			Files.createDirectory(launch)
			assertFailsWith<java.io.IOException> { readClientIdFromFiles("MAL_CLIENT_ID", files) }
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
