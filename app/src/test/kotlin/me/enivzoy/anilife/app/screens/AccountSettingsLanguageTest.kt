package me.enivzoy.anilife.app.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.DiscordPresenceState
import me.enivzoy.anilife.app.data.DiscordPresenceStatus
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.app.ui.LocalUiLanguage
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.app.ui.UiText
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalComposeUiApi::class)
class AccountSettingsLanguageTest {
	@Test
	fun discordStateLabelsPreserveNamesAndStatePrecedence() {
		val connected = DiscordPresenceState(DiscordPresenceStatus.Connected, accountName = "User %s")
		assertEquals("Presence is off", discordConnectionLabel(connected, false, UiLanguage.ENGLISH))
		assertEquals("状态显示已关闭", discordConnectionLabel(connected, false, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("Connected as User %s", discordConnectionLabel(connected, true, UiLanguage.ENGLISH))
		assertEquals("已连接：User %s", discordConnectionLabel(connected, true, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("已连接到 Discord", discordConnectionLabel(connected.copy(accountName = null), true, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("正在连接 Discord…", discordConnectionLabel(DiscordPresenceState(DiscordPresenceStatus.Connecting), true, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("Discord 未运行", discordConnectionLabel(DiscordPresenceState(DiscordPresenceStatus.Unavailable), true, UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("Discord isn't running", discordConnectionLabel(DiscordPresenceState(), true, UiLanguage.ENGLISH))
		assertEquals("User %s 的头像", String.format(Locale.ROOT, UiText.ACCOUNT_PREVIEW_AVATAR.chinese, "User %s"))
	}

	@Test
	fun providerSelectionRemainsStableWhileLanguageChanges() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		val selected = mutableStateOf("ANI_LIST")
		var calls = 0
		val scene = ImageComposeScene(1000, 100, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					TrackingProviderSetting(selected.value) { selected.value = it; calls++ }
				}
			}
		}
		try {
			for (frame in 0..5) scene.render(frame * 50_000_000L)
			language.value = UiLanguage.SIMPLIFIED_CHINESE
			Snapshot.sendApplyNotifications()
			for (frame in 7..12) scene.render(frame * 50_000_000L)
			assertEquals("ANI_LIST", selected.value)
			assertEquals(0, calls)
			scene.sendPointerEvent(PointerEventType.Press, Offset(950f, 35f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(950f, 35f))
			assertEquals("MY_ANIME_LIST", selected.value)
			assertEquals(1, calls)
		} finally {
			scene.close()
		}
	}

	@Test
	fun connectionRowSwitchesLanguageAndReconnectStillCallsBack() {
		val language = mutableStateOf(UiLanguage.ENGLISH)
		var calls = 0
		val scene = ImageComposeScene(600, 60, Density(1f)) {
			CompositionLocalProvider(LocalUiLanguage provides language.value) {
				AniLifeTheme(AppSettings()) {
					DiscordConnectionRow(DiscordPresenceState(DiscordPresenceStatus.Connected, accountName = "User"), true) { calls++ }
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
			assertEquals(0, calls)
			scene.sendPointerEvent(PointerEventType.Press, Offset(560f, 20f))
			scene.sendPointerEvent(PointerEventType.Release, Offset(560f, 20f))
			assertEquals(1, calls)
		} finally {
			scene.close()
		}
	}
}
