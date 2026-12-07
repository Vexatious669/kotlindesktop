package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText

@OptIn(ExperimentalComposeUiApi::class)
class ScheduleLanguageTest {
	@Test
	fun countsRetainTheirMeaningInBothLanguages() {
		assertEquals("· 12 episodes · 3 aired", String.format(Locale.ROOT, UiText.SCHEDULE_TIMELINE_COUNTS.english, 12, 3))
		assertEquals("· 12 集 · 已播出 3 集", String.format(Locale.ROOT, UiText.SCHEDULE_TIMELINE_COUNTS.chinese, 12, 3))
		assertEquals("0 eps", String.format(Locale.ROOT, UiText.SCHEDULE_EPISODE_COUNT.english, 0))
		assertEquals("0 集", String.format(Locale.ROOT, UiText.SCHEDULE_EPISODE_COUNT.chinese, 0))
	}

	@Test
	fun scheduleRecomposesAndDateSelectionStillWorks() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		val today = LocalDate.of(2026, 3, 10)
		var selected: LocalDate? = null
		val scene = ImageComposeScene(1100, 750, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					ScheduleContent(
						entries = emptyList(), libraryIds = emptySet(), malIds = emptySet(),
						today = today, selectedDate = today, windowAnchor = today,
						zone = ZoneId.systemDefault(), now = 0, loading = false, error = null,
						onRetry = {}, listLoading = false, listMessage = null, accountsConnected = false,
						caveMode = false, onRetryLists = {}, onSelectDate = { selected = it }, onOpen = {},
					)
				}
			}
		}
		try {
			for (frame in 0..5) scene.render(frame * 50_000_000L)
			val english = scene.render(300_000_000L).encodeToData()!!.use { it.bytes }
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			for (frame in 7..12) scene.render(frame * 50_000_000L)
			val chinese = scene.render(650_000_000L).encodeToData()!!.use { it.bytes }
			assertFalse(english.contentEquals(chinese))
			scene.sendPointerEvent(PointerEventType.Press, Offset(70f, 125f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(70f, 125f))
			assertEquals(today.minusDays(2), selected)
		} finally {
			scene.close()
		}
	}
}
