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
import me.enivzoy.anilife.app.data.AutoDetectStatus
import me.enivzoy.anilife.app.data.AutoDetectSkipped
import me.enivzoy.anilife.app.data.AutoDetectSkipReason
import me.enivzoy.anilife.app.data.BackupDocument
import me.enivzoy.anilife.app.data.AccountTransferNotice
import me.enivzoy.anilife.app.data.RestoreSummary
import me.enivzoy.anilife.app.screens.DataResult
import me.enivzoy.anilife.app.screens.dataResultText
import me.enivzoy.anilife.app.screens.SettingsPage
import me.enivzoy.anilife.app.screens.searchSettings
import me.enivzoy.anilife.app.screens.autoDetectStatusText
import me.enivzoy.anilife.app.screens.autoDetectSkippedText
import me.enivzoy.anilife.app.screens.backupDescription
import me.enivzoy.anilife.app.screens.UpdateCheckStatus
import me.enivzoy.anilife.app.screens.updateCheckText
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

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun updateStatusRecomposesAndPreservesErrorDetails() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var displayed = ""
		val scene = ImageComposeScene(200, 80, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				displayed = updateCheckText(UpdateCheckStatus.Failed("100% unavailable"))
			}
		}
		try {
			scene.render(0)
			assertEquals("Update check failed: 100% unavailable", displayed)
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			scene.render(50_000_000L)
			assertEquals("检查更新失败：100% unavailable", displayed)
		} finally {
			scene.close()
		}
	}

	@Test
	fun settingsSearchFindsChineseAndEnglishWithoutChangingDestinations() {
		val chinese = searchSettings("下载文件夹", false, UiLanguage.SIMPLIFIED_CHINESE)
		assertTrue(chinese.any { it.label == "Download folder" && it.page == SettingsPage.Downloads })
		assertTrue(searchSettings("directory", false, UiLanguage.SIMPLIFIED_CHINESE).any { it.page == SettingsPage.Downloads })
		assertTrue(searchSettings("下载文件夹", true, UiLanguage.SIMPLIFIED_CHINESE).none { it.page == SettingsPage.Downloads })
		assertTrue(searchSettings("迪斯科", false, UiLanguage.SIMPLIFIED_CHINESE).none { it.page == SettingsPage.Cave })
		assertTrue(searchSettings("迪斯科", true, UiLanguage.SIMPLIFIED_CHINESE).any { it.page == SettingsPage.Cave })
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun autoDetectStatusSwitchesLanguage() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var displayed = ""
		val scene = ImageComposeScene(200, 80, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				displayed = autoDetectStatusText(AutoDetectStatus.Summary(2, 1, 0))
			}
		}
		try {
			scene.render(0)
			assertEquals("2 ready, 1 to confirm", displayed)
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			scene.render(50_000_000L)
			assertEquals("2 个已就绪, 1 个待确认", displayed)
		} finally {
			scene.close()
		}
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun backupCountsAndScanReasonsPreserveUserText() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var backup = ""
		var reason = ""
		val document = BackupDocument(customListCount = 2, loginServices = listOf("account"))
		val skipped = AutoDetectSkipped("100% folder", AutoDetectSkipReason.NO_MATCH, "100% title")
		val scene = ImageComposeScene(200, 80, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				backup = backupDescription(document)
				reason = autoDetectSkippedText(skipped)
			}
		}
		try {
			scene.render(0)
			assertEquals("2 lists · 1 login", backup)
			assertEquals("100% folder: no AniList match for \"100% title\"", reason)
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			scene.render(50_000_000L)
			assertEquals("2 个列表 · 1 个登录信息", backup)
			assertEquals("100% folder：AniList 中没有与“100% title”匹配的作品", reason)
		} finally {
			scene.close()
		}
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun restoreFeedbackExplainsUnrestoredDataAndAccountChanges() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var displayed = ""
		val notice = AccountTransferNotice("MyAnimeList", added = 2, failed = 1)
		val summary = RestoreSummary(0, 0, 0, listOf("2 custom lists", "logins (sign in under Accounts & sync instead)"), accountNote = notice.english(), accountNotice = notice)
		val document = BackupDocument(customListCount = 2, loginServices = listOf("service"))
		val scene = ImageComposeScene(200, 80, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				displayed = dataResultText(DataResult.Restored(summary, document))
			}
		}
		try {
			scene.render(0)
			assertTrue(displayed.contains("2 custom lists"))
			assertTrue(displayed.contains("2 added to MyAnimeList Plan to Watch, 1 could not be added."))
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			scene.render(50_000_000L)
			assertTrue(displayed.contains("2 个自定义列表"))
			assertTrue(displayed.contains("登录信息"))
			assertTrue(displayed.contains("已将 2 部作品添加到 MyAnimeList 的计划观看列表"))
			assertTrue(displayed.contains("1 部作品无法添加"))
		} finally {
			scene.close()
		}
	}

	@Test
	fun shippedPresetsTranslateWithoutChangingCustomNames() {
		ThemeCss.colorPresets.forEach { preset ->
			val labels = requireNotNull(shippedPresetLabels(preset))
			assertEquals(preset.name, labels.first.english)
			assertEquals(preset.description, labels.second.english)
			assertEquals(null, shippedPresetLabels(preset.copy()))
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
		assertEquals("这将永久删除 2 个已生成的回顾文件，包括较早的回顾。下载的剧集不会被删除。", String.format(Locale.ROOT, UiText.DL_SETTING_RECAPS_WARNING.chinese, 2))
		assertEquals("已定义 3 / 20 个颜色标记", String.format(Locale.ROOT, UiText.THEME_EDITOR_DEFINED.chinese, 3, 20))
		assertEquals("Line 3: 100% Anime", String.format(Locale.ROOT, UiText.THEME_EDITOR_LINE.english, 3, title))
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
