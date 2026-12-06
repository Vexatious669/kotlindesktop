package me.enivzoy.anilife.app.data

enum class ServerPriorityMode { MANUAL, PREFER_SUB_DUB, PREFER_SUB }

data class ServerPreference(
	val provider: String = "",
	val server: String = "",
	val enabled: Boolean = true,
	val audioKinds: Set<String> = emptySet(),
	val languages: Set<String> = emptySet(),
	val pinnedPosition: Int? = null,
	val priorityMode: ServerPriorityMode = ServerPriorityMode.MANUAL,
) {
	fun matches(source: AnimeVideoSource): Boolean =
		provider.isNotBlank() && server.isNotBlank() &&
			provider.trim().equals(source.provider.trim(), ignoreCase = true) &&
			server.trim().equals(source.server.trim(), ignoreCase = true)
}

internal fun mergeDiscoveredServers(existing: List<ServerPreference>, sources: List<AnimeVideoSource>): List<ServerPreference> {
	val result = existing.filter { it.provider.isNotBlank() && it.server.isNotBlank() }.toMutableList()
	sources.forEach { source ->
		if (source.provider.isBlank() || source.server.isBlank()) return@forEach
		val index = result.indexOfFirst { it.matches(source) }
		val kinds = when {
			source.audioKind.equals("multi", true) -> setOf("sub", "dub")
			source.audioKind.equals("original", true) || source.audio.equals("Sub", true) -> setOf("sub")
			else -> setOf("dub")
		}
		val languages = source.audioLanguage.code?.let { setOf(source.resolvedLanguage) } ?: emptySet()
		if (index < 0) {
			result.add(ServerPreference(source.provider.trim(), source.server.trim(), audioKinds = kinds, languages = languages))
		} else {
			val current = result[index]
			val merged = current.copy(
				audioKinds = current.audioKinds + kinds,
				languages = current.languages + languages,
			)
			if (merged != current) result[index] = merged
		}
	}
	return result
}

internal fun parseServerPriorityMode(value: String?): ServerPriorityMode =
	ServerPriorityMode.entries.firstOrNull { it.name == value } ?: ServerPriorityMode.MANUAL

internal fun orderedServerPreferences(preferences: List<ServerPreference>, mode: ServerPriorityMode): List<ServerPreference> {
	if (preferences.isEmpty()) return emptyList()
	val slots = arrayOfNulls<ServerPreference>(preferences.size)
	val free = mutableListOf<ServerPreference>()
	preferences.forEach { item ->
		val position = item.pinnedPosition
		if (position != null && position in slots.indices && slots[position] == null) slots[position] = item
		else free.add(item)
	}
	val sorted = when (mode) {
		ServerPriorityMode.MANUAL -> free
		ServerPriorityMode.PREFER_SUB_DUB -> free.sortedBy { item ->
			when {
				"sub" in item.audioKinds && "dub" in item.audioKinds -> 0
				item.audioKinds.isNotEmpty() -> 1
				else -> 2
			}
		}
		ServerPriorityMode.PREFER_SUB -> free.sortedBy { item ->
			when {
				"sub" in item.audioKinds -> 0
				item.audioKinds.isNotEmpty() -> 1
				else -> 2
			}
		}
	}
	val iterator = sorted.iterator()
	return slots.map { it ?: iterator.next() }
}

internal fun prioritizeServers(sources: List<AnimeVideoSource>, preferences: List<ServerPreference>): List<AnimeVideoSource> {
	val ordered = orderedServerPreferences(preferences, preferences.firstOrNull()?.priorityMode ?: ServerPriorityMode.MANUAL)
	return sources.filter { source -> ordered.none { !it.enabled && it.matches(source) } }
		.sortedBy { source -> ordered.indexOfFirst { it.enabled && it.matches(source) }.let { if (it < 0) ordered.size else it } }
}
