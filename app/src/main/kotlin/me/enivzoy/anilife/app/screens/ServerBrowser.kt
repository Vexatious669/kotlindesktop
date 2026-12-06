package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.ServerPreference
import me.enivzoy.anilife.app.data.ServerPriorityMode
import me.enivzoy.anilife.app.data.orderedServerPreferences
import me.enivzoy.anilife.app.ui.AniLifeColors

@Composable
internal fun ServerBrowser(settings: AppSettings, onSettingsChange: ((AppSettings) -> AppSettings) -> Unit) {
	var query by remember { mutableStateOf("") }
	var filter by remember { mutableStateOf("all") }
	var audioFilter by remember { mutableStateOf("all") }
	var page by remember { mutableIntStateOf(0) }
	var selected by remember { mutableStateOf<ServerKey?>(null) }
	var inspectorOpen by remember { mutableStateOf(false) }
	var message by remember { mutableStateOf<String?>(null) }
	LaunchedEffect(settings.serverPriorityMode) { page = 0 }
	val ordered = remember(settings.serverPriority, settings.serverPriorityMode) {
		orderedServerPreferences(settings.serverPriority, settings.serverPriorityMode)
	}
	val active = remember(ordered) { ordered.filter { it.enabled } }
	val filtered = remember(ordered, query, filter, audioFilter) {
		ordered.filter { item ->
			val matchesAudio = when (audioFilter) {
				"sub" -> "sub" in item.audioKinds
				"dub" -> "dub" in item.audioKinds
				"both" -> "sub" in item.audioKinds && "dub" in item.audioKinds
				"unknown" -> item.audioKinds.isEmpty()
				else -> true
			}
			(filter == "all" || (filter == "enabled") == item.enabled) && matchesAudio &&
				(item.provider.contains(query.trim(), true) || item.server.contains(query.trim(), true))
		}
	}
	val density = settings.serverGridDensity.takeIf { it in setOf("3x6", "4x5", "5x4") } ?: "3x6"
	val requestedColumns = density.substringBefore('x').toInt()
	val pageSize = requestedColumns * density.substringAfter('x').toInt()
	val currentPage = serverPageIndex(page, filtered.size, pageSize)
	LaunchedEffect(currentPage) { page = currentPage }
	val pageItems = filtered.drop(currentPage * pageSize).take(pageSize)
	val selectedItem = ordered.firstOrNull { it.provider == selected?.provider && it.server == selected?.server }

	Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
		Text("Priority podium", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
		SettingsButton(if (inspectorOpen) "Hide inspector" else "Inspector") { inspectorOpen = !inspectorOpen; message = null }
	}
	BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
		if (maxWidth < 480.dp) {
			Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
				repeat(3) { index -> PodiumSlot(index, active.getOrNull(index)) { selected = it; inspectorOpen = true; message = null } }
			}
		} else {
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				repeat(3) { index ->
					Column(Modifier.weight(1f)) { PodiumSlot(index, active.getOrNull(index)) { selected = it; inspectorOpen = true; message = null } }
				}
			}
		}
	}
	OutlinedTextField(
		value = query,
		onValueChange = { query = it; page = 0 },
		label = { Text("Search servers or providers") },
		singleLine = true,
		modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
	)
	Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("Filter", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		SettingsDropdown(listOf("all" to "All servers", "enabled" to "Enabled", "disabled" to "Disabled"), filter) { filter = it; page = 0 }
		Text("Previously observed audio", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		SettingsDropdown(listOf("all" to "All audio", "sub" to "Sub (includes Sub + Dub)", "dub" to "Dub (includes Sub + Dub)", "both" to "Sub + Dub", "unknown" to "Unknown audio"), audioFilter) { audioFilter = it; page = 0 }
		Text("Priority order", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		SettingsDropdown(listOf("MANUAL" to "Manual", "PREFER_SUB_DUB" to "Auto: Prefer Sub + Dub", "PREFER_SUB" to "Auto: Prefer Sub"), settings.serverPriorityMode.name) { value ->
			if (value != settings.serverPriorityMode.name) page = 0
			onSettingsChange { it.copy(serverPriorityMode = ServerPriorityMode.valueOf(value)) }
		}
		Text("Grid density (columns × rows)", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		SettingsDropdown(listOf("3x6" to "3 × 6", "4x5" to "4 × 5", "5x4" to "5 × 4"), density) { value ->
			page = 0
			onSettingsChange { it.copy(serverGridDensity = value) }
		}
	}
	SettingsNote("Automatic modes use previously observed audio: Sub + Dub first prefers both, while Sub first treats sub-only and both equally. Unknown audio follows known audio. Manual order breaks ties and is preserved. Pins hold an absolute position, including disabled servers; manual moves skip pins.")
	BoxWithConstraints(Modifier.fillMaxWidth()) {
		val sideInspector = inspectorOpen && maxWidth >= 900.dp
		val gridWidth = if (sideInspector) maxWidth - 300.dp else maxWidth
		val columns = minOf(requestedColumns, (gridWidth.value / 150f).toInt().coerceAtLeast(1))
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Column(Modifier.weight(1f)) {
				if (ordered.isEmpty()) SettingsNote("No servers discovered yet. Open an episode or use Discover servers.")
				else if (filtered.isEmpty()) SettingsNote("No servers match this search and filter.")
				pageItems.chunked(columns).forEach { row ->
					Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						row.forEach { item ->
							Column(Modifier.weight(1f)) {
								ServerCard(item, active.indexOf(item)) { selected = ServerKey(item.provider, item.server); inspectorOpen = true; message = null }
							}
						}
						repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
					}
				}
				Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					SettingsButton("Previous page", enabled = currentPage > 0) { page = currentPage - 1 }
					Text("${currentPage + 1} / ${serverPageCount(filtered.size, pageSize)}", color = AniLifeColors.Foreground, modifier = Modifier.padding(top = 8.dp))
					SettingsButton("Next page", enabled = currentPage + 1 < serverPageCount(filtered.size, pageSize)) { page = currentPage + 1 }
				}
			}
			if (sideInspector) {
				Column(Modifier.width(288.dp)) {
					InspectorContent(selectedItem, ordered, settings, message, { inspectorOpen = false; message = null }, { message = it }, onSettingsChange)
				}
			}
		}
	}
	BoxWithConstraints(Modifier.fillMaxWidth()) {
		if (inspectorOpen && maxWidth < 900.dp) {
			Dialog(onDismissRequest = { inspectorOpen = false; message = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
				Column(Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 600.dp)
					.clip(RoundedCornerShape(12.dp)).background(AniLifeColors.Card)
					.verticalScroll(rememberScrollState()).padding(12.dp)) {
					InspectorContent(selectedItem, ordered, settings, message, { inspectorOpen = false; message = null }, { message = it }, onSettingsChange)
				}
			}
		}
	}
}

