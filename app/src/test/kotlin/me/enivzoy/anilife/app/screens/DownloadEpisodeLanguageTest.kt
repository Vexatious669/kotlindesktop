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
import kotlin.test.assertNull
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.LocalEpisode
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.core.model.AnimeCard

@OptIn(ExperimentalComposeUiApi::class)
class DownloadEpisodeLanguageTest {
	@Test
	fun seriesTemplatesKeepExternalValues() {
		assertEquals("2 episodes saved · 100%", String.format(Locale.ROOT, UiText.DOWNLOAD_SAVED_SUMMARY.english, 2, "100%"))
		assertEquals("已保存 2 集 · 100%", String.format(Locale.ROOT, UiText.DOWNLOAD_SAVED_SUMMARY.chinese, 2, "100%"))
		assertEquals("第 1.5 集缩略图", String.format(Locale.ROOT, UiText.DOWNLOAD_EPISODE_THUMBNAIL.chinese, "1.5"))
		assertEquals("Play Episode 1.5", String.format(Locale.ROOT, UiText.DOWNLOAD_PLAY_NUMBER.english, "1.5"))
	}

	@Test
	fun listAndGridRecomposeAndListActionsPreserveEpisode() {
		val entry = LocalEpisode(AnimeCard(1, "100% Anime"), 1.5, "sub", Path.of("example.mp4"), 100, "Original title")
		for (grid in listOf(false, true)) {
			val language = mutableStateOf(UiLanguage.ENGLISH)
			var played: Pair<String, String>? = null
			var removed: LocalEpisode? = null
			val scene = ImageComposeScene(800, 600, Density(1f)) {
				CompositionLocalProvider(LocalUiLanguage provides language.value) {
					AniLifeTheme(AppSettings()) {
						if (grid) DownloadEpisodeGridCard(entry, null, false, {}, { title, path -> played = title to path }, {}, { removed = it })
						else DownloadEpisodeRow(entry, null, false, {}, { title, path -> played = title to path }, {}, { removed = it })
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
				assertFalse(english.contentEquals(chinese), "Language switch should redraw grid=$grid")
				assertNull(played)
				assertNull(removed)
				if (!grid) {
					val play = Offset(670f, 47f)
					scene.sendPointerEvent(PointerEventType.Press, play)
					scene.sendPointerEvent(PointerEventType.Release, play)
					assertEquals(entry.anime.title to entry.path.toUri().toString(), played)
					assertNull(removed)
				}
			} finally {
				scene.close()
			}
		}
	}
}
