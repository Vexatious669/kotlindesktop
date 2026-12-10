package me.enivzoy.anilife.app.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.enivzoy.anilife.app.data.ServerPreference
import me.enivzoy.anilife.app.data.ServerPriorityMode
import me.enivzoy.anilife.app.data.orderedServerPreferences
import me.enivzoy.anilife.app.ui.UiLanguage

class ServerSettingsLogicTest {
	private val rows = listOf(
		ServerPreference("z", "C"),
		ServerPreference("b", "B", enabled = false, pinnedPosition = 1),
		ServerPreference("a", "A"),
		ServerPreference("c", "D"),
	)

	@Test
	fun caveAudioSummaryTranslatesGeneratedTextOnly() {
		val both = ServerPreference("Provider", "Server", audioKinds = setOf("sub", "dub"), languages = setOf("English", "100%"))
		assertEquals("Sub + Dub · 100%, English", serverAudioSummary(both, UiLanguage.ENGLISH))
		assertEquals("字幕 + 配音 · 100%, English", serverAudioSummary(both, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("配音 · 语言未知", serverAudioSummary(both.copy(audioKinds = setOf("dub"), languages = emptySet()), UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("尚未发现音频", serverAudioSummary(ServerPreference(), UiLanguage.SIMPLIFIED_CHINESE))
	}

	@Test
	fun settingsDescriptionsMatchEnglishAndHaveChineseTranslations() {
		SettingsPage.entries.forEach { page ->
			assertEquals(page.subtitle, page.subtitleKey.inLanguage(UiLanguage.ENGLISH), page.name)
			assertEquals(false, page.subtitle == page.subtitleKey.inLanguage(UiLanguage.SIMPLIFIED_CHINESE), page.name)
		}
	}

	@Test
	fun browserSplitsBeforeFilteringAndKeepsDisabledRows() {
		val values = listOf(
			ServerPreference("p", "one", audioKinds = setOf("sub", "dub")),
			ServerPreference("p", "off", enabled = false, pinnedPosition = 1),
			ServerPreference("p", "two", audioKinds = setOf("sub")),
			ServerPreference("p", "three"),
			ServerPreference("other", "four", audioKinds = setOf("dub")),
		)
		val all = splitServerBrowserItems(values, "", "all", "all")
		assertEquals(listOf("one", "two", "three"), all.podium.map { it.server })
		assertEquals(listOf("off", "four"), all.fallback.map { it.server })
		assertEquals(listOf("off"), splitServerBrowserItems(values, "", "disabled", "all").fallback.map { it.server })
		assertEquals(listOf("four"), splitServerBrowserItems(values, " OTHER ", "enabled", "dub").fallback.map { it.server })
		val search = splitServerBrowserItems(values, "ONE", "all", "sub")
		assertEquals(emptyList(), search.fallback)
		assertEquals(listOf("one"), search.podium.filter { serverMatches(it, "ONE", "all", "sub") }.map { it.server })
		assertEquals(false, serverMatches(values.first(), "one", "disabled", "all"))
		assertEquals(true, serverMatches(values.first(), "", "all", "both"))
		assertEquals(false, serverMatches(values[2], "", "all", "both"))
		assertEquals(true, serverMatches(values[3], "", "all", "unknown"))
		assertEquals(listOf("off"), splitServerBrowserItems(values.take(2), "", "all", "all").fallback.map { it.server })
		val duplicateDisabled = values[0].copy(enabled = false)
		assertEquals(listOf(duplicateDisabled), splitServerBrowserItems(listOf(values[0], duplicateDisabled), "", "all", "all").fallback)
	}

	@Test
	fun automaticOrderRetainsPinAndManualOrder() {
		val observed = rows.map { when (it.server) {
			"C" -> it.copy(audioKinds = setOf("dub"))
			"A" -> it.copy(audioKinds = setOf("sub"))
			"D" -> it.copy(audioKinds = setOf("sub", "dub"))
			else -> it
		} }
		assertEquals(listOf("D", "B", "C", "A"), orderedServerPreferences(observed, ServerPriorityMode.PREFER_SUB_DUB).map { it.server })
		assertEquals(listOf("A", "B", "D", "C"), orderedServerPreferences(observed, ServerPriorityMode.PREFER_SUB).map { it.server })
		assertEquals(listOf("C", "B", "A", "D"), orderedServerPreferences(observed, ServerPriorityMode.MANUAL).map { it.server })
		assertEquals(listOf("C", "B", "A", "D"), rows.map { it.server })
	}

	@Test
	fun unknownAudioIsDistinctAndBothSatisfiesSub() {
		val values = listOf(
			ServerPreference("p", "unknown"),
			ServerPreference("p", "dub", audioKinds = setOf("dub")),
			ServerPreference("p", "sub", audioKinds = setOf("sub")),
			ServerPreference("p", "both", audioKinds = setOf("sub", "dub")),
		)
		assertEquals(listOf("sub", "both", "dub", "unknown"), orderedServerPreferences(values, ServerPriorityMode.PREFER_SUB).map { it.server })
		assertEquals(listOf("both", "dub", "sub", "unknown"), orderedServerPreferences(values, ServerPriorityMode.PREFER_SUB_DUB).map { it.server })
	}

	@Test
	fun manualMoveSkipsFixedSlotsAndPreservesDisabledServer() {
		val moved = moveUnpinnedServer(rows, ServerKey("a", "A"), -1)
		assertEquals(listOf("A", "B", "C", "D"), moved.map { it.server })
		assertEquals(false, moved[1].enabled)
		assertEquals(rows, moveUnpinnedServer(rows, ServerKey("b", "B"), -1))
	}

	@Test
	fun assignRankEnablesServerAndHonoursPins() {
		val moved = setServerRank(rows, ServerKey("c", "D"), 0)!!
		assertEquals(listOf("D", "B", "C", "A"), moved.map { it.server })
		assertNull(setServerRank(rows, ServerKey("b", "B"), 0))
		val enabled = setServerRank(rows, ServerKey("b", "B"), 1)!!
		assertEquals(true, enabled[1].enabled)
	}

	@Test
	fun pinRejectsReservedSlotAndKeepsManualOrder() {
		val invalid = listOf(
			ServerPreference("p", "first", pinnedPosition = 1),
			ServerPreference("p", "conflict", pinnedPosition = 1),
			ServerPreference("p", "free", audioKinds = setOf("sub")),
		)
		val free = ServerKey("p", "free")
		val pinned = toggleServerPin(invalid, ServerPriorityMode.PREFER_SUB, free)!!
		assertEquals(0, pinned[2].pinnedPosition)
		assertEquals(invalid.map { it.server }, pinned.map { it.server })
		val released = toggleServerPin(pinned, ServerPriorityMode.PREFER_SUB, free)!!
		assertEquals(invalid, released)
		assertNull(toggleServerPin(invalid, ServerPriorityMode.MANUAL, ServerKey("missing", "server")))
		assertEquals(invalid[1].copy(pinnedPosition = null), toggleServerPin(invalid, ServerPriorityMode.MANUAL, ServerKey("p", "conflict"))!![1])
		val displacedPin = listOf(
			ServerPreference("p", "first", pinnedPosition = 1),
			ServerPreference("p", "second", pinnedPosition = 1),
			ServerPreference("p", "free"),
		)
		val safePin = toggleServerPin(displacedPin, ServerPriorityMode.MANUAL, ServerKey("p", "free"))!!
		assertEquals(2, safePin[2].pinnedPosition)
		assertEquals(displacedPin.map { it.server }, safePin.map { it.server })
		assertEquals(
			orderedServerPreferences(displacedPin, ServerPriorityMode.MANUAL).map { it.server },
			orderedServerPreferences(safePin, ServerPriorityMode.MANUAL).map { it.server },
		)
		val displacedByPin = listOf(
			ServerPreference("p", "first", pinnedPosition = 1),
			ServerPreference("p", "second", pinnedPosition = 1, audioKinds = setOf("dub")),
			ServerPreference("p", "free", audioKinds = setOf("sub")),
		)
		val autoPin = toggleServerPin(displacedByPin, ServerPriorityMode.PREFER_SUB, ServerKey("p", "free"))!!
		assertEquals(0, autoPin[2].pinnedPosition)
		assertEquals(
			orderedServerPreferences(displacedByPin, ServerPriorityMode.PREFER_SUB).map { it.server },
			orderedServerPreferences(autoPin, ServerPriorityMode.PREFER_SUB).map { it.server },
		)
	}

	@Test
	fun pageBoundsClampAfterFilterOrDensityChanges() {
		assertEquals(1, serverPageCount(0, 18))
		assertEquals(2, serverPageCount(19, 18))
		assertEquals(0, serverPageIndex(4, 2, 20))
		assertEquals(1, serverPageIndex(4, 21, 20))
	}
}
