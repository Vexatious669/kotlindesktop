package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.time.LocalDate
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppearanceEffect
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.RemoteTheme
import me.enivzoy.anilife.app.ui.RemoteThemeSource
import me.enivzoy.anilife.app.ui.ScheduledHoliday
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.ThemeCss

@OptIn(ExperimentalComposeUiApi::class)
class RemotePresetControlsTest {
	@Test
	fun confirmedScheduledChineseHolidayChangesLanguageOnlyForHolidaySource() {
		val start = LocalDate.of(2027, 1, 30)
		val end = LocalDate.of(2027, 2, 13)
		val theme = RemoteTheme(ThemeCss.christmasPreset, AppearanceEffect.SNOW, ScheduledHoliday("chinese-new-year.json", start, end))
		val before = AppSettings(themeCss = "original")
		val applied = applyConfirmedRemotePreset(before, RemoteThemeSource.HOLIDAY, theme, end)
		assertEquals(UiLanguage.SIMPLIFIED_CHINESE, applied.uiLanguage)
		assertEquals("original", applied.holidayTheme?.previousCss)
		assertEquals(end, applied.holidayTheme?.endDate)
		assertFailsWith<IllegalArgumentException> { applyConfirmedRemotePreset(before, RemoteThemeSource.HOLIDAY, theme, end.plusDays(1)) }
		assertFailsWith<IllegalArgumentException> { applyConfirmedRemotePreset(before, RemoteThemeSource.HOLIDAY, theme, start.minusDays(1)) }
		val community = applyConfirmedRemotePreset(before, RemoteThemeSource.COMMUNITY, theme, end)
		assertEquals(UiLanguage.ENGLISH, community.uiLanguage)
		assertNull(community.holidayTheme)
	}

	@Test
	fun appearanceLinksScrollToEachPreset() {
		RemoteThemeSource.entries.forEach { source ->
			var reached = 0
			lateinit var scrollState: ScrollState
			val scene = ImageComposeScene(800, 600, Density(1f)) {
				AniLifeTheme(AppSettings()) {
					val scroll = rememberScrollState()
					scrollState = scroll
					Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
						AppearanceSettings(AppSettings(), {}, source) { reached++ }
					}
				}
			}
			try {
				for (frame in 0..100) scene.render(frame * 50_000_000L)
				assertEquals(1, reached, "$source link")
				assertTrue(scrollState.value > 500, "$source must scroll to its control, was ${scrollState.value}, max ${scrollState.maxValue}")
			} finally {
				scene.close()
			}
		}
	}

	@Test
	fun bothRecommendationsOfferIndependentOpenAndLoadActions() {
		RemoteThemeSource.entries.forEach { source ->
			var opens = 0
			var loads = 0
			var applied = 0
			val scene = ImageComposeScene(700, 160, Density(1f)) {
				AniLifeTheme(AppSettings()) {
					Column {
						RemotePresetLoader(
							source = source,
							onSettingsChange = { applied++ },
							onOpenAppearance = { opens++ },
							loadTheme = {
								assertEquals(source, it)
								loads++
								RemoteTheme(ThemeCss.christmasPreset, AppearanceEffect.SNOW)
							},
						)
					}
				}
			}
			try {
				for (frame in 0..3) scene.render(frame * 50_000_000L)
				scene.sendPointerEvent(PointerEventType.Press, Offset(560f, 35f))
				scene.sendPointerEvent(PointerEventType.Release, Offset(560f, 35f))
				scene.render(250_000_000L)
				assertEquals(1, opens, "$source open")
				assertEquals(0, loads)
				scene.sendPointerEvent(PointerEventType.Press, Offset(670f, 35f))
				scene.sendPointerEvent(PointerEventType.Release, Offset(670f, 35f))
				for (frame in 6..12) scene.render(frame * 50_000_000L)
				assertEquals(1, loads, "$source load")
				assertEquals(0, applied, "Loading must not apply without confirmation")
			} finally {
				scene.close()
			}
		}
	}
}
