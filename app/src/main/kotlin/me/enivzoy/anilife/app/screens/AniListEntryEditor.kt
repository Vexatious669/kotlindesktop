package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.enivzoy.anilife.app.data.AniListListEntry
import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.data.AniListScoreFormat
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.app.ui.appEnter
import me.enivzoy.anilife.app.ui.uiText
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListEntryEditorDialog(
    entry: EditorEntry,
    scale: EditorScoreScale,
    providerLabel: String,
    busy: Boolean,
    onClose: () -> Unit,
    onUpdate: (AniListListStatus, Int, Double) -> Unit,
    onDelete: () -> Unit,
) {
    val total = entry.episodes?.takeIf { it > 0 }
    var status by remember(entry.title, providerLabel) { mutableStateOf(entry.status) }
    var progressText by remember(entry.title, providerLabel) { mutableStateOf(entry.progress.toString()) }
    var score by remember(entry.title, providerLabel) { mutableStateOf(entry.score.coerceIn(0.0, scale.maximum)) }
    var showDeleteConfirm by remember(entry.title, providerLabel) { mutableStateOf(false) }

    val progress = progressText.toIntOrNull()
    val progressValid = progress != null && progress >= 0 && (total == null || progress <= total)
    val dirty = status != entry.status || progress != entry.progress || score != entry.score

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            EntryEditorSurface(
                entry = entry,
                scale = scale,
                providerLabel = providerLabel,
                busy = busy,
                status = status,
                onStatusChange = { status = it },
                progressText = progressText,
                onProgressChange = { progressText = it },
                progressValid = progressValid,
                total = total,
                score = score,
                onScoreChange = { score = it },
                dirty = dirty,
                onClose = onClose,
                onDeleteRequest = { showDeleteConfirm = true },
                onSave = {
                    val count = progress ?: entry.progress
                    onUpdate(status, count.coerceIn(0, total ?: Int.MAX_VALUE), score)
                },
            )
        }
    }
    if (showDeleteConfirm) {
        Dialog(onDismissRequest = { showDeleteConfirm = false }) {
            Column(
                Modifier.widthIn(max = 380.dp).clip(RoundedCornerShape(16.dp))
                    .background(AniLifeColors.Card)
                    .appEnter()
                    .border(1.dp, AniLifeColors.Border, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(uiText(UiText.EDITOR_REMOVE_TITLE, providerLabel), color = AniLifeColors.Foreground, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    uiText(UiText.EDITOR_REMOVE_MESSAGE, entry.title, providerLabel),
                    color = AniLifeColors.MutedForeground,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text(uiText(UiText.CANCEL)) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AniLifeColors.Destructive,
                            contentColor = AniLifeColors.Foreground,
                        ),
                    ) { Text(uiText(UiText.EDITOR_REMOVE), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AniListEntryEditorDialog(
    entry: AniListListEntry,
    scoreFormat: AniListScoreFormat,
    busy: Boolean,
    onClose: () -> Unit,
    onUpdate: (AniListListStatus, Int, Double) -> Unit,
    onDelete: () -> Unit,
) = ListEntryEditorDialog(
    entry = entry.toEditorEntry(),
    scale = scoreFormat.toEditorScale(),
    providerLabel = "AniList",
    busy = busy,
    onClose = onClose,
    onUpdate = onUpdate,
    onDelete = onDelete,
)


internal fun formatEditorScore(score: Double, format: AniListScoreFormat): String =
    if (format.step < 1.0) String.format(Locale.ROOT, "%.1f", score) else score.toInt().toString()

internal fun snapScore(value: Double, format: AniListScoreFormat): Double {
    val step = format.step
    val snapped = Math.round(value / step) * step
    val decimals = if (step >= 1.0) 0 else 1
    val factor = if (decimals == 0) 1.0 else 10.0
    return (Math.round(snapped * factor) / factor).coerceIn(0.0, format.maximum)
}
