package me.enivzoy.anilife.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ServerPreference(val provider: String = "", val server: String = "") {
	fun matches(source: AnimeVideoSource): Boolean =
		provider.isNotBlank() && server.isNotBlank() &&
			provider.trim().equals(source.provider.trim(), ignoreCase = true) &&
			server.trim().equals(source.server.trim(), ignoreCase = true)
}

internal fun prioritizeServers(sources: List<AnimeVideoSource>, preferences: List<ServerPreference>): List<AnimeVideoSource> =
	sources.sortedBy { source -> preferences.indexOfFirst { it.matches(source) }.let { if (it < 0) preferences.size else it } }

object AvailableServers {
	private val mutable = MutableStateFlow<List<ServerPreference>>(emptyList())
	val servers = mutable.asStateFlow()

	@Synchronized
	fun record(sources: List<AnimeVideoSource>) {
		val known = mutable.value.toMutableList()
		sources.forEach { source ->
			val entry = ServerPreference(source.provider.trim(), source.server.trim())
			if (entry.provider.isNotBlank() && entry.server.isNotBlank() && known.none {
					it.provider.equals(entry.provider, true) && it.server.equals(entry.server, true)
				}) known.add(entry)
		}
		mutable.value = known.take(200)
	}
}
