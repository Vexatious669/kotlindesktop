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
import me.enivzoy.anilife.core.model.AiringEntry
import me.enivzoy.anilife.core.model.AnimeCard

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
	fun labelsAndRelativeTimesPreserveMeaning() {
		val today = LocalDate.of(2026, 3, 10)
		assertEquals("Today", scheduleDateLabel(today, today, UiLanguage.ENGLISH))
		assertEquals("昨天", scheduleDateLabel(today.minusDays(1), today, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("明天", scheduleDateLabel(today.plusDays(1), today, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("in 1d 2h", relativeAiring(93600, 0, UiLanguage.ENGLISH))
		assertEquals("1天2小时后", relativeAiring(93600, 0, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("2小时3分钟前", relativeAiring(0, 7380, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("1m ago", relativeAiring(0, 1, UiLanguage.ENGLISH))
		assertEquals("电影", scheduleFormatDisplay("Movie", UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("UNKNOWN", scheduleFormatDisplay("UNKNOWN", UiLanguage.SIMPLIFIED_CHINESE))
		val error = ScheduleRefreshError(UiText.SCHEDULE_MAL_REFRESH_ERROR, "100% failure")
		assertEquals("Couldn't refresh MyAnimeList. Results may be incomplete. 100% failure", error.render(UiLanguage.ENGLISH))
		assertEquals("无法刷新 MyAnimeList。结果可能不完整。100% failure", error.render(UiLanguage.SIMPLIFIED_CHINESE))
	}

	@Test
	fun translatedFormatChipReturnsOriginalFilterId() {
		var chosen: String? = null
		val scene = ImageComposeScene(300, 150, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides UiLanguage.SIMPLIFIED_CHINESE) {
				AniLifeTheme(AppSettings()) { FormatFilters(emptySet()) { chosen = it } }
			}
		}
		try {
			for (frame in 0..5) scene.render(frame * 50_000_000L)
			scene.sendPointerEvent(PointerEventType.Press, Offset(90f, 50f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(90f, 50f))
			assertEquals("TV Short", chosen)
		} finally { scene.close() }
	}

	@Test
	fun populatedScheduleCanOpenAnEntry() {
		val today = LocalDate.of(2026, 3, 10)
		val zone = ZoneId.systemDefault()
		val now = today.atTime(10, 0).atZone(zone).toEpochSecond()
		val entry = AiringEntry(now + 3600, 3, AnimeCard(123, "Example anime", episodes = 12, format = "TV_SHORT"))
		var opened: Long? = null
		val scene = ImageComposeScene(1280, 800, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides UiLanguage.SIMPLIFIED_CHINESE) {
				AniLifeTheme(AppSettings()) {
					ScheduleContent(listOf(entry), setOf(123), emptySet(), today, today, today, zone, now, false, null, {}, false, null, true, false, {}, {}, { opened = it })
				}
			}
		}
		try {
			for (frame in 0..5) scene.render(frame * 50_000_000L)
			scene.render(300_000_000L)
			scene.sendPointerEvent(PointerEventType.Press, Offset(230f, 260f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(230f, 260f))
			assertEquals(123L, opened)
		} finally { scene.close() }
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
