package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText

@OptIn(ExperimentalComposeUiApi::class)
class EntryEditorLanguageTest {
	@Test
	fun removalWarningPreservesProviderAndTitle() {
		val args = arrayOf("100% Title", "MyAnimeList")
		assertEquals("This removes 100% Title from your MyAnimeList account list.", String.format(Locale.ROOT, UiText.EDITOR_REMOVE_MESSAGE.english, *args))
		assertEquals("这将从你的 MyAnimeList 账户列表中移除 100% Title。", String.format(Locale.ROOT, UiText.EDITOR_REMOVE_MESSAGE.chinese, *args))
		assertEquals("请输入 0 到 12 之间的数字。", String.format(Locale.ROOT, UiText.EDITOR_PROGRESS_LIMIT.chinese, 12))
		assertEquals("Enter a number between 0 and the episode count.", UiText.EDITOR_PROGRESS_UNKNOWN.english)
	}

	@Test
	fun statusSelectionAndCloseSurviveLanguageChange() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		val status = mutableStateOf(AniListListStatus.CURRENT)
		val entry = EditorEntry("100% Title", 12, AniListListStatus.CURRENT, 3, 5.0)
		var closed = 0
		val scene = ImageComposeScene(560, 700, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					EntryEditorSurface(entry, EditorScoreScale(10.0, 0.1), "MyAnimeList", false,
						status.value, { status.value = it }, "3", {}, true, 12, 5.0, {}, false,
						{ closed++ }, {}, {})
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
			scene.sendPointerEvent(PointerEventType.Press, Offset(150f, 145f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(150f, 145f))
			assertEquals(AniListListStatus.PLANNING, status.value)
			scene.sendPointerEvent(PointerEventType.Press, Offset(523f, 42f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(523f, 42f))
			assertEquals(1, closed)
		} finally { scene.close() }
	}
}
