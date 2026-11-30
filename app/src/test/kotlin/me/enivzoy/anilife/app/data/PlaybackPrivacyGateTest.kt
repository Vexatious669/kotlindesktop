package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import me.enivzoy.anilife.core.model.AnimeCard
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackPrivacyGateTest {
	@Test
	fun privatePlaybackBlocksHistoryAccountAndPresenceActions() = runBlocking {
		val root = Files.createTempDirectory("cave-private-playback")
		try {
			val store = ContinueStore(root.resolve("continue.properties").toFile())
			val gate = PlaybackPrivacyGate(true)
			var accountWrites = 0
			var presenceReports = 0
			gate.whenAllowed { store.upsert(AnimeCard(id = 7, title = "test", isAdult = true), 1.0, 40.0, 100.0) }
			gate.whenAllowedSuspending { accountWrites++ }
			gate.whenAllowedSuspending { accountWrites++ }
			gate.whenAllowed { presenceReports++ }
			assertNull(store.positionFor(7, 1.0))
			assertFalse(Files.exists(root.resolve("continue.properties")))
			assertEquals(0, accountWrites)
			assertEquals(0, presenceReports)
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun normalPlaybackAllowsActionsAndProtectionStaysLatched() = runBlocking {
		val gate = PlaybackPrivacyGate(false)
		var calls = 0
		gate.whenAllowed { calls++ }
		gate.whenAllowedSuspending { calls++ }
		assertEquals(2, calls)
		gate.protect()
		gate.whenAllowed { calls++ }
		gate.whenAllowedSuspending { calls++ }
		assertEquals(2, calls)
		assertTrue(gate.isPrivate)
	}
}
