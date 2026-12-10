package me.enivzoy.anilife.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NotificationSchedulerTest {
	@Test
	fun waitsBetweenChecksAndContinuesAfterFailure() = runBlocking {
		val waits = mutableListOf<Long>()
		var attempts = 0
		assertFailsWith<CancellationException> {
			runEpisodeNotificationChecks(30, check = {
				attempts++
				if (attempts == 1) error("network")
				throw CancellationException("stop")
			}, wait = { waits.add(it) })
		}
		assertEquals(2, attempts)
		assertEquals(listOf(1_800_000L, 1_800_000L), waits)
	}

	@Test
	fun rejectsUnboundedIntervals() = runBlocking {
		assertFailsWith<IllegalArgumentException> { runEpisodeNotificationChecks(1, check = {}) }
		Unit
	}
}
