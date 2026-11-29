package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerPriorityTest {
	private fun source(provider: String, server: String, quality: String, id: String) = AnimeVideoSource(
		provider = provider, server = server, audio = "Sub", format = "hls", quality = quality,
		url = "https://example.test/$id.m3u8", headers = emptyMap(),
	)

	@Test
	fun prioritiesMatchProviderAndServerAndPreserveQualityOrder() {
		val sources = listOf(
			source("hop", "Vid", "1080p", "a"),
			source("sun", "vault", "1080p", "b"),
			source("sun", "vault", "720p", "c"),
			source("other", "vault", "1080p", "d"),
		)
		val priority = listOf(ServerPreference("missing", "server"), ServerPreference(" SUN ", " VAULT "), ServerPreference("other", "vault"))
		assertEquals(listOf(sources[1], sources[2], sources[3], sources[0]), prioritizeServers(sources, priority))
		assertEquals(sources, prioritizeServers(sources, emptyList()))
		assertEquals(sources, prioritizeServers(sources, listOf(ServerPreference("sun", ""))))
		assertEquals(sources, prioritizeServers(sources, listOf(ServerPreference("none", "missing"))))
	}

	@Test
	fun automaticDownloadsHonorPriorityAndExclusionsButExplicitServerWins() {
		val first = source("hop", "Vid", "1080p", "a")
		val second = source("sun", "vault", "1080p", "b")
		val low = source("sun", "vault", "720p", "c")
		val sources = listOf(first, second, low)
		val priorities = listOf(ServerPreference("sun", "vault"), ServerPreference("hop", "Vid"))
		assertEquals(low, pickDownloadSource(sources, DownloadTarget(720, "Auto"), serverPriority = priorities))
		assertEquals(first, pickDownloadSource(sources, DownloadTarget(1080, "Auto"), DownloadSourceExclusions(servers = setOf(downloadServerIdentity(second))), priorities))
		assertEquals(first, pickDownloadSource(sources, DownloadTarget(1080, "Vid"), serverPriority = priorities))
		assertEquals(first, pickDownloadSource(sources, DownloadTarget(1080, "Auto")))
	}

	@Test
	fun disabledServersStayExcludedAndDiscoveryPreservesChoices() {
		val first = source("hop", "Vid", "1080p", "a")
		val second = source("sun", "vault", "720p", "b")
		val disabled = ServerPreference("HOP", "vid", false)
		val merged = mergeDiscoveredServers(listOf(disabled), listOf(first, second, second))
		assertEquals(listOf(disabled, ServerPreference("sun", "vault")), merged)
		assertEquals(listOf(second), prioritizeServers(listOf(first, second), merged))
		assertEquals(second, pickDownloadSource(listOf(first, second), DownloadTarget(1080, "Vid"), serverPriority = merged))
		assertEquals(null, pickDownloadSource(listOf(first), DownloadTarget(1080, "Auto"), serverPriority = merged))
		assertEquals(emptyList(), prioritizeServers(listOf(first), merged))
	}

	@Test
	fun previousPrioritySlotsMigrateInOrder() {
		val root = Files.createTempDirectory("server-priority-migration")
		try {
			val file = root.resolve("settings.properties").toFile()
			file.writeText("serverPriority1Provider=sun\nserverPriority1Server=vault\nserverPriority3Provider=hop\nserverPriority3Server=Vid\n")
			val store = AppSettingsStore(file)
			val expected = listOf(ServerPreference("sun", "vault"), ServerPreference("hop", "Vid"))
			assertEquals(expected, store.settings.value.serverPriority)
			store.update { it }
			assertEquals(expected, AppSettingsStore(file).settings.value.serverPriority)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun preferencesPersistAndOlderSettingsDefaultToAutomatic() {
		val root = Files.createTempDirectory("server-priority")
		try {
			val file = root.resolve("settings.properties").toFile()
			file.writeText("audio=sub\n")
			val store = AppSettingsStore(file)
			assertEquals(emptyList(), store.settings.value.serverPriority)
			val priorities = listOf(ServerPreference("sun", "vault-7-direct-1"), ServerPreference("hop", "Vid", false), ServerPreference("custom/module", "server=1"), ServerPreference("extra", "fourth"))
			store.update { it.copy(serverPriority = priorities) }
			assertEquals(priorities, AppSettingsStore(file).settings.value.serverPriority)
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
