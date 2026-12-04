package me.enivzoy.anilife.app.data

import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.ui.UiLanguage

class HolidayThemeTest {
	private val firstDay = LocalDate.of(2027, 1, 30)
	private val lastDay = LocalDate.of(2027, 2, 13)

	@Test
	fun restoresPersistedSnapshotAfterInclusiveEndWhileOffline() {
		val root = Files.createTempDirectory("holiday-theme")
		try {
			val file = root.resolve("settings.properties").toFile()
			var today = firstDay
			var store = AppSettingsStore(file) { today }
			store.update { it.copy(themeCss = "original", audio = "dub", subtitleLanguage = "ja") }
			store.update { it.applyChineseNewYear("holiday", lastDay, today) }
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, store.settings.value.uiLanguage)
			assertTrue(store.settings.value.diagnosticsLocked)
			today = lastDay
			store = AppSettingsStore(file) { today }
			assertEquals("holiday", store.settings.value.themeCss)
			today = lastDay.plusDays(1)
			store = AppSettingsStore(file) { today }
			val restored = store.settings.value
			assertEquals("original", restored.themeCss)
			assertEquals(UiLanguage.ENGLISH, restored.uiLanguage)
			assertEquals("dub", restored.audio)
			assertEquals("ja", restored.subtitleLanguage)
			assertNull(restored.holidayTheme)
			assertFalse(restored.diagnosticsLocked)
			assertNull(AppSettingsStore(file) { today }.settings.value.holidayTheme)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun repeatedLoadRetainsOriginalSnapshotAndRestoresDuringSession() {
		val root = Files.createTempDirectory("holiday-repeat")
		try {
			var today = firstDay
			val store = AppSettingsStore(root.resolve("settings.properties").toFile()) { today }
			store.update { it.copy(themeCss = "before") }
			store.update { it.applyChineseNewYear("first", lastDay, today) }
			store.update { it.applyChineseNewYear("updated", lastDay, today) }
			assertEquals("before", store.settings.value.holidayTheme?.previousCss)
			today = lastDay.plusDays(1)
			store.expireHoliday()
			assertEquals("before", store.settings.value.themeCss)
			assertEquals(UiLanguage.ENGLISH, store.settings.value.uiLanguage)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun manualChangesAreNeverUndoneEvenWhenChangedBack() {
		val root = Files.createTempDirectory("holiday-user-choices")
		try {
			var today = firstDay
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file) { today }
			store.update { it.copy(themeCss = "before") }
			store.update { it.applyChineseNewYear("holiday", lastDay, today) }
			store.update { it.copy(themeCss = "custom") }
			store.update { it.copy(themeCss = "holiday") }
			store.update { it.chooseUiLanguage(UiLanguage.SIMPLIFIED_CHINESE) }
			today = lastDay.plusDays(1)
			val restored = AppSettingsStore(file) { today }.settings.value
			assertEquals("holiday", restored.themeCss)
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, restored.uiLanguage)
			assertNull(restored.holidayTheme)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun manualThemeAndLanguageOverridesAreIndependent() {
		val start = AppSettings(themeCss = "before").applyChineseNewYear("holiday", lastDay, firstDay)
		val manualTheme = start.chooseTheme("new")
		val restored = manualTheme.restoreExpiredHoliday(lastDay.plusDays(1))
		assertEquals("new", restored.themeCss)
		assertEquals(UiLanguage.ENGLISH, restored.uiLanguage)
		val manualLanguage = start.chooseUiLanguage(UiLanguage.ENGLISH)
		val other = manualLanguage.restoreExpiredHoliday(lastDay.plusDays(1))
		assertEquals("before", other.themeCss)
		assertEquals(UiLanguage.ENGLISH, other.uiLanguage)
	}

	@Test
	fun startingAnEditorDraftProtectsCurrentThemeBeforeDebounce() {
		val root = Files.createTempDirectory("holiday-draft")
		try {
			var today = firstDay
			val store = AppSettingsStore(root.resolve("settings.properties").toFile()) { today }
			store.update { it.copy(themeCss = "before") }
			store.update { it.applyChineseNewYear("holiday", lastDay, today) }
			store.update { it.chooseTheme(it.themeCss) }
			today = lastDay.plusDays(1)
			store.expireHoliday()
			assertEquals("holiday", store.settings.value.themeCss)
			store.update { it.chooseTheme("edited draft") }
			assertEquals("edited draft", store.settings.value.themeCss)
			assertEquals(UiLanguage.ENGLISH, store.settings.value.uiLanguage)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun previousChineseChoiceIsPreservedAndExpiredApplicationIsRejected() {
		val before = AppSettings(themeCss = "before", uiLanguage = UiLanguage.SIMPLIFIED_CHINESE)
		val active = before.applyChineseNewYear("holiday", lastDay, firstDay)
		assertEquals(UiLanguage.SIMPLIFIED_CHINESE, active.restoreExpiredHoliday(lastDay.plusDays(1)).uiLanguage)
		assertFailsWith<IllegalArgumentException> { before.applyChineseNewYear("holiday", lastDay, lastDay.plusDays(1)) }
	}

	@Test
	fun invalidSnapshotLeavesCurrentSettingsUntouched() {
		val root = Files.createTempDirectory("holiday-invalid")
		try {
			val file = root.resolve("settings.properties").toFile()
			file.writeText("themeCss=custom\nuiLanguage=SIMPLIFIED_CHINESE\nholidayEndDate=invalid\nholidayPreviousCss=old\nholidayAppliedCss=custom\nholidayPreviousLanguage=ENGLISH\nholidayRestoreCss=true\nholidayRestoreLanguage=true\n")
			val restored = AppSettingsStore(file) { lastDay.plusDays(1) }.settings.value
			assertEquals("custom", restored.themeCss)
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, restored.uiLanguage)
			assertNull(restored.holidayTheme)
			assertTrue(file.readText().contains("holidayEndDate=invalid"))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun reapplyingAfterManualChangesSnapshotsTheNewChoices() {
		val root = Files.createTempDirectory("holiday-reapply")
		try {
			var today = firstDay
			val store = AppSettingsStore(root.resolve("settings.properties").toFile()) { today }
			store.update { it.applyChineseNewYear("one", lastDay, today) }
			store.update { it.chooseTheme("custom").chooseUiLanguage(UiLanguage.ENGLISH) }
			store.update { it.applyChineseNewYear("two", lastDay, today) }
			today = lastDay.plusDays(1)
			store.expireHoliday()
			assertEquals("custom", store.settings.value.themeCss)
			assertEquals(UiLanguage.ENGLISH, store.settings.value.uiLanguage)
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
