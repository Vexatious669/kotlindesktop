package me.enivzoy.anilife.app.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackPositionSamplerTest {
	@Test
	fun samplesOncePerSecondAndImmediatelyReportsDiscontinuities() {
		var time = 0L
		val sampler = PlaybackPositionSampler { time }
		assertFalse(sampler.offer(0.0, 1.0)!!.jump)
		time += 200_000_000L
		assertNull(sampler.offer(0.2, 1.0))
		time += 800_000_000L
		assertFalse(sampler.offer(1.0, 1.0)!!.jump)
		time += 100_000_000L
		val jump = sampler.offer(41.0, 1.0)!!
		assertTrue(jump.jump)
		assertEquals(40.0, jump.delta)
		time += 100_000_000L
		assertTrue(sampler.offer(10.0, 1.0)!!.jump)
	}

	@Test
	fun accommodatesElapsedTimeAndPlaybackSpeedAndResetsBetweenFiles() {
		var time = 0L
		val sampler = PlaybackPositionSampler { time }
		sampler.offer(10.0, 2.0)
		time += 5_000_000_000L
		assertFalse(sampler.offer(20.0, 2.0)!!.jump)
		assertNull(sampler.offer(Double.NaN, 1.0))
		sampler.reset()
		assertFalse(sampler.offer(100.0, 1.0)!!.jump)
	}
}
