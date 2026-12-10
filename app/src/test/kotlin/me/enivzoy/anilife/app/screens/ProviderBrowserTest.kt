package me.enivzoy.anilife.app.screens

import java.nio.file.Paths
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.ImportedProviderState
import me.enivzoy.anilife.app.data.ImportedProviderStatus
import me.enivzoy.anilife.app.data.ImportedWasmProvider
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage

class ProviderBrowserTest {
	private val providers = listOf(
		provider("Alpha.wasm", ImportedProviderState.Ready),
		provider("Beta.wasm", ImportedProviderState.Unsupported),
		provider("Bad.wasm", ImportedProviderState.Invalid),
	)

	private fun provider(name: String, state: ImportedProviderState) =
		ImportedProviderStatus(ImportedWasmProvider(name, Paths.get(name), 1024, "hash"), state)

	@Test
	fun filtersByTrimmedNameAndActualValidationState() {
		assertEquals(providers, filterProviders(providers, " ", null))
		assertEquals(listOf(providers[0]), filterProviders(providers, " ALPHA ", ImportedProviderState.Ready))
		assertEquals(listOf(providers[1]), filterProviders(providers, "", ImportedProviderState.Unsupported))
		assertEquals(listOf(providers[2]), filterProviders(providers, "bad", ImportedProviderState.Invalid))
		assertEquals(emptyList(), filterProviders(providers, "alpha", ImportedProviderState.Invalid))
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun providerBrowserRendersAndRecomposesInBothLanguagesAtDifferentWidths() {
		for (width in listOf(420, 1000)) {
			val language = mutableStateOf(UiLanguage.ENGLISH)
			val scene = ImageComposeScene(width, 700, Density(1f)) {
				CompositionLocalProvider(LocalUiLanguage provides language.value) {
					AniLifeTheme(AppSettings()) {
						Column { ProviderBrowser(providers, "3x6", {}, {}) }
					}
				}
			}
			try {
				for (frame in 0..3) scene.render(frame * 50_000_000L)
				val english = scene.render(200_000_000L).encodeToData()!!.use { it.bytes }
				language.value = UiLanguage.SIMPLIFIED_CHINESE
				Snapshot.sendApplyNotifications()
				for (frame in 5..8) scene.render(frame * 50_000_000L)
				val chinese = scene.render(450_000_000L).encodeToData()!!.use { it.bytes }
				assertTrue(english.isNotEmpty() && chinese.isNotEmpty())
				assertFalse(english.contentEquals(chinese), "Language change should redraw the browser at width $width")
			} finally {
				scene.close()
			}
		}
	}

	@Test
	fun columnsFitWindowAndPagesClampAfterFilteringOrResize() {
		assertEquals(1, browserGridColumns(5, 100f, 180f))
		assertEquals(2, browserGridColumns(5, 366f, 180f))
		assertEquals(5, browserGridColumns(5, 924f, 180f))
		assertEquals(1, browserGridColumns(1, 2000f, 180f))
		val pageSize = browserGridColumns(5, 366f, 180f) * 4
		assertEquals(8, pageSize)
		assertEquals(3, serverPageCount(20, pageSize))
		assertEquals(2, serverPageIndex(9, 20, pageSize))
		assertEquals(0, serverPageIndex(2, 1, pageSize))
		assertEquals(0, serverPageIndex(1, 0, pageSize))
	}
}
