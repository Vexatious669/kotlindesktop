package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AutoDetectResult
import me.enivzoy.anilife.app.data.DetectedFolder
import me.enivzoy.anilife.app.data.LocalEpisode
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.core.model.AnimeCard

@OptIn(ExperimentalComposeUiApi::class)
class DownloadScanLanguageTest {
	@Test
	fun scanTemplatesPreserveNamesAndPercentages() {
		assertEquals("1 episodes · 100% Anime · 95% match", String.format(Locale.ROOT, UiText.DOWNLOAD_SCAN_MATCH.english, 1, "100% Anime", "95"))
		assertEquals("1 集 · 100% Anime · 匹配度 95%", String.format(Locale.ROOT, UiText.DOWNLOAD_SCAN_MATCH.chinese, 1, "100% Anime", "95"))
		assertEquals("已跳过 1 项 · 100% folder", String.format(Locale.ROOT, UiText.DOWNLOAD_SCAN_SKIPPED.chinese, 1, "100% folder"))
	}

	@Test
	fun scanReviewSwitchesLanguageAndRetainsActions() {
		val anime = AnimeCard(1, "100% Anime")
		val episode = LocalEpisode(anime, 1.0, "sub", Path.of("example.mp4"), 100)
		for (populated in listOf(false, true)) {
			val result = AutoDetectResult(if (populated) listOf(DetectedFolder("100% folder", listOf(anime), 0.95, listOf(episode))) else emptyList(), listOf("skipped 100%"))
			val language = mutableStateOf(UiLanguage.ENGLISH)
			var imports = 0
			val scene = ImageComposeScene(800, 600, Density(1f)) {
				CompositionLocalProvider(LocalUiLanguage provides language.value) {
					AniLifeTheme(AppSettings()) {
						ScanReview(result, emptyMap(), { _, _ -> }, {}, { imports++ })
					}
				}
			}
			try {
				for (frame in 0..10) scene.render(frame * 50_000_000L)
				val english = scene.render(550_000_000L).encodeToData()!!.use { it.bytes }
				language.value = UiLanguage.SIMPLIFIED_CHINESE
				Snapshot.sendApplyNotifications()
				for (frame in 12..22) scene.render(frame * 50_000_000L)
				val chinese = scene.render(1_150_000_000L).encodeToData()!!.use { it.bytes }
				assertFalse(english.contentEquals(chinese))
				assertEquals(0, imports)
				val add = Offset(715f, 35f)
				scene.sendPointerEvent(PointerEventType.Press, add)
				scene.sendPointerEvent(PointerEventType.Release, add)
				assertEquals(if (populated) 1 else 0, imports, "Import must be enabled only for matched folders")
				assertTrue(result.skipped.single().contains("100%"))
			} finally {
				scene.close()
			}
		}
	}
}
