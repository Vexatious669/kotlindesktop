package me.enivzoy.anilife.app.player

import kotlin.math.abs

internal class PlaybackPositionSampler(
	private val nowNanos: () -> Long = System::nanoTime,
) {
	private var lastPosition: Double? = null
	private var lastObservedAt = 0L
	private var lastLoggedAt: Long? = null

	fun offer(position: Double, speed: Double): PositionSample? {
		if (!position.isFinite()) return null
		val now = nowNanos()
		val previous = lastPosition
		val elapsed = if (previous == null) 0.0 else (now - lastObservedAt).coerceAtLeast(0L) / 1_000_000_000.0
		val delta = previous?.let { position - it }
		val jump = delta != null && abs(delta) > elapsed * speed.coerceAtLeast(0.0) + 2.5
		lastPosition = position
		lastObservedAt = now
		if (!jump && lastLoggedAt != null && now - lastLoggedAt!! < 1_000_000_000L) return null
		lastLoggedAt = now
		return PositionSample(position, delta, elapsed, jump)
	}

	fun reset() {
		lastPosition = null
		lastLoggedAt = null
		lastObservedAt = 0L
	}
}

internal data class PositionSample(
	val position: Double,
	val delta: Double?,
	val elapsedSeconds: Double,
	val jump: Boolean,
)
