package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.ServerPreference
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText

@OptIn(ExperimentalComposeUiApi::class)
class ServerLanguageRenderTest {
	@Test
	fun browserAndInspectorRecomposeAtNarrowAndWideWidths() {
		val rows = listOf(
			ServerPreference("Provider 100%", "One", audioKinds = setOf("sub", "dub")),
			ServerPreference("Other", "Two", enabled = false),
			ServerPreference("Other", "Three"),
			ServerPreference("Other", "Four"),
		)
		val settings = AppSettings(serverPriority = rows)
		for (width in listOf(420, 1000)) {
			for (inspector in listOf(false, true)) {
				val language = mutableStateOf(UiLanguage.ENGLISH)
				val scene = ImageComposeScene(width, 900, Density(1f)) {
					CompositionLocalProvider(LocalUiLanguage provides language.value) {
						AniLifeTheme(settings) {
							Column {
								if (inspector) InspectorContent(rows.first(), rows, settings, UiText.SERVER_PIN_ERROR, {}, {})
								else ServerBrowser(settings, {}, {})
							}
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
					assertFalse(english.contentEquals(chinese), "Language switch should redraw inspector=$inspector width=$width")
				} finally {
					scene.close()
				}
			}
		}
	}
}
