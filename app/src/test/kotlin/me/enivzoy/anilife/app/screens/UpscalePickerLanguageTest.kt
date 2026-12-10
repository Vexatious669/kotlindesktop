package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.LocalEpisode
import me.enivzoy.anilife.app.data.UpscaleMode
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.core.model.AnimeCard

@OptIn(ExperimentalComposeUiApi::class)
class UpscalePickerLanguageTest {
	@Test
	fun modeTranslationsPreserveEnglishAndTechnicalWarnings() {
		UpscaleMode.entries.forEach { mode ->
			assertEquals(mode.label, upscaleModeLabelKey(mode).english)
			assertEquals(mode.description, upscaleModeDescriptionKey(mode).english)
		}
		assertTrue(upscaleModeDescriptionKey(UpscaleMode.Fast4K).chinese.contains("并非 AI"))
		assertTrue(upscaleModeDescriptionKey(UpscaleMode.AIQuality).chinese.contains("集成显卡速度较慢"))
	}

	@Test
	fun emptyAndEpisodePickerSwitchLanguagesAndKeepCloseAction() {
		val episode = LocalEpisode(AnimeCard(1, "100% Anime"), 1.0, "sub", Path.of("example.mp4"), 100)
		val groups = groupUpscaleEpisodes(listOf(episode))
		for (width in listOf(400, 800)) {
			for (active in listOf(false, true)) {
				val language = mutableStateOf(UiLanguage.ENGLISH)
				var closes = 0
				var starts = 0
				val scene = ImageComposeScene(width, 700, Density(1f)) {
					CompositionLocalProvider(LocalUiLanguage provides language.value) {
						AniLifeTheme(AppSettings()) {
							UpscalePickerContent(
								groups = if (active) groups else emptyList(), active = if (active) groups.first() else null,
								selectedKeys = emptySet(), selectedCount = 0, mode = UpscaleMode.Fast4K,
								onOpenAnime = {}, onBack = {}, onToggle = {}, onSelectShow = {}, onClearShow = {},
								onClearAll = {}, onModeChange = {}, onDismiss = { closes++ }, onConfirm = { starts++ },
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
					assertFalse(english.contentEquals(chinese), "Expected translated picker at width=$width active=$active")
					val close = Offset(width - 36f, 42f)
					scene.sendPointerEvent(PointerEventType.Press, close)
					scene.sendPointerEvent(PointerEventType.Release, close)
					assertEquals(1, closes)
					assertEquals(0, starts)
				} finally {
					scene.close()
				}
			}
		}
	}
}
