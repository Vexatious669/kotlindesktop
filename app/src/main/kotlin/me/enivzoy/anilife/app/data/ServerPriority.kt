package me.enivzoy.anilife.app.data

data class ServerPreference(val provider: String = "", val server: String = "", val enabled: Boolean = true) {
	fun matches(source: AnimeVideoSource): Boolean =
		provider.isNotBlank() && server.isNotBlank() &&
			provider.trim().equals(source.provider.trim(), ignoreCase = true) &&
			server.trim().equals(source.server.trim(), ignoreCase = true)
}

internal fun mergeDiscoveredServers(existing: List<ServerPreference>, sources: List<AnimeVideoSource>): List<ServerPreference> {
	val result = existing.filter { it.provider.isNotBlank() && it.server.isNotBlank() }.toMutableList()
	sources.forEach { source ->
		if (source.provider.isNotBlank() && source.server.isNotBlank() && result.none { it.matches(source) }) {
			result.add(ServerPreference(source.provider.trim(), source.server.trim()))
		}
	}
	return result
}

internal fun prioritizeServers(sources: List<AnimeVideoSource>, preferences: List<ServerPreference>): List<AnimeVideoSource> =
	sources.filter { source -> preferences.none { !it.enabled && it.matches(source) } }
		.sortedBy { source -> preferences.indexOfFirst { it.enabled && it.matches(source) }.let { if (it < 0) preferences.size else it } }
