package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText

@OptIn(ExperimentalComposeUiApi::class)
class PlayerPanelLanguageTest {
	@Test
	fun panelNamesAndDynamicLabelsPreserveValues() {
		assertEquals("Sources", panelTitleKey("sources").english)
		assertEquals("音频", panelTitleKey("audio").chinese)
		assertEquals("字幕", panelTitleKey("subtitles").chinese)
		assertEquals("Settings", panelTitleKey("settings").english)
		assertEquals("Available from this server · 100%", String.format(Locale.ROOT, UiText.PLAYER_SUB_AVAILABLE.english, "100%"))
		assertEquals("此服务器提供 · 100%", String.format(Locale.ROOT, UiText.PLAYER_SUB_AVAILABLE.chinese, "100%"))
		assertEquals("第 12.5 集", String.format(Locale.ROOT, UiText.PLAYER_EPISODE.chinese, "12.5"))
	}

	@Test
	fun playerPanelsRecomposeAndCloseInBothLanguages() {
		for (panel in listOf("sources", "audio", "episodes", "subtitles", "settings")) {
			for (width in listOf(420, 800)) {
				val language = mutableStateOf(UiLanguage.ENGLISH)
				var dismissals = 0
				val scene = ImageComposeScene(width, 700, Density(1f)) {
					CompositionLocalProvider(LocalUiLanguage provides language.value) {
						AniLifeTheme(AppSettings()) {
							PlayerPanelLayer(
								panel = panel, onDismiss = { dismissals++ },
								sources = emptyList(), selectedSourceUrl = null,
								canFindMore = true, searchingServers = false, serverSearchStatus = null,
								onFindMore = {}, onCancelFindMore = {}, subtitles = emptyList(), subtitleSources = emptyList(),
								audioChoices = emptyList(), audioResolving = false, audioError = null,
								episodes = emptyList(), currentEpisode = null, posterUrl = null,
								volume = 50f, onVolumeChange = {}, speed = 1f, onSpeedChange = {},
								screenSize = "fit", onScreenSizeChange = {}, resolution = "auto", onResolutionChange = {},
								autoplayNext = false, onAutoplayNextChange = {}, onAudioChoice = {}, onSourceSelect = {},
								onEpisodeSelect = {}, onSubtitleSelect = { _, _ -> },
							)
						}
					}
				}
				try {
					for (frame in 0..3) scene.render(frame * 50_000_000L)
					val english = scene.render(200_000_000L).encodeToData()!!.use { it.bytes }
					val close = Offset(width - 40f, 35f)
					scene.sendPointerEvent(PointerEventType.Press, close)
					scene.sendPointerEvent(PointerEventType.Release, close)
					assertEquals(1, dismissals, "English close should work for $panel at $width")
					language.value = UiLanguage.SIMPLIFIED_CHINESE
					Snapshot.sendApplyNotifications()
					for (frame in 5..8) scene.render(frame * 50_000_000L)
					val chinese = scene.render(450_000_000L).encodeToData()!!.use { it.bytes }
					assertTrue(english.isNotEmpty() && chinese.isNotEmpty())
					assertFalse(english.contentEquals(chinese), "Language switch should redraw $panel at $width")
					scene.sendPointerEvent(PointerEventType.Press, close)
					scene.sendPointerEvent(PointerEventType.Release, close)
					assertEquals(2, dismissals, "Chinese close should work for $panel at $width")
				} finally {
					scene.close()
				}
			}
		}
	}
}
