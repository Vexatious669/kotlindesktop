package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.DefaultPlayerKeyBindings
import me.enivzoy.anilife.app.data.PlayerAction
import me.enivzoy.anilife.app.data.playerKeyLabel
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.app.ui.playerActionText
import me.enivzoy.anilife.app.ui.playerKeyText

@OptIn(ExperimentalComposeUiApi::class)
class PlayerSubtitleSettingsLanguageTest {
	@Test
	fun actionsAndKeysPreserveEnglishAndTranslateChinese() {
		PlayerAction.entries.forEach { action ->
			val key = playerActionText(action)
			assertEquals(action.label, key.english)
			assertTrue(key.chinese.isNotBlank())
		}
		DefaultPlayerKeyBindings.values.forEach { key ->
			assertEquals(playerKeyLabel(key), playerKeyText(key, UiLanguage.ENGLISH))
		}
		assertEquals("空格", playerKeyText(Key.Spacebar, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals(playerKeyLabel(Key.L), playerKeyText(Key.L, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("不透明度 75%", String.format(Locale.ROOT, UiText.CAPTION_OPACITY.chinese, 75))
		assertEquals("距底部 3%", String.format(Locale.ROOT, UiText.CAPTION_FROM_BOTTOM.chinese, 3))
		assertEquals("已将 空格 绑定到播放 / 暂停", String.format(Locale.ROOT, UiText.SHORTCUT_SAVED.chinese, "空格", "播放 / 暂停"))
	}

	@Test
	fun playerAndSubtitleScreensRecomposeWithoutChangingSettings() {
		for (subtitle in listOf(false, true)) {
			val language = mutableStateOf(UiLanguage.ENGLISH)
			val settings = AppSettings(audio = "dub", subtitleLanguage = "ja", captionPreset = "classic")
			var changes = 0
			val scene = ImageComposeScene(1100, 1300, Density(1f)) {
				CompositionLocalProvider(LocalUiLanguage provides language.value) {
					AniLifeTheme(settings) {
						Column {
							if (subtitle) SubtitleSettings(settings, { changes++ })
							else PlayerSettings(settings, { changes++ }, null, {}, null)
						}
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
				assertFalse(english.contentEquals(chinese), "subtitle=$subtitle")
				assertEquals(0, changes)
				assertEquals("dub", settings.audio)
				assertEquals("ja", settings.subtitleLanguage)
			} finally {
				scene.close()
			}
		}
	}
}
