package me.enivzoy.anilife.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppearanceEffect

class RemoteThemeTest {
	private val sample = """{"name":"Test","description":"Sample","effect":"LEAVES","colors":{"background":"#091510","primary":"#F0C875"}}"""

	@Test
	fun remoteThemeIsValidatedAndEffectIsPreserved() {
		val theme = parseRemoteTheme(sample)
		assertEquals("Test", theme.preset.name)
		val css = theme.stylesheet()
		assertEquals(theme.preset.colors, ThemeCss.parse(css).colors)
		assertEquals(AppearanceEffect.LEAVES, effectiveAppearanceEffect(AppSettings(themeCss = css), false))
		assertEquals(AppearanceEffect.NONE, effectiveAppearanceEffect(AppSettings(themeCss = css, reducedMotion = true), false))
		assertEquals(AppearanceEffect.RAIN, effectiveAppearanceEffect(AppSettings(themeCss = css, appearanceEffect = AppearanceEffect.RAIN), false))
	}

	@Test
	fun invalidRemoteDataCannotBecomeATheme() {
		listOf("not json", "{}", sample.replace("LEAVES", "AUTO"), sample.replace("LEAVES", "UNKNOWN"),
			sample.replace("#091510", "url(https://example.com)"),
			sample.replace("\"name\":\"Test\"", "\"name\":\"\""),
			sample.replace("\"name\":\"Test\"", "\"name\":17"),
			sample.replace("\"name\":\"Test\"", "\"name\":\"\\u202eTest\""),
		).forEach { invalid -> assertFailsWith<IllegalArgumentException>(invalid) { parseRemoteTheme(invalid) } }
	}

	@Test
	fun unknownThemeFieldsAndNewColourTokensAreIgnored() {
		val extended = sample
			.replace("\"effect\":\"LEAVES\"", "\"effect\":\"LEAVES\",\"url\":\"bad\",\"newField\":true")
			.replace("\"background\"", "\"future-token\":\"#123456\",\"background\"")
		val theme = parseRemoteTheme(extended)
		assertEquals("Test", theme.preset.name)
		assertTrue("future-token" !in theme.preset.colors)
		assertEquals(0xFF091510L, theme.preset.colors["background"])
	}

	@Test
	fun scheduleUsesFirstMatchingRangeAndLocalDate() {
		val schedule = """{"schedule":[
			{"start":"02-01","end":"02-10","year":2027,"file":"lunar.json"},
			{"start":"12-15","end":"01-05","file":"winter-holiday.json"},
			{"start":"02-01","end":"04-30","file":"spring.json"}
		]}"""
		fun select(year: Int, month: Int, day: Int) = scheduledHolidayFile(schedule, LocalDate.of(year, month, day))
		assertEquals("lunar.json", select(2027, 2, 1))
		assertEquals("lunar.json", select(2027, 2, 10))
		assertEquals("spring.json", select(2027, 2, 11))
		assertEquals("spring.json", select(2028, 2, 1))
		assertEquals("winter-holiday.json", select(2026, 12, 15))
		assertEquals("winter-holiday.json", select(2027, 1, 5))
		assertNull(select(2027, 1, 6))
	}

	@Test
	fun inactiveMalformedEntriesDoNotBlockTheActiveHoliday() {
		val schedule = """{"schedule":[
			{"start":"12-01","end":"12-30","file":"christmas.json"},
			{"start":"12-01","end":"01-31","file":"Winter.json"}
		]}"""
		assertEquals("christmas.json", scheduledHolidayFile(schedule, LocalDate.of(2026, 12, 5)))
		assertEquals("Winter.json", scheduledHolidayFile(schedule, LocalDate.of(2027, 1, 10)))
	}

	@Test
	fun holidayFilenamesAcceptCaseAndCommonSeparators() {
		assertTrue(isThemeFilename("Winter.json"))
		assertTrue(isThemeFilename("new_years.json"))
		assertTrue(isThemeFilename("new-years.json"))
		assertTrue(!isThemeFilename("../spring.json"))
		assertEquals(
			"new_years.json",
			holidayFileCandidates("new-years.json").firstOrNull { it == "new_years.json" },
		)
	}

