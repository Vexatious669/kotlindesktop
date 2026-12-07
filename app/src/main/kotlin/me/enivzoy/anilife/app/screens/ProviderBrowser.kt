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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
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
import me.enivzoy.anilife.app.data.BrowserGrid
import me.enivzoy.anilife.app.data.ImportedProviderState
import me.enivzoy.anilife.app.data.ImportedProviderStatus
import me.enivzoy.anilife.app.ui.AniLifeColors
import java.nio.file.Path

internal fun filterProviders(providers: List<ImportedProviderStatus>, query: String, state: ImportedProviderState?): List<ImportedProviderStatus> =
	providers.filter { it.module.name.contains(query.trim(), ignoreCase = true) && (state == null || it.state == state) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProviderBrowser(providers: List<ImportedProviderStatus>, gridDensity: String, onGridChange: (String) -> Unit, onRemove: (ImportedProviderStatus) -> Unit) {
	var query by remember { mutableStateOf("") }
	var filter by remember { mutableStateOf("all") }
	var page by remember { mutableIntStateOf(0) }
	var selected by remember { mutableStateOf<Path?>(null) }
	var confirming by remember { mutableStateOf(false) }
	val state = ImportedProviderState.entries.firstOrNull { it.name == filter }
	val filtered = remember(providers, query, state) { filterProviders(providers, query, state) }
	val density = BrowserGrid.parse(gridDensity)
	val selectedItem = providers.firstOrNull { it.module.path == selected }

	Text("Installed providers · ${providers.size}", color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
	Text("Modules are checked before running. Ready means the module passed validation, not that streams will work.", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
	FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
		BasicTextField(value = query, onValueChange = { query = it; page = 0 }, singleLine = true,
			textStyle = TextStyle(color = AniLifeColors.Foreground, fontSize = 12.sp), cursorBrush = SolidColor(AniLifeColors.Primary),
			modifier = Modifier.widthIn(min = 160.dp, max = 210.dp).clip(RoundedCornerShape(8.dp)).background(AniLifeColors.SettingsControl)
				.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(8.dp)).semantics { contentDescription = "Search providers" }.padding(horizontal = 10.dp, vertical = 9.dp),
			decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search providers...", color = AniLifeColors.MutedForeground, fontSize = 12.sp); inner() } })
		SettingsDropdown(listOf("all" to "All statuses", "Ready" to "Ready", "Unsupported" to "Unsupported", "Invalid" to "Invalid"), filter) { filter = it; page = 0 }
		BrowserGridControls(density) { value -> page = 0; onGridChange(value.toString()) }
	}
	Text("${filtered.size} matching providers", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
	BoxWithConstraints(Modifier.fillMaxWidth()) {
		val columns = browserGridColumns(density.columns, maxWidth.value, 180f)
		val pageSize = columns * density.rows
		val currentPage = serverPageIndex(page, filtered.size, pageSize)
		LaunchedEffect(currentPage) { page = currentPage }
		Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
			if (filtered.isEmpty()) Text("No providers match this search and filter.", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
			filtered.drop(currentPage * pageSize).take(pageSize).chunked(columns).forEach { row ->
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					row.forEach { status ->
						Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(AniLifeColors.SettingsControl)
							.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(8.dp))
							.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
							Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
								Text(status.module.name, color = AniLifeColors.Foreground, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
								Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Inspect ${status.module.name}") { selected = status.module.path; confirming = false }, contentAlignment = Alignment.Center) {
									Icon(Icons.Outlined.Info, contentDescription = "Inspect ${status.module.name}", tint = AniLifeColors.MutedForeground, modifier = Modifier.size(16.dp))
								}
							}
							Text("Imported · ${status.module.sizeBytes / 1024} KB", color = AniLifeColors.MutedForeground, fontSize = 11.sp)
							Text(status.state.name, color = if (status.state == ImportedProviderState.Ready) AniLifeColors.Primary else AniLifeColors.Destructive, fontSize = 11.sp)
						}
					}
					repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
				}
			}
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
				SettingsButton("Previous", enabled = currentPage > 0) { page = currentPage - 1 }
				Text("${currentPage + 1} / ${serverPageCount(filtered.size, pageSize)}", color = AniLifeColors.MutedForeground, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp))
				SettingsButton("Next", enabled = currentPage + 1 < serverPageCount(filtered.size, pageSize)) { page = currentPage + 1 }
			}
		}
	}
	if (selected != null) {
		InspectorDrawer("Provider inspector", { selected = null; confirming = false }) {
			if (selectedItem == null) {
				Text("This provider is no longer in the inventory.", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
			} else {
				InspectorCard {
					InspectorSectionTitle("Installed module")
					Text(selectedItem.module.name, color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
					InspectorDetail("Source", "Imported")
					InspectorDetail("Size", "${selectedItem.module.sizeBytes / 1024} KB")
				}
				InspectorSectionTitle("Validation")
				InspectorCard {
					InspectorDetail("Status", selectedItem.state.name)
					selectedItem.reason?.takeIf { it.isNotBlank() }?.let { Text(it, color = AniLifeColors.MutedForeground, fontSize = 12.sp) }
					Text("Ready indicates validation passed; it does not guarantee stream availability.", color = AniLifeColors.MutedForeground, fontSize = 11.sp)
				}
				InspectorSectionTitle("Manage provider")
				if (confirming) {
					Text("Remove this imported module?", color = AniLifeColors.Foreground, fontSize = 12.sp)
					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						SettingsButton("Confirm removal") { onRemove(selectedItem); selected = null; confirming = false }
						SettingsButton("Cancel") { confirming = false }
					}
				} else {
					SettingsButton("Remove provider") { confirming = true }
				}
			}
		}
	}
}
