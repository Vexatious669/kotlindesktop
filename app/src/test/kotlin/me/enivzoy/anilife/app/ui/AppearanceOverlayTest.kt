package me.enivzoy.anilife.app.ui

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppSettingsStore
import me.enivzoy.anilife.app.data.AppearanceEffect

class AppearanceOverlayTest {
	@Test
	fun choicesPersistAndUnknownValuesDefaultToFollowingPreset() {
		val root = Files.createTempDirectory("AniLife-appearance-effects")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			assertEquals(AppearanceEffect.AUTO, store.settings.value.appearanceEffect)
			AppearanceEffect.entries.forEach { effect ->
				store.update { it.copy(appearanceEffect = effect) }
				assertEquals(effect, AppSettingsStore(file).settings.value.appearanceEffect)
			}
			file.writeText("appearanceEffect=UNKNOWN\n")
			assertEquals(AppearanceEffect.AUTO, AppSettingsStore(file).settings.value.appearanceEffect)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun selectionAndGlobalControlsResolvePredictably() {
		val christmas = ThemeCss.presetStylesheet(ThemeCss.christmasPreset)
		val settings = AppSettings(themeCss = christmas)
		assertEquals(AppearanceEffect.SNOW, effectiveAppearanceEffect(settings, false))
		assertEquals(AppearanceEffect.NONE, effectiveAppearanceEffect(settings.copy(themeCss = ThemeCss.defaultCss()), false))
		AppearanceEffect.entries.filter { it != AppearanceEffect.AUTO }.forEach { effect ->
			val chosen = settings.copy(appearanceEffect = effect)
			assertEquals(effect, effectiveAppearanceEffect(chosen, false))
			assertEquals(effect, effectiveAppearanceEffect(chosen.copy(themeCss = ThemeCss.defaultCss()), false))
			assertEquals(AppearanceEffect.NONE, effectiveAppearanceEffect(chosen.copy(visualEffectsEnabled = false), false))
			assertEquals(AppearanceEffect.NONE, effectiveAppearanceEffect(chosen.copy(reducedMotion = true), false))
			assertEquals(AppearanceEffect.NONE, effectiveAppearanceEffect(chosen, true))
		}
		assertTrue(ThemeCss.hasSnowfall(christmas))
		assertFalse(ThemeCss.hasSnowfall(ThemeCss.defaultCss()))
	}
}
