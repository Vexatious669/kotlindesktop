package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileProgressLanguageTest {
	@Test
	fun progressTemplatesPreserveEpisodeValues() {
		val key = UiText.PROFILE_WATCH_PROGRESS
		assertEquals("Episode 12 of 24", String.format(Locale.ROOT, key.english, 12, 24))
		assertEquals("第 12 集，共 24 集", String.format(Locale.ROOT, key.chinese, 12, 24))
		assertEquals("Episode 0 of 1", String.format(Locale.ROOT, key.english, 0, 1))
		assertEquals("第 0 集，共 1 集", String.format(Locale.ROOT, key.chinese, 0, 1))
	}

	@Test
	fun joinedMonthFollowsLocalZoneAndInterfaceLanguage() {
		val epoch = Instant.parse("2026-07-01T00:30:00Z").epochSecond
		val month = profileJoinedMonth(epoch, ZoneId.of("America/Los_Angeles"))
		assertEquals(YearMonth.of(2026, 6), month)
		assertEquals("June 2026", profileJoinedLabel(month!!, UiLanguage.ENGLISH))
		assertEquals("2026年6月", profileJoinedLabel(month, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("加入于 2026年6月", String.format(Locale.ROOT, UiText.PROFILE_JOINED.chinese, profileJoinedLabel(month, UiLanguage.SIMPLIFIED_CHINESE)))
		assertEquals(YearMonth.of(2026, 7), profileJoinedMonth(epoch, ZoneId.of("UTC")))
		assertNull(profileJoinedMonth(null, ZoneId.of("UTC")))
		assertNull(profileJoinedMonth(0, ZoneId.of("UTC")))
		assertNull(profileJoinedMonth(Long.MAX_VALUE, ZoneId.of("UTC")))
	}
}
