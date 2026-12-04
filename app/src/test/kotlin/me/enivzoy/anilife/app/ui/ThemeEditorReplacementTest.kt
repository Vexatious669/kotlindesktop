package me.enivzoy.anilife.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import me.enivzoy.anilife.app.data.AppSettings

@OptIn(ExperimentalComposeUiApi::class)
class ThemeEditorReplacementTest {
	@Test
	fun externalPresetUpdatesEditorAndDoesNotWriteOldDraftBack() {
		val first = ":root {\n  --primary: #123456;\n}"
		val replacement = ":root {\n  --primary: #F0C875;\n  --background: #091510;\n}"
		var css by mutableStateOf(first)
		var writes = 0
		val scene = ImageComposeScene(800, 700, Density(1f)) {
			AniLifeTheme(AppSettings()) {
				ThemeEditor(css = css, onChange = { css = it; writes++ })
			}
		}
		val expected = ImageComposeScene(800, 700, Density(1f)) {
			AniLifeTheme(AppSettings()) {
				ThemeEditor(css = replacement, onChange = {})
			}
		}
		try {
			scene.render(0)
			scene.render(50_000_000L)
			css = replacement
			for (frame in 2..12) scene.render(frame * 50_000_000L)
			for (frame in 0..12) expected.render(frame * 50_000_000L)
			val updated = scene.render(700_000_000L).encodeToData()!!.use { it.bytes }
			val baseline = expected.render(700_000_000L).encodeToData()!!.use { it.bytes }
			assertFalse(updated.isEmpty())
			assertContentEquals(baseline, updated)
			assertFalse(writes > 0)
		} finally {
			scene.close()
			expected.close()
		}
	}
}
