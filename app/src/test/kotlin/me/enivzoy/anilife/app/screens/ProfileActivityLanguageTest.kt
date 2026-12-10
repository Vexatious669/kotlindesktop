package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.ui.UiLanguage
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileActivityLanguageTest {
	private val english = UiLanguage.ENGLISH
	private val chinese = UiLanguage.SIMPLIFIED_CHINESE
	private val zone = ZoneId.of("UTC")
	private val today = LocalDate.of(2026, 12, 7)
	private val now = today.atStartOfDay(zone).toEpochSecond()

	@Test
	fun activityLabelsUseStatusAndProgressInBothLanguages() {
		val expected = listOf(
			Triple(AniListListStatus.CURRENT, "Watched episode 1", "已观看第 1 集"),
			Triple(AniListListStatus.PLANNING, "Plans to watch", "计划观看"),
			Triple(AniListListStatus.COMPLETED, "Completed", "已完成"),
			Triple(AniListListStatus.PAUSED, "Paused at episode 0", "暂停于第 0 集"),
			Triple(AniListListStatus.DROPPED, "Dropped", "已弃看"),
			Triple(AniListListStatus.REPEATING, "Rewatching episode 1", "正在重看第 1 集"),
		)
		expected.forEach { (status, en, zh) ->
			assertEquals(en, profileActivityLabel(status, 0, english))
			assertEquals(zh, profileActivityLabel(status, 0, chinese))
		}
		assertEquals("正在重看第 12 集", profileActivityLabel(AniListListStatus.REPEATING, 12, chinese))
	}

	@Test
	fun activityGroupsAndHeatDatesUseInterfaceLanguage() {
		assertEquals("Earlier", profileRelativeDay(0, today, zone, english))
		assertEquals("更早", profileRelativeDay(0, today, zone, chinese))
		assertEquals("Today", profileRelativeDay(now, today, zone, english))
		assertEquals("今天", profileRelativeDay(now, today, zone, chinese))
		assertEquals("1d ago", profileRelativeDay(now - 86_400, today, zone, english))
		assertEquals("7天前", profileRelativeDay(now - 7 * 86_400, today, zone, chinese))
		assertEquals("Nov 29", profileRelativeDay(now - 8 * 86_400, today, zone, english))
		assertEquals("11月29日", profileRelativeDay(now - 8 * 86_400, today, zone, chinese))
		assertEquals("Dec 7, 2026", profileHeatDate(today, english))
		assertEquals("2026年12月7日", profileHeatDate(today, chinese))
	}

	@Test
	fun relativeTimeHandlesThresholdsAndFutureValues() {
		val cases = listOf(
			Triple(-10L, "now", "刚刚"),
			Triple(59L, "now", "刚刚"),
			Triple(60L, "1m ago", "1分钟前"),
			Triple(3600L, "1h ago", "1小时前"),
			Triple(86_400L, "1d ago", "1天前"),
			Triple(7 * 86_400L, "Nov 30", "11月30日"),
		)
		cases.forEach { (elapsed, en, zh) ->
			assertEquals(en, profileRelativeTime(now - elapsed, now, zone, english))
			assertEquals(zh, profileRelativeTime(now - elapsed, now, zone, chinese))
		}
		assertEquals("", profileRelativeTime(0, now, zone, chinese))
	}
}
