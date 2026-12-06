package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.data.ServerPreference
import me.enivzoy.anilife.app.data.ServerPriorityMode
import me.enivzoy.anilife.app.data.orderedServerPreferences

internal fun serverPageCount(count: Int, pageSize: Int): Int = maxOf(1, (count + pageSize - 1) / pageSize)
internal fun serverPageIndex(page: Int, count: Int, pageSize: Int): Int = page.coerceIn(0, serverPageCount(count, pageSize) - 1)

internal fun toggleServerPin(rows: List<ServerPreference>, mode: ServerPriorityMode, key: ServerKey): List<ServerPreference>? {
    val index = rows.indexOfFirst { it.provider == key.provider && it.server == key.server }
    if (index < 0) return null
    val item = rows[index]
    if (item.pinnedPosition != null) return rows.toMutableList().apply { set(index, item.copy(pinnedPosition = null)) }
    val ordered = orderedServerPreferences(rows, mode)
    val position = ordered.indexOfFirst { it.provider == key.provider && it.server == key.server }
    if (position < 0 || rows.any { it.pinnedPosition == position }) return null
    val updated = rows.toMutableList().apply { set(index, item.copy(pinnedPosition = position)) }
    val updatedOrder = orderedServerPreferences(updated, mode)
    if (ordered.indices.any { i -> ordered[i].provider != updatedOrder[i].provider || ordered[i].server != updatedOrder[i].server }) return null
    return updated
}

internal fun moveUnpinnedServer(rows: List<ServerPreference>, key: ServerKey, direction: Int): List<ServerPreference> {
	val ordered = orderedServerPreferences(rows, ServerPriorityMode.MANUAL)
	val freePositions = ordered.indices.filter { ordered[it].pinnedPosition == null }
	val from = freePositions.indexOfFirst { ordered[it].provider == key.provider && ordered[it].server == key.server }
	val to = from + direction
	if (from < 0 || to !in freePositions.indices) return rows
	val free = freePositions.map { ordered[it] }.toMutableList()
	free.add(to, free.removeAt(from))
	val result = ordered.toMutableList()
	freePositions.forEachIndexed { index, position -> result[position] = free[index] }
	return result
}

internal fun setServerRank(rows: List<ServerPreference>, key: ServerKey, rank: Int): List<ServerPreference>? {
	val enabled = rows.map { if (it.provider == key.provider && it.server == key.server) it.copy(enabled = true) else it }
	val ordered = orderedServerPreferences(enabled, ServerPriorityMode.MANUAL)
	val item = ordered.firstOrNull { it.provider == key.provider && it.server == key.server } ?: return null
	if (ordered.filter { it.enabled }.indexOf(item) == rank) return enabled
	if (item.pinnedPosition != null) return null
	val positions = ordered.indices.filter { ordered[it].pinnedPosition == null }
	val from = positions.indexOf(ordered.indexOf(item))
	val original = positions.map { ordered[it] }
	for (to in positions.indices) {
		val free = original.toMutableList()
		free.add(to, free.removeAt(from))
		val candidate = ordered.toMutableList()
		positions.forEachIndexed { index, position -> candidate[position] = free[index] }
		if (orderedServerPreferences(candidate, ServerPriorityMode.MANUAL).filter { it.enabled }.indexOf(item) == rank) return candidate
	}
	return null
}