	@Test
	fun directoryMatchingIgnoresInvisibleFormatCharactersAndUnderscores() {
		assertEquals(
			"autumn.json\u200E",
			matchHolidayFile("autumn.json", listOf("autumn.json\u200E")),
		)
		assertEquals(
			"new_years.json",
			matchHolidayFile("new-years.json", listOf("new_years.json")),
		)
	}

	@Test
	fun scheduleReturnsConcreteInclusiveDatesAcrossNewYear() {
		val text = """{"schedule":[{"start":"12-31","end":"01-07","file":"winter.json"}]}"""
		val expected = ScheduledHoliday("winter.json", LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 7))
		assertEquals(expected, scheduledHoliday(text, LocalDate.of(2026, 12, 31)))
		assertEquals(expected, scheduledHoliday(text, LocalDate.of(2027, 1, 7)))
	}

	@Test
	fun chineseNewYearRequiresASelectedYearSpecificSchedule() {
		val text = """{"schedule":[{"start":"01-30","end":"02-13","year":2027,"file":"chinese-new-year.json"}]}"""
		val holiday = requireNotNull(scheduledHoliday(text, LocalDate.of(2027, 2, 1)))
		assertEquals(LocalDate.of(2027, 1, 30), holiday.startDate)
		assertEquals(LocalDate.of(2027, 2, 13), holiday.endDate)
		assertEquals(holiday, parseRemoteTheme(sample).copy(holiday = holiday).chineseNewYear)
		assertFailsWith<IllegalArgumentException> { scheduledHoliday(text.replace(",\"year\":2027", ""), LocalDate.of(2027, 2, 1)) }
		assertNull(scheduledHoliday(text, LocalDate.of(2028, 2, 1)))
	}

	@Test
	fun unsafeOrInvalidSchedulesAreRejected() {
		val valid = """{"schedule":[{"start":"01-01","end":"12-31","file":"spring.json"}]}"""
		listOf("[]", "{}", valid.replace("spring.json", "../spring.json"),
			valid.replace("spring.json", "https://bad.json"), valid.replace("01-01", "02-30"),
			valid.replace("01-01", "1-01"),
			valid.replace("\"file\":\"spring.json\"", "\"file\":\"spring.json\",\"year\":\"2027\""),
			valid.replace("01-01", "12-31").replace("12-31\",\"file", "01-01\",\"file").replace("\"file\":", "\"year\":2027,\"file\":"),
		).forEach { invalid -> assertFailsWith<IllegalArgumentException>(invalid) { scheduledHolidayFile(invalid, LocalDate.of(2027, 2, 1)) } }
	}

	@Test
	fun unknownScheduleFieldsAreIgnored() {
		val valid = """{"schedule":[{"start":"01-01","end":"12-31","file":"spring.json","future":true}],"future":true}"""
		assertEquals("spring.json", scheduledHolidayFile(valid, LocalDate.of(2027, 2, 1)))
	}

	@Test
	fun seasonalPresetsUseKnownTokensAndReadableText() {
		listOf(ThemeCss.newYearPreset, ThemeCss.halloweenPreset, ThemeCss.thanksgivingPreset).forEach { preset ->
			assertTrue(preset !in ThemeCss.colorPresets)
			assertTrue(preset.colors.keys.all { key -> ThemeCss.tokens.any { it.name == key } })
			listOf("foreground" to "background", "card-foreground" to "card", "primary-foreground" to "primary", "accent-foreground" to "accent").forEach { (text, background) ->
				val a = Color(preset.colors.getValue(text)).luminance()
				val b = Color(preset.colors.getValue(background)).luminance()
				assertTrue((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f, "${preset.name}: $text on $background")
			}
		}
		assertEquals(AppearanceEffect.STARS, ThemeCss.presetEffect(ThemeCss.presetStylesheet(ThemeCss.newYearPreset)))
		assertEquals(AppearanceEffect.NONE, ThemeCss.presetEffect(ThemeCss.presetStylesheet(ThemeCss.halloweenPreset)))
		assertEquals(AppearanceEffect.LEAVES, ThemeCss.presetEffect(ThemeCss.presetStylesheet(ThemeCss.thanksgivingPreset)))
	}
}
