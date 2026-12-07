package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServerBrowser(
	settings: AppSettings,
	onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
	discoveryAction: @Composable () -> Unit,
) {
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
	val items = remember(ordered, query, filter, audioFilter) { splitServerBrowserItems(ordered, query, filter, audioFilter) }
	val filtering = query.isNotBlank() || filter != "all" || audioFilter != "all"
	val matchingPodium = items.podium.count { serverMatches(it, query, filter, audioFilter) }
	val density = settings.serverGridDensity.takeIf { it in setOf("3x6", "4x5", "5x4") } ?: "3x6"
	val requestedColumns = density.substringBefore('x').toInt()
	val pageSize = requestedColumns * density.substringAfter('x').toInt()
	val currentPage = serverPageIndex(page, items.fallback.size, pageSize)
	LaunchedEffect(currentPage) { page = currentPage }
	val pageItems = items.fallback.drop(currentPage * pageSize).take(pageSize)
	val selectedItem = ordered.firstOrNull { it.provider == selected?.provider && it.server == selected?.server }
	fun inspect(key: ServerKey) { selected = key; inspectorOpen = true; message = null }
	fun close() { inspectorOpen = false; message = null }

	FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Text("Server priority", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
		SettingsDropdown(listOf("MANUAL" to "Manual", "PREFER_SUB_DUB" to "Auto: Sub + Dub", "PREFER_SUB" to "Auto: Sub"), settings.serverPriorityMode.name) { value ->
			page = 0
			onSettingsChange { it.copy(serverPriorityMode = ServerPriorityMode.valueOf(value)) }
		}
		discoveryAction()
		SettingsButton("Inspector") { inspectorOpen = true; message = null }
	}
	Text("Automatic order uses observed audio; manual order breaks ties. Pins keep their positions.", color = AniLifeColors.MutedForeground, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(10.dp)).padding(8.dp)) {
		Text("PRIORITY PODIUM", color = AniLifeColors.MutedForeground, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
		BoxWithConstraints(Modifier.fillMaxWidth()) {
			if (maxWidth < 400.dp) {
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					repeat(3) { index ->
						val item = items.podium.getOrNull(index)
						PodiumSlot(index, item, filtering && item != null && serverMatches(item, query, filter, audioFilter), ::inspect)
					}
				}
			} else {
				Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					repeat(3) { index ->
						val item = items.podium.getOrNull(index)
						Box(Modifier.weight(1f)) { PodiumSlot(index, item, filtering && item != null && serverMatches(item, query, filter, audioFilter), ::inspect) }
					}
				}
			}
		}
	}
	FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
		BasicTextField(
			value = query, onValueChange = { query = it; page = 0 }, singleLine = true,
			textStyle = TextStyle(color = AniLifeColors.Foreground, fontSize = 12.sp), cursorBrush = SolidColor(AniLifeColors.Primary),
			modifier = Modifier.widthIn(min = 160.dp, max = 210.dp).clip(RoundedCornerShape(8.dp)).background(AniLifeColors.SettingsControl)
				.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(8.dp)).semantics { contentDescription = "Search servers or providers" }.padding(horizontal = 10.dp, vertical = 9.dp),
			decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search servers...", color = AniLifeColors.MutedForeground, fontSize = 12.sp); inner() } },
		)
		SettingsDropdown(listOf("all" to "All servers", "enabled" to "Enabled", "disabled" to "Disabled"), filter) { filter = it; page = 0 }
		SettingsDropdown(listOf("all" to "All audio", "sub" to "Sub", "dub" to "Dub", "both" to "Sub + Dub", "unknown" to "Unknown audio"), audioFilter) { audioFilter = it; page = 0 }
		SettingsDropdown(listOf("3x6" to "3 × 6", "4x5" to "4 × 5", "5x4" to "5 × 4"), density) { value -> page = 0; onSettingsChange { it.copy(serverGridDensity = value) } }
	}
	Text("Fallback servers · ${items.fallback.size}" + if (filtering && matchingPodium > 0) " · $matchingPodium matching on podium" else "", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
	BoxWithConstraints(Modifier.fillMaxWidth()) {
		val columns = minOf(requestedColumns, (maxWidth.value / 145f).toInt().coerceAtLeast(1))
		Column {
			if (ordered.isEmpty()) SettingsNote("No servers discovered yet. Open an episode or use Discover servers.")
			else if (items.fallback.isEmpty()) SettingsNote(if (filtering && matchingPodium > 0) "Matching priority servers are highlighted on the podium." else if (filtering) "No servers match this search and filter." else "No fallback servers yet.")
			pageItems.chunked(columns).forEach { row ->
				Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					row.forEach { item ->
						Box(Modifier.weight(1f)) { ServerCard(item, ordered.indexOf(item) + 1) { inspect(ServerKey(item.provider, item.server)) } }
					}
					repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
				}
			}
			Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
				SettingsButton("Previous", enabled = currentPage > 0) { page = currentPage - 1 }
				Text("${currentPage + 1} / ${serverPageCount(items.fallback.size, pageSize)}", color = AniLifeColors.MutedForeground, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp))
				SettingsButton("Next", enabled = currentPage + 1 < serverPageCount(items.fallback.size, pageSize)) { page = currentPage + 1 }
			}
		}
	}
	if (inspectorOpen) {
		Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
			Box(Modifier.fillMaxSize()) {
				Box(Modifier.fillMaxSize().background(AniLifeColors.Scrim).clickable(onClickLabel = "Close inspector", onClick = ::close))
				Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 400.dp).fillMaxWidth(0.9f)
					.background(AniLifeColors.Card).verticalScroll(rememberScrollState()).padding(12.dp)) {
					InspectorContent(selectedItem, ordered, settings, message, ::close, { message = it }, onSettingsChange)
				}
			}
		}
	}
}

