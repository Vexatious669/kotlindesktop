package me.enivzoy.anilife.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import me.enivzoy.anilife.app.data.AppSettings

@OptIn(ExperimentalComposeUiApi::class)
class ErrorPanelLanguageTest {
	@Test
	fun translatedPanelRetainsRetryAction() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var retries = 0
		val scene = ImageComposeScene(440, 350, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) { ErrorPanel("100% external error", { retries++ }, Modifier.fillMaxWidth()) }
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
			scene.sendPointerEvent(PointerEventType.Press, Offset(220f, 180f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(220f, 180f))
			assertEquals(1, retries)
		} finally { scene.close() }
	}
}
