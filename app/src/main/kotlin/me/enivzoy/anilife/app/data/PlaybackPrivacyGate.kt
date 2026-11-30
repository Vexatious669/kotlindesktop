package me.enivzoy.anilife.app.data

import java.util.concurrent.atomic.AtomicBoolean

internal class PlaybackPrivacyGate(privatePlayback: Boolean) {
	private val privateState = AtomicBoolean(privatePlayback)

	val isPrivate: Boolean get() = privateState.get()

	fun protect() {
		privateState.set(true)
	}

	fun whenAllowed(action: () -> Unit) {
		if (!isPrivate) action()
	}

	suspend fun whenAllowedSuspending(action: suspend () -> Unit) {
		if (!isPrivate) action()
	}
}