@Composable
private fun PodiumSlot(index: Int, item: ServerPreference?, matches: Boolean, select: (ServerKey) -> Unit) {
	val title = listOf("Primary", "Secondary", "Tertiary")[index]
	val accent = listOf(AniLifeColors.Primary, AniLifeColors.Success, AniLifeColors.Warning)[index]
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AniLifeColors.SettingsControl)
		.border(1.dp, if (matches) AniLifeColors.Primary else AniLifeColors.SettingsControlBorder, RoundedCornerShape(8.dp))
		.then(if (item != null) Modifier.clickable(role = Role.Button, onClickLabel = "Inspect $title server ${item.server}") { select(ServerKey(item.provider, item.server)) } else Modifier)
		.padding(8.dp)) {
		Text("${listOf("P", "S", "T")[index]}  $title" + if (matches) " · Match" else "", color = accent, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
		Text(item?.server ?: "Not assigned", color = AniLifeColors.Foreground, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
		Text(item?.let { "${it.provider} · Inspect" } ?: "No enabled server", color = AniLifeColors.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
	}
}

@Composable
private fun ServerCard(item: ServerPreference, ordinal: Int, select: () -> Unit) {
	val audio = when {
		"sub" in item.audioKinds && "dub" in item.audioKinds -> "Sub + Dub"
		"sub" in item.audioKinds -> "Sub"
		"dub" in item.audioKinds -> "Dub"
		else -> "Unknown"
	}
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
		.background(if (item.enabled) AniLifeColors.SettingsControl else AniLifeColors.Card)
		.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(8.dp))
		.clickable(role = Role.Button, onClickLabel = "Inspect ${item.provider} ${item.server}", onClick = select).padding(7.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
			ServerBadge("#$ordinal")
			Text(item.server, color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
		}
		Text(item.provider, color = AniLifeColors.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
			ServerBadge(audio)
			Text((if (!item.enabled) "Disabled" else "") + (if (item.pinnedPosition != null) " Pinned" else ""), color = AniLifeColors.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
		}
	}
}

@Composable
private fun ServerBadge(label: String) {
	Text(label, color = AniLifeColors.Primary, fontSize = 10.sp, maxLines = 1,
		modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(AniLifeColors.Muted).padding(horizontal = 4.dp, vertical = 1.dp))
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
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
			Text("Server inspector", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold)
			SettingsButton("Close", onClick = close)
		}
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
