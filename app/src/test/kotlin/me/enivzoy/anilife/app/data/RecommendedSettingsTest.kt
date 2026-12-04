package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecommendedSettingsTest {
	@Test
	fun applyingRecommendationsChangesOnlyTheListedSettings() {
		val original = AppSettings(
			expSmartDownloads = false,
			highRefreshRateUi = false,
			resumePlayback = false,
			checkUpdatesOnLaunch = false,
			expDebouncedSearch = false,
			expSmartDownloadsStartAfter = 0,
			diagnosticsEnabled = false,
			reducedMotion = true,
			themeMode = "FROSTED_GLASS",
			themeCss = me.enivzoy.anilife.app.ui.ThemeCss.presetStylesheet(me.enivzoy.anilife.app.ui.ThemeCss.christmasPreset),
			visualEffectsEnabled = false,
			appearanceEffect = AppearanceEffect.LANTERNS,
			audio = "dub",
		)
		val expected = original.copy(
			expSmartDownloads = true,
			highRefreshRateUi = true,
			resumePlayback = true,
			checkUpdatesOnLaunch = true,
			expDebouncedSearch = true,
		)
		val updated = applyRecommendedSettings(original)
		assertEquals(expected, updated)
		assertTrue(updated.effectiveDiagnosticsEnabled)
		assertFalse(updated.diagnosticsEnabled)
		assertEquals(updated, applyRecommendedSettings(updated))
		assertTrue(RecommendedSetting.entries.all { it.isEnabled(updated) })
	}

	@Test
	fun individualRecommendationsAndApplyAllPersist() {
		val root = Files.createTempDirectory("AniLife-recommended-settings")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			RecommendedSetting.entries.forEach { recommendation ->
				store.update { recommendation.setEnabled(it, false) }
				assertFalse(recommendation.isEnabled(AppSettingsStore(file).settings.value))
				store.update { recommendation.setEnabled(it, true) }
				assertTrue(recommendation.isEnabled(AppSettingsStore(file).settings.value))
			}
			store.update { it.copy(expSmartDownloads = false, highRefreshRateUi = false, expSmartDownloadsStartAfter = 3) }
			store.update(::applyRecommendedSettings)
			val restored = AppSettingsStore(file).settings.value
			assertTrue(RecommendedSetting.entries.all { it.isEnabled(restored) })
			assertEquals(3, restored.expSmartDownloadsStartAfter)
			assertFalse(restored.diagnosticsEnabled)
			assertTrue(restored.effectiveDiagnosticsEnabled)
			store.update { RecommendedSetting.SMART_DOWNLOADS.setEnabled(it, false) }
			assertFalse(AppSettingsStore(file).settings.value.effectiveDiagnosticsEnabled)
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
