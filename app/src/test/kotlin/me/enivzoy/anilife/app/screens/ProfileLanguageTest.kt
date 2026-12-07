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
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText

@OptIn(ExperimentalComposeUiApi::class)
class ProfileLanguageTest {
	@Test
	fun profileTabsRecomposeAndPreserveSelectedIndex() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var selected = -1
		val scene = ImageComposeScene(600, 60, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) { TabPills(0) { selected = it } }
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
			scene.sendPointerEvent(PointerEventType.Press, Offset(300f, 20f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(300f, 20f))
			assertEquals(1, selected)
		} finally { scene.close() }
	}

	@Test
	fun connectionPanelRecomposesWithoutChangingTokenOrCallingAccountActions() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		val token = "example%token"
		var calls = 0
		val scene = ImageComposeScene(600, 700, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					UnlinkedProfile(true, { calls++ }, null, token, { calls++ }, true, false,
						{ calls++ }, { calls++ }, { calls++ })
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
			assertEquals(0, calls)
			assertEquals("加入于 July 2026", String.format(Locale.ROOT, UiText.PROFILE_JOINED.chinese, "July 2026"))
		} finally { scene.close() }
	}
}
