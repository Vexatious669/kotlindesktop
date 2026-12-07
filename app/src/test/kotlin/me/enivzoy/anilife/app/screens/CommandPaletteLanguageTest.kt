package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import me.enivzoy.anilife.app.Screen
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.core.model.AnimeCard

@OptIn(ExperimentalComposeUiApi::class)
class CommandPaletteLanguageTest {
	@Test
	fun pagesRecomposeAndKeepNavigationInBothAreas() {
		for (cave in listOf(false, true)) {
			val language = mutableStateOf(UiLanguage.ENGLISH)
			var navigated: Screen? = null
			val scene = ImageComposeScene(500, 450, Density(1f)) {
				CompositionLocalProvider(LocalUiLanguage provides language.value) {
					AniLifeTheme(AppSettings()) {
						PaletteBody(false, cave, emptyList(), false, false, {}, { navigated = it })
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
				scene.sendPointerEvent(PointerEventType.Press, Offset(90f, 60f))
				scene.sendPointerEvent(PointerEventType.Release, Offset(90f, 60f))
				assertEquals(Screen.Home, navigated)
				scene.sendPointerEvent(PointerEventType.Press, Offset(90f, 250f))
				scene.sendPointerEvent(PointerEventType.Release, Offset(90f, 250f))
				assertEquals(if (cave) Screen.Settings else Screen.Providers, navigated)
			} finally { scene.close() }
		}
	}

	@Test
	fun resultSelectionKeepsOriginalAnimeId() {
		var opened: Long? = null
		val scene = ImageComposeScene(500, 250, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides UiLanguage.SIMPLIFIED_CHINESE) {
				AniLifeTheme(AppSettings()) {
					PaletteBody(true, false, listOf(AnimeCard(123, "100% Anime")), false, false, { opened = it }, {})
				}
			}
		}
		try {
			for (frame in 0..5) scene.render(frame * 50_000_000L)
			scene.sendPointerEvent(PointerEventType.Press, Offset(90f, 60f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(90f, 60f))
			assertEquals(123L, opened)
		} finally { scene.close() }
	}
}