@Composable
private fun PodiumSlot(index: Int, item: ServerPreference?, select: (ServerKey) -> Unit) {
	val title = listOf("Primary", "Secondary", "Tertiary")[index]
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AniLifeColors.SettingsControl)
		.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(10.dp))
		.then(if (item != null) Modifier.clickable(role = Role.Button) { select(ServerKey(item.provider, item.server)) } else Modifier)
		.padding(10.dp)) {
		Text(title, color = AniLifeColors.Primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
		Text(item?.let { "${it.provider} / ${it.server}" } ?: "Not assigned", color = AniLifeColors.Foreground, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
	}
}

@Composable
private fun ServerCard(item: ServerPreference, rank: Int, select: () -> Unit) {
	val status = if (!item.enabled) "Disabled" else listOf("Primary", "Secondary", "Tertiary").getOrNull(rank) ?: "Enabled"
	Column(Modifier.fillMaxWidth().heightIn(min = 88.dp).clip(RoundedCornerShape(10.dp))
		.background(if (item.enabled) AniLifeColors.SettingsControl else AniLifeColors.Card)
		.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(10.dp))
		.clickable(role = Role.Button, onClickLabel = "Inspect ${item.provider} ${item.server}", onClick = select).padding(10.dp)) {
		Text(item.server, color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
		Text(item.provider, color = AniLifeColors.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
		Text(status + if (item.pinnedPosition != null) " · Pinned" else "", color = AniLifeColors.Primary, fontSize = 11.sp)
	}
}

@Composable
private fun InspectorContent(
	item: ServerPreference?,
	ordered: List<ServerPreference>,
	settings: AppSettings,
	message: String?,
	close: () -> Unit,
	setMessage: (String?) -> Unit,
	onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
) {
	if (item == null) {
		Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text("Server inspector", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold)
			Text("Close this panel and select a server from the podium or grid to inspect it.", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
			SettingsButton("Close inspector", onClick = close)
		}
	} else {
		ServerInspector(item, ordered, settings, message, close, setMessage, onSettingsChange)
	}
}

@Composable
private fun ServerInspector(
	item: ServerPreference,
	ordered: List<ServerPreference>,
	settings: AppSettings,
	message: String?,
	close: () -> Unit,
	setMessage: (String?) -> Unit,
	onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
) {
	val key = ServerKey(item.provider, item.server)
	Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp))
		.background(AniLifeColors.Card).border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(12.dp)).padding(12.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("Server inspector", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold)
		Text("${item.provider} / ${item.server}", color = AniLifeColors.Foreground)
		Text("Previously observed: ${serverAudioSummary(item)}", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		Text(if (item.enabled) "Enabled for playback and downloads" else "Disabled for playback and downloads", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		SettingsButton(if (item.enabled) "Disable server" else "Enable server") {
			onSettingsChange { current -> current.copy(serverPriority = current.serverPriority.map { if (it.provider == key.provider && it.server == key.server) it.copy(enabled = !it.enabled) else it }) }
		}
		SettingsButton(if (item.pinnedPosition == null) "Pin this position" else "Unpin position") {
			val result = toggleServerPin(settings.serverPriority, settings.serverPriorityMode, key)
			if (result == null) {
				setMessage("Cannot pin this position without disturbing an existing pin. Unpin conflicting servers first.")
			} else {
				onSettingsChange { current ->
					val updated = toggleServerPin(current.serverPriority, current.serverPriorityMode, key)
					if (updated == null) current else current.copy(serverPriority = updated)
				}
				setMessage(null)
			}
		}
		Text("Assign priority (switches to manual order)", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
		listOf("Set primary", "Set secondary", "Set tertiary").forEachIndexed { index, label ->
			SettingsButton(label) {
				val result = setServerRank(settings.serverPriority, key, index)
				if (result == null) setMessage("Cannot assign this rank with the current pins or enabled servers. Unpin a conflicting server or enable more servers.")
				else {
					onSettingsChange { current ->
						val updated = setServerRank(current.serverPriority, key, index)
						if (updated == null) current else current.copy(serverPriority = updated, serverPriorityMode = ServerPriorityMode.MANUAL)
					}
					setMessage(null)
				}
			}
		}
		SettingsButton("Move earlier", enabled = settings.serverPriorityMode == ServerPriorityMode.MANUAL && item.pinnedPosition == null) {
			onSettingsChange { current -> current.copy(serverPriority = moveUnpinnedServer(current.serverPriority, key, -1)) }
		}
		SettingsButton("Move later", enabled = settings.serverPriorityMode == ServerPriorityMode.MANUAL && item.pinnedPosition == null) {
			onSettingsChange { current -> current.copy(serverPriority = moveUnpinnedServer(current.serverPriority, key, 1)) }
		}
		message?.let { Text(it, color = AniLifeColors.MutedForeground, fontSize = 12.sp) }
		SettingsButton("Close inspector", onClick = close)
	}
}
