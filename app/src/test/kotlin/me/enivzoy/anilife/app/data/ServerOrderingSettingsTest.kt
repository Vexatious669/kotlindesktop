package me.enivzoy.anilife.app.data

import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerOrderingSettingsTest {
	@Test
	fun modePinsDensityAndManualOrderSurviveReloadAndDiscovery() {
		val file = File("build/server-ordering-${UUID.randomUUID()}.properties")
		file.parentFile.mkdirs()
		try {
			val store = AppSettingsStore(file)
			val cave = listOf(ServerPreference("private", "server", enabled = false))
			val manual = listOf(ServerPreference("z", "C", audioKinds = setOf("dub")), ServerPreference("a", "A", pinnedPosition = 1))
			store.update { it.copy(serverPriority = manual, caveServerPriority = cave, serverPriorityMode = ServerPriorityMode.PREFER_SUB, serverGridDensity = "5x4") }
			store.update { it.copy(serverPriority = it.serverPriority + ServerPreference("b", "B", audioKinds = setOf("sub"))) }
			val restored = AppSettingsStore(file).settings.value
			assertEquals(ServerPriorityMode.PREFER_SUB, restored.serverPriorityMode)
			assertEquals("5x4", restored.serverGridDensity)
			assertEquals(cave, restored.caveServerPriority)
			assertEquals(listOf("C", "A", "B"), restored.serverPriority.map { it.server })
			assertEquals(listOf("B", "A", "C"), orderedServerPreferences(restored.serverPriority, restored.serverPriorityMode).map { it.server })
			assertEquals(listOf("C", "A", "B"), orderedServerPreferences(restored.serverPriority, ServerPriorityMode.MANUAL).map { it.server })
			assertEquals(List(3) { ServerPriorityMode.PREFER_SUB }, restored.serverPriority.map { it.priorityMode })
		} finally {
			file.delete()
		}
	}

	@Test
	fun browserGridsPersistIndependentlyAndValidateSavedValues() {
		val file = File("build/browser-grids-${UUID.randomUUID()}.properties")
		file.parentFile.mkdirs()
		try {
			val store = AppSettingsStore(file)
			assertEquals("3x6", store.settings.value.providerGridDensity)
			store.update { it.copy(serverGridDensity = "1x1", providerGridDensity = "5x6") }
			val restored = AppSettingsStore(file).settings.value
			assertEquals("1x1", restored.serverGridDensity)
			assertEquals("5x6", restored.providerGridDensity)
			file.writeText("serverGridDensity=99x1\nproviderGridDensity=0x8\n")
			val invalid = AppSettingsStore(file).settings.value
			assertEquals("3x6", invalid.serverGridDensity)
			assertEquals("3x6", invalid.providerGridDensity)
			assertEquals(BrowserGrid(4, 5), BrowserGrid.parse("4x5"))
			assertEquals(BrowserGrid(5, 4), BrowserGrid.parse("5x4"))
		} finally {
			file.delete()
		}
	}

	@Test
	fun playbackUsesEffectiveOrderAndSkipsDisabledPins() {
		fun source(provider: String, server: String) = AnimeVideoSource(
			provider = provider, server = server, audio = "Sub", format = "hls", quality = "1080p",
			url = "https://example.test/video.m3u8", headers = emptyMap(),
		)
		val sources = listOf(source("z", "C"), source("a", "A"), source("b", "B"))
		val rows = listOf(
			ServerPreference("z", "C", audioKinds = setOf("dub"), priorityMode = ServerPriorityMode.PREFER_SUB),
			ServerPreference("a", "A", enabled = false, pinnedPosition = 1, priorityMode = ServerPriorityMode.PREFER_SUB),
			ServerPreference("b", "B", audioKinds = setOf("sub"), priorityMode = ServerPriorityMode.PREFER_SUB),
		)
		assertEquals(listOf(sources[2], sources[0]), prioritizeServers(sources, rows))
		assertEquals(sources[2], pickDownloadSource(sources, DownloadTarget(1080, "Auto"), serverPriority = rows))
		assertEquals(sources[0], pickDownloadSource(sources, DownloadTarget(1080, "C"), serverPriority = rows))
	}
}
