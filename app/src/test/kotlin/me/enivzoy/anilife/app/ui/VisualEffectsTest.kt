package me.enivzoy.anilife.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppSettingsStore
import me.enivzoy.anilife.app.ui.theme.GlassStyle
import me.enivzoy.anilife.app.ui.theme.ThemeMode
import me.enivzoy.anilife.app.ui.theme.glassStyle

class VisualEffectsTest {
	@Test
	fun christmasThemeAndEffectsPersistWithoutChangingCustomColors() {
		val root = Files.createTempDirectory("AniLife-christmas-settings")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			assertTrue(store.settings.value.visualEffectsEnabled)
			val css = ":root {\n  --primary: #123456;\n}"
			store.update { it.copy(themeMode = "CHRISTMAS", visualEffectsEnabled = false, themeCss = css) }
			val restored = AppSettingsStore(file).settings.value
			assertEquals("CHRISTMAS", restored.themeMode)
			assertFalse(restored.visualEffectsEnabled)
			assertEquals(css, restored.themeCss)
			assertEquals(ThemeMode.CHRISTMAS, ThemeMode.fromStorage(restored.themeMode))
			assertEquals(GlassStyle.LEGACY, ThemeMode.CHRISTMAS.glassStyle)
			store.update { it.copy(themeMode = "DEFAULT") }
			assertEquals(css, AppSettingsStore(file).settings.value.themeCss)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun effectsRespectPreferenceReducedMotionAndPlayback() {
		val settings = AppSettings()
		assertTrue(visualEffectsActive(settings, playing = false))
		assertFalse(visualEffectsActive(settings.copy(visualEffectsEnabled = false), playing = false))
		assertFalse(visualEffectsActive(settings.copy(reducedMotion = true), playing = false))
		assertFalse(visualEffectsActive(settings, playing = true))
	}

	@Test
	fun snowLoopsAndStaysInsideTheOverlay() {
		repeat(42) { index ->
			val start = snowPosition(index, 0f)
			val end = snowPosition(index, 1f)
			assertTrue(start.x in 0f..1f && start.y >= 0f && start.y < 1f)
			assertTrue(abs(start.x - end.x) < 0.00001f)
			assertTrue(abs(start.y - end.y) < 0.00001f)
		}
	}

	@Test
	fun festivePaletteUsesExistingTokensAndReadableText() {
		val colors = ThemeCss.christmasColors
		assertTrue(colors.keys.all { key -> ThemeCss.tokens.any { it.name == key } })
		fun contrast(first: String, second: String): Float {
			val a = Color(colors.getValue(first)).luminance()
			val b = Color(colors.getValue(second)).luminance()
			return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
		}
		assertTrue(contrast("foreground", "background") >= 4.5f)
		assertTrue(contrast("card-foreground", "card") >= 4.5f)
		assertTrue(contrast("primary-foreground", "primary") >= 4.5f)
		assertTrue(contrast("secondary-foreground", "secondary") >= 4.5f)
	}

	@Test
	fun christmasOverridesAreTemporaryAndOtherThemesKeepCustomCss() {
		val original = AppSettings(themeCss = ":root {\n  --primary: #123456;\n}")
		try {
			AniLifeColors.update(original.copy(themeMode = "CHRISTMAS"))
			assertEquals(Color(ThemeCss.christmasColors.getValue("primary")), AniLifeColors.Primary)
			AniLifeColors.update(original)
			assertEquals(Color(0xFF123456), AniLifeColors.Primary)
		} finally {
			AniLifeColors.update(AppSettings())
		}
	}
}
