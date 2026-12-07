package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.enivzoy.anilife.app.data.AniListListEntry
import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.data.AniListScoreFormat
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.app.ui.appEnter
import me.enivzoy.anilife.app.ui.uiText

internal data class EditorEntry(
    val title: String,
    val episodes: Int?,
    val status: AniListListStatus,
    val progress: Int,
    val score: Double,
)

internal data class EditorScoreScale(val maximum: Double, val step: Double)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryEditorSurface(
    entry: EditorEntry,
    scale: EditorScoreScale,
    providerLabel: String,
    busy: Boolean,
    status: AniListListStatus,
    onStatusChange: (AniListListStatus) -> Unit,
    progressText: String,
    onProgressChange: (String) -> Unit,
    progressValid: Boolean,
    total: Int?,
    score: Double,
    onScoreChange: (Double) -> Unit,
    dirty: Boolean,
    onClose: () -> Unit,
    onDeleteRequest: () -> Unit,
    onSave: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(max = 640.dp)
            .clip(shape)
            .background(AniLifeColors.Card)
            .appEnter()
            .border(1.dp, AniLifeColors.Border, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    entry.title,
                    color = AniLifeColors.Foreground,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (total == null) uiText(UiText.EDITOR_ENTRY, providerLabel) else uiText(UiText.EDITOR_EPISODES_ON, total, providerLabel),
                    color = AniLifeColors.MutedForeground,
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = uiText(UiText.CLOSE), tint = AniLifeColors.MutedForeground)
            }
        }

        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EditorLabel(uiText(UiText.EDITOR_STATUS))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AniListListStatus.entries.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { option ->
                            FilterChip(
                                selected = status == option,
                                onClick = { onStatusChange(option) },
                                enabled = !busy,
                                label = { Text(uiText(libraryStatusKey(option)), fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                shape = RoundedCornerShape(9.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = AniLifeColors.Secondary,
                                    labelColor = AniLifeColors.MutedForeground,
                                    selectedContainerColor = AniLifeColors.Primary,
                                    selectedLabelColor = AniLifeColors.PrimaryForeground,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = !busy,
                                    selected = status == option,
                                    borderColor = AniLifeColors.Border,
                                    selectedBorderColor = AniLifeColors.Primary,
                                    borderWidth = 1.dp,
                                    selectedBorderWidth = 1.dp,
                                ),
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EditorLabel(uiText(UiText.EDITOR_WATCHED))
                OutlinedTextField(
                    value = progressText,
                    onValueChange = { text -> onProgressChange(text.filter(Char::isDigit).take(6)) },
                    enabled = !busy,
                    singleLine = true,
                    isError = !progressValid,
                    suffix = total?.let { { Text("/ $it", color = AniLifeColors.MutedForeground, fontSize = 13.sp) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = modalFieldColors(),
                )
                if (!progressValid) {
                    Text(
                        if (total == null) uiText(UiText.EDITOR_PROGRESS_UNKNOWN) else uiText(UiText.EDITOR_PROGRESS_LIMIT, total),
                        color = AniLifeColors.Destructive,
                        fontSize = 11.sp,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EditorLabel(uiText(UiText.EDITOR_SCORE))
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${formatEditorScore(score, scale)} / ${formatEditorScore(scale.maximum, scale)}",
                        color = AniLifeColors.Foreground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = score.toFloat(),
                    onValueChange = { onScoreChange(snapScore(it.toDouble(), scale)) },
                    valueRange = 0f..scale.maximum.toFloat(),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = AniLifeColors.Primary,
                        activeTrackColor = AniLifeColors.Primary,
                        inactiveTrackColor = AniLifeColors.Secondary,
                    ),
                )
                if (scale.step < 1.0) {
                    Text(
                        uiText(UiText.EDITOR_SCORE_HELP),
                        color = AniLifeColors.MutedForeground,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDeleteRequest, enabled = !busy) {
                Text(uiText(UiText.EDITOR_REMOVE_FROM_LIST), color = AniLifeColors.Destructive, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), color = AniLifeColors.Primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
            }
            Button(
                onClick = onSave,
                enabled = !busy && progressValid && dirty,
                shape = RoundedCornerShape(9.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AniLifeColors.Primary,
                    contentColor = AniLifeColors.PrimaryForeground,
                    disabledContainerColor = AniLifeColors.Secondary,
                    disabledContentColor = AniLifeColors.MutedForeground,
                ),
            ) {
                Text(uiText(UiText.EDITOR_SAVE), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp))
            }
        }
    }
}

@Composable
private fun EditorLabel(text: String) {
    Text(text, color = AniLifeColors.MutedForeground, fontSize = 12.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun modalFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AniLifeColors.Primary,
    unfocusedBorderColor = AniLifeColors.Border,
    focusedTextColor = AniLifeColors.Foreground,
    unfocusedTextColor = AniLifeColors.Foreground,
    cursorColor = AniLifeColors.Primary,
    focusedContainerColor = AniLifeColors.Secondary,
    unfocusedContainerColor = AniLifeColors.Secondary,
    errorBorderColor = AniLifeColors.Destructive,
)

internal fun AniListListEntry.toEditorEntry() = EditorEntry(
    title = anime.title,
    episodes = anime.episodes,
    status = status,
    progress = progress,
    score = score,
)

internal fun me.enivzoy.anilife.app.data.TrackingEntry.toEditorEntry() = EditorEntry(
    title = anime.title,
    episodes = anime.episodes,
    status = status,
    progress = progress,
    score = score,
)

internal fun me.enivzoy.anilife.app.data.TrackingScoreScale.toEditorScale() = EditorScoreScale(maximum, step)

internal fun AniListScoreFormat.toEditorScale() = EditorScoreScale(maximum, step)

internal fun formatEditorScore(score: Double, scale: EditorScoreScale): String =
    if (scale.step < 1.0) String.format(java.util.Locale.ROOT, "%.1f", score) else score.toInt().toString()

internal fun snapScore(value: Double, scale: EditorScoreScale): Double {
    val snapped = Math.round(value / scale.step) * scale.step
    val decimals = if (scale.step >= 1.0) 0 else 1
    val factor = if (decimals == 0) 1.0 else 10.0
    return (Math.round(snapped * factor) / factor).coerceIn(0.0, scale.maximum)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryEditorSurface(
    entry: AniListListEntry,
    scoreFormat: AniListScoreFormat,
    busy: Boolean,
    status: AniListListStatus,
    onStatusChange: (AniListListStatus) -> Unit,
    progressText: String,
    onProgressChange: (String) -> Unit,
    progressValid: Boolean,
    total: Int?,
    score: Double,
    onScoreChange: (Double) -> Unit,
    dirty: Boolean,
    onClose: () -> Unit,
    onDeleteRequest: () -> Unit,
    onSave: () -> Unit,
) = EntryEditorSurface(
    entry = entry.toEditorEntry(),
    scale = scoreFormat.toEditorScale(),
    providerLabel = "AniList",
    busy = busy,
    status = status,
    onStatusChange = onStatusChange,
    progressText = progressText,
    onProgressChange = onProgressChange,
    progressValid = progressValid,
    total = total,
    score = score,
    onScoreChange = onScoreChange,
    dirty = dirty,
    onClose = onClose,
    onDeleteRequest = onDeleteRequest,
    onSave = onSave,
)
