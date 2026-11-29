package me.enivzoy.anilife.app.player

import me.enivzoy.anilife.app.data.AnimeVideoSource

data class PlaybackContext(
	val animeTitle: String? = null,
	val episode: Double? = null,
	val provider: String? = null,
	val server: String? = null,
) {
	internal fun diagnosticFields(): String =
		"anime=${logValue(animeTitle)} episode=${episode?.takeIf { it.isFinite() } ?: "unknown"} " +
			"provider=${logValue(provider)} server=${logValue(server)}"
}

internal fun playbackContext(
	animeTitle: String?,
	episode: Double?,
	url: String?,
	alternatives: List<AnimeVideoSource>,
): PlaybackContext {
	val source = alternatives.firstOrNull { url != null && it.url == url }
	return PlaybackContext(animeTitle, episode, source?.provider, source?.server)
}

private fun logValue(value: String?): String {
	val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return "unknown"
	if (text.contains("://") || text.contains("www.", ignoreCase = true)) return "unknown"
	val safe = text.take(160).map { if (it.isISOControl()) ' ' else it }.joinToString("")
		.replace("\\", "\\\\").replace("\"", "\\\"")
	return "\"$safe\""
}
