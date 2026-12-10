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
import me.enivzoy.anilife.app.data.LocalEpisode
import me.enivzoy.anilife.app.data.UpscaleJob
import me.enivzoy.anilife.app.data.UpscaleProgress
import me.enivzoy.anilife.app.data.UpscaleStage
import me.enivzoy.anilife.app.data.UpscaleStatus
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.core.model.AnimeCard

@OptIn(ExperimentalComposeUiApi::class)
class UpscaleProgressLanguageTest {
	@Test
	fun statusAndStageKeysKeepEnglishAndStallWarning() {
		UpscaleStatus.entries.forEach { assertEquals(it.name, upscaleStatusKey(it).english) }
		UpscaleStage.entries.forEach { assertEquals(it.label, upscaleStageKey(it).english) }
		assertTrue(String.format(Locale.ROOT, UiText.UPSCALE_STALLED.chinese, 120).contains("120 秒"))
	}

	@Test
	fun progressCardsRecomposeAndCancelCorrectJob() {
		val entry = LocalEpisode(AnimeCard(1, "Example"), 1.0, "sub", Path.of("example.mp4"), 100)
		val job = UpscaleJob(id = "job-1", localEpisode = entry, title = entry.anime.title, episode = entry.episode,
			status = UpscaleStatus.Upscaling, progress = 0.4f,
			activity = UpscaleProgress(stage = UpscaleStage.Encoding, detail = "External 100%", completedFrames = 20, totalFrames = 50, secondsSinceOutput = 120))
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var cancelled: String? = null
		val scene = ImageComposeScene(800, 600, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					UpscaleProgressTab(listOf(job), onCancel = { cancelled = it }, onRetry = {}, onClearFinished = {})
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
			assertFalse(english.contentEquals(chinese))
			val cancel = Offset(85f, 195f)
			scene.sendPointerEvent(PointerEventType.Press, cancel)
			scene.sendPointerEvent(PointerEventType.Release, cancel)
			assertEquals("job-1", cancelled)
		} finally {
			scene.close()
		}
	}
}
