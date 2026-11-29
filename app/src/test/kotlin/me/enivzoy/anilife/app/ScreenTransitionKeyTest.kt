package me.enivzoy.anilife.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ScreenTransitionKeyTest {
	@Test
	fun playerUpdatesReuseThePlayerTransitionIdentity() {
		val player = Screen.Player(title = "Episode", url = "https://example.invalid/stream", episode = 1.0)
		assertEquals(screenTransitionKey(player), screenTransitionKey(player.copy(audioResolving = true)))
		assertEquals(screenTransitionKey(player), screenTransitionKey(player.copy(url = "https://example.invalid/other", episode = 2.0)))
		assertNotEquals(screenTransitionKey(player), screenTransitionKey(Screen.Home))
	}

	@Test
	fun nonPlayerScreensRetainTheirOwnTransitionIdentities() {
		assertEquals(Screen.Detail(1), screenTransitionKey(Screen.Detail(1)))
		assertNotEquals(screenTransitionKey(Screen.Detail(1)), screenTransitionKey(Screen.Detail(2)))
		assertNotEquals(screenTransitionKey(Screen.Home), screenTransitionKey(Screen.Browse))
	}
}
