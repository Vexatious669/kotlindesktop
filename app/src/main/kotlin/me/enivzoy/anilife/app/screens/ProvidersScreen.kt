package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.ExtensionOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.ExtensionIndexer
import me.enivzoy.anilife.app.data.ImportedProviderStatus
import me.enivzoy.anilife.app.data.ProviderCatalog
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.PageScrollbar
import java.awt.datatransfer.DataFlavor
import java.io.File

/**
 * The video providers the viewer imported.
 *
 * AniLife ships with none; a fresh install shows the empty state until a module is added.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun ProvidersScreen(
    catalog: ProviderCatalog,
    settings: AppSettings,
    onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var imported by remember { mutableStateOf<List<ImportedProviderStatus>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val indexSyncing by ExtensionIndexer.syncing.collectAsState()
    val indexEnabled by ExtensionIndexer.enabled.collectAsState()
    val indexChecked by ExtensionIndexer.checked.collectAsState()

    fun refresh(importFailures: List<String> = emptyList()) {
        scope.launch {
            loading = true
            error = null
            try {
                imported = catalog.importedWithStatus()
                error = importFailures.takeIf { it.isNotEmpty() }?.joinToString("\n")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = (importFailures + (failure.message ?: "Couldn't read the providers.")).joinToString("\n")
            } finally {
                loading = false
            }
        }
    }

    fun syncAndRefresh() {
        scope.launch {
            ExtensionIndexer.sync()
            refresh()
        }
    }

    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val files = try {
                    (event.dragData() as? DragData.FilesList)?.readFiles()?.map { java.io.File(it) }
                } catch (e: Exception) {
                    null
                } ?: run {
                    val transferable = event.awtTransferable
                    if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        (transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)?.filterIsInstance<File>()
                    } else {
                        emptyList()
                    }
                }
                if (files.isNullOrEmpty()) return false
                scope.launch {
                    refresh(importProviderFiles(files, catalog))
                }
                return true
            }
        }
    }

    LaunchedEffect(Unit) {
        ExtensionIndexer.sync()
    }

    LaunchedEffect(indexSyncing) {
        if (!indexSyncing) refresh()
    }

    val scrollState = rememberScrollState()
    Box(modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropTarget)
            .verticalScroll(scrollState)
            .padding(horizontal = 32.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Extension,
                contentDescription = null,
                tint = AniLifeColors.Foreground,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(13.dp))
            Column {
                Text("Providers", color = AniLifeColors.Foreground, fontSize = 29.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold)
                Text(
                    "The video providers AniLife plays through.",
                    color = AniLifeColors.MutedForeground,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
        }

        if (indexChecked && !indexEnabled) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AniLifeColors.Destructive.copy(alpha = 0.12f))
                    .border(1.dp, AniLifeColors.Destructive.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Provider system is currently disabled by the developer. No extensions will load.",
                    color = AniLifeColors.Destructive,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (!indexChecked || indexSyncing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = AniLifeColors.MutedForeground, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (indexSyncing) "Checking provider status…" else "Loading provider status…",
                    color = AniLifeColors.MutedForeground,
                    fontSize = 12.sp,
                )
            }
        }

        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = AniLifeColors.Foreground, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("Loading providers…", color = AniLifeColors.MutedForeground, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }

        error?.let { message ->
            Text(message, color = AniLifeColors.Destructive, fontSize = 13.sp, lineHeight = 18.sp)
        }

        if (!loading) {
            if (indexChecked && !indexEnabled) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.ExtensionOff,
                        contentDescription = null,
                        tint = AniLifeColors.Destructive,
                        modifier = Modifier.size(52.dp),
                    )
                    Text(
                        "Provider modules on disk are not loaded while the kill switch is active.",
                        color = AniLifeColors.MutedForeground,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.widthIn(max = 460.dp),
                    )
                    OutlinedButton(onClick = { syncAndRefresh() }) {
                        Text("Re-check provider status", fontSize = 14.sp, lineHeight = 18.sp)
                    }
                }
            } else if (imported.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Rounded.ExtensionOff,
                        contentDescription = null,
                        tint = AniLifeColors.MutedForeground,
                        modifier = Modifier.size(52.dp),
                    )
                    Text("No Providers Installed", color = AniLifeColors.Foreground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "AniLife ships without default providers. Click 'Import' to add a .wasm or .json extension.",
                        color = AniLifeColors.MutedForeground,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.widthIn(max = 460.dp),
                    )
                    Button(
                        onClick = {
                            val selected = chooseProviderFiles()
                            if (selected.isNotEmpty()) {
                                scope.launch { refresh(importProviderFiles(selected, catalog)) }
                            }
                        },
                        enabled = indexEnabled,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AniLifeColors.Primary,
                            contentColor = AniLifeColors.PrimaryForeground,
                        ),
                    ) {
                        Text("Import provider (.wasm or .json)", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = { syncAndRefresh() }) {
                        Text("Refresh", fontSize = 14.sp, lineHeight = 18.sp)
                    }
                }
            } else {
                ProviderBrowser(imported, settings.providerGridDensity, { density -> onSettingsChange { it.copy(providerGridDensity = density) } }) { status ->
                    scope.launch {
                        try {
                            catalog.remove(status.module)
                            refresh()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Couldn't remove the provider."
                        }
                    }
                }
                Text(
                    "Modules over 4 MiB or importing WASI HTTP/sockets are unsupported.",
                    color = AniLifeColors.MutedForeground, fontSize = 12.sp, lineHeight = 17.sp,
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val selected = chooseProviderFiles()
                            if (selected.isNotEmpty()) {
                                scope.launch { refresh(importProviderFiles(selected, catalog)) }
                            }
                        },
                        enabled = indexEnabled,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AniLifeColors.Primary,
                            contentColor = AniLifeColors.PrimaryForeground,
                        ),
                    ) {
                        Text("Import provider (.wasm or .json)", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = { syncAndRefresh() }) {
                        Text("Refresh", fontSize = 14.sp, lineHeight = 18.sp)
                    }
                }

                Text(
                    "Imported WebAssembly providers are sandboxed. JSON imports contain an encoded WebAssembly module.",
                    color = AniLifeColors.MutedForeground,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
    PageScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
    }
}