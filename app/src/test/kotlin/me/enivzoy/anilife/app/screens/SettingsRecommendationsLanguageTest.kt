package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Column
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
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppearanceEffect
import me.enivzoy.anilife.app.data.DesktopNotificationResult
import me.enivzoy.anilife.app.data.RecommendedSetting
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.app.ui.effectText

@OptIn(ExperimentalComposeUiApi::class)
class SettingsRecommendationsLanguageTest {
	@Test
	fun recommendationKeysCoverAllSettingsAndPreserveWarningDetails() {
		assertEquals(RecommendedSetting.entries.toSet(), recommendations.map { it.setting }.toSet())
		recommendations.forEach { recommendation ->
			assertTrue(recommendation.title.chinese.isNotBlank())
			assertTrue(recommendation.description.chinese.isNotBlank())
			assertTrue(recommendation.location.chinese.isNotBlank())
		}
		val warning = UiText.RECOMMENDED_WARNING.chinese
		listOf("实验性", "带宽", "存储", "删除", "诊断日志", "私人信息", "洞穴").forEach { assertTrue(it in warning, it) }
		assertEquals("说明 建议：开启。应用 > 搜索。", String.format(Locale.ROOT, UiText.RECOMMENDED_ROW_HELP.chinese, "说明", "应用 > 搜索"))
		assertEquals("Last successful check: 100%; 3 new notice(s).", String.format(Locale.ROOT, UiText.NOTICE_SETTINGS_SUCCESS.english, "100%", 3))
		assertEquals("上次成功检查：100%；3 条新通知。", String.format(Locale.ROOT, UiText.NOTICE_SETTINGS_SUCCESS.chinese, "100%", 3))
	}

	@Test
	fun notificationResultsAndEffectsHaveStableEnglishAndChineseLabels() {
		assertEquals(UiText.NOTICE_SETTINGS_TEST_HELP, notificationTestStatusKey(null))
		DesktopNotificationResult.entries.forEach { result ->
			val key = notificationTestStatusKey(result)
			assertTrue(key.english.isNotBlank())
			assertTrue(key.chinese.isNotBlank())
			assertFalse(key.english == key.chinese)
		}
		AppearanceEffect.entries.forEach { effect ->
			val key = effectText(effect)
			assertEquals(effect.label, key.english)
			assertTrue(key.chinese.isNotBlank())
		}
	}

	@Test
	fun notificationSettingsRecomposeAndSwitchStillUpdatesSetting() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		val settings = mutableStateOf(AppSettings(episodeNotifications = false))
		var changes = 0
		val scene = ImageComposeScene(1000, 900, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(settings.value) {
					Column {
						NotificationSettings(settings.value, { change -> settings.value = change(settings.value); changes++ }, null, false)
					}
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
			assertEquals(0, changes)
			scene.sendPointerEvent(PointerEventType.Press, Offset(985f, 68f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(985f, 68f))
			assertTrue(settings.value.episodeNotifications)
			assertEquals(1, changes)
		} finally {
			scene.close()
		}
	}
}
