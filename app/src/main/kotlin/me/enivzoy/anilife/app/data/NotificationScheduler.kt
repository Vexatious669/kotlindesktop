package me.enivzoy.anilife.app.data

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val notificationLogger = KotlinLogging.logger("AniLife.notifications")

internal suspend fun runEpisodeNotificationChecks(
	intervalMinutes: Int,
	check: suspend () -> Unit,
	wait: suspend (Long) -> Unit = { delay(it) },
) {
	require(intervalMinutes in setOf(15, 30, 60))
	while (true) {
		wait(intervalMinutes * 60_000L)
		try {
			check()
		} catch (cancelled: CancellationException) {
			throw cancelled
		} catch (failure: Exception) {
			notificationLogger.warn { "Episode notification check failed: ${failure::class.simpleName}" }
		}
	}
}
