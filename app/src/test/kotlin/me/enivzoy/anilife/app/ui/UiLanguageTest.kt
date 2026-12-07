package me.enivzoy.anilife.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettingsStore
import me.enivzoy.anilife.app.data.HomeSection
import me.enivzoy.anilife.core.model.GENRES
import java.util.Locale

class UiLanguageTest {
	@Test
	fun defaultsToEnglishAndPersistsChineseWithoutChangingPlaybackLanguages() {
		val root = Files.createTempDirectory("AniLife-ui-language")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			assertEquals(UiLanguage.ENGLISH, store.settings.value.uiLanguage)
			val before = store.settings.value
			store.update { it.copy(uiLanguage = UiLanguage.SIMPLIFIED_CHINESE) }
			val restored = AppSettingsStore(file).settings.value
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, restored.uiLanguage)
			assertEquals(before.audio, restored.audio)
			assertEquals(before.preferredAudioLanguage, restored.preferredAudioLanguage)
			assertEquals(before.subtitleLanguage, restored.subtitleLanguage)
			assertTrue(restored.diagnosticsLocked)
			assertTrue("interface-language" in restored.experimentalFeatureNames)
			store.update { it.copy(uiLanguage = UiLanguage.ENGLISH) }
			assertFalse(AppSettingsStore(file).settings.value.diagnosticsLocked)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun interfaceAndTitleLanguagesRemainIndependentAcrossReloads() {
		val root = Files.createTempDirectory("AniLife-title-ui-language")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			store.update { it.copy(titleLanguage = "romaji", uiLanguage = UiLanguage.SIMPLIFIED_CHINESE) }
			var restored = AppSettingsStore(file).settings.value
			assertEquals("romaji", restored.titleLanguage)
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, restored.uiLanguage)
			store.update { it.copy(uiLanguage = UiLanguage.ENGLISH) }
			restored = AppSettingsStore(file).settings.value
			assertEquals("romaji", restored.titleLanguage)
			assertEquals(UiLanguage.ENGLISH, restored.uiLanguage)
			store.update { it.copy(titleLanguage = "native", uiLanguage = UiLanguage.SIMPLIFIED_CHINESE) }
			store.update { it.copy(titleLanguage = "english") }
			restored = AppSettingsStore(file).settings.value
			assertEquals("english", restored.titleLanguage)
			assertEquals(UiLanguage.SIMPLIFIED_CHINESE, restored.uiLanguage)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun invalidSavedLanguageUsesEnglish() {
		assertEquals(UiLanguage.ENGLISH, UiLanguage.parse(null))
		assertEquals(UiLanguage.ENGLISH, UiLanguage.parse("unknown"))
	}

	@Test
	fun recoveryOverrideDoesNotModifySavedPreference() {
		assertTrue(englishOverrideEnabled("true", null))
		assertTrue(englishOverrideEnabled(null, "1"))
		assertFalse(englishOverrideEnabled("false", "0"))
		assertEquals(UiLanguage.ENGLISH, effectiveUiLanguage(UiLanguage.SIMPLIFIED_CHINESE, true))
		assertEquals(UiLanguage.SIMPLIFIED_CHINESE, effectiveUiLanguage(UiLanguage.SIMPLIFIED_CHINESE, false))
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun languageChangesRecomposeWithoutRestarting() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var displayed = ""
		val scene = ImageComposeScene(200, 80, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				displayed = uiText(UiText.SETTINGS)
			}
		}
		try {
			scene.render(0)
			assertEquals("Settings", displayed)
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			scene.render(50_000_000L)
			assertEquals("设置", displayed)
			language.value = UiLanguage.ENGLISH
			Snapshot.sendApplyNotifications()
			scene.render(100_000_000L)
			assertEquals("Settings", displayed)
		} finally {
			scene.close()
		}
	}

	@Test
	fun homepageKeysCoverEverySectionAndKeepEnglishLabels() {
		HomeSection.entries.forEach { section ->
			val key = homeSectionKey(section)
			assertEquals(section.label, key.inLanguage(UiLanguage.ENGLISH))
			assertTrue(key.inLanguage(UiLanguage.SIMPLIFIED_CHINESE).isNotBlank())
		}
	}

	@Test
	fun genreLabelsPreserveFilterIdentifiersAndUnknownValues() {
		GENRES.forEach { genre ->
			assertEquals(genre, genreText(genre, UiLanguage.ENGLISH))
			assertTrue(genreText(genre, UiLanguage.SIMPLIFIED_CHINESE) != genre, genre)
		}
		assertEquals("科幻", genreText("Sci-Fi", UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("New genre %s", genreText("New genre %s", UiLanguage.SIMPLIFIED_CHINESE))
	}

	@Test
	fun dynamicTemplatesKeepExternalTextIntact() {
		val title = "100% Anime"
		assertEquals("Because you watched 100% Anime", String.format(Locale.ROOT, UiText.BECAUSE_YOU_WATCHED_TITLE.english, title))
		assertEquals("因为你观看了 100% Anime", String.format(Locale.ROOT, UiText.BECAUSE_YOU_WATCHED_TITLE.chinese, title))
		assertEquals("科幻 中的“100% Anime”", String.format(Locale.ROOT, UiText.QUERY_IN_GENRE.chinese, title, "科幻"))
		assertEquals("查看 100% Anime", String.format(Locale.ROOT, UiText.PROVIDER_INSPECT.chinese, title))
		assertEquals("3 列", String.format(Locale.ROOT, UiText.GRID_COLUMNS.chinese, 3))
		assertEquals("3 columns", String.format(Locale.ROOT, UiText.GRID_COLUMNS.english, 3))
		assertEquals("查看首选服务器 100% Anime", String.format(Locale.ROOT, UiText.SERVER_INSPECT_RANK.chinese, "首选", title))
		assertEquals("服务器发现失败：100% Anime", String.format(Locale.ROOT, UiText.SERVER_DISCOVERY_FAILED.chinese, title))
	}

	@Test
	fun catalogProvidesBothLanguages() {
		UiText.entries.forEach { key ->
			assertTrue(key.inLanguage(UiLanguage.ENGLISH).isNotBlank(), key.name)
			assertTrue(key.inLanguage(UiLanguage.SIMPLIFIED_CHINESE).isNotBlank(), key.name)
		}
		assertEquals("Settings", UiText.SETTINGS.inLanguage(UiLanguage.ENGLISH))
		assertEquals("设置", UiText.SETTINGS.inLanguage(UiLanguage.SIMPLIFIED_CHINESE))
	}
}
