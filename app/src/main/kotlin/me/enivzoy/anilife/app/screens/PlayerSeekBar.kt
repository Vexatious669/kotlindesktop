package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.enivzoy.anilife.app.thumbnails.ThumbnailEntry
import me.enivzoy.anilife.app.thumbnails.ThumbnailTimeline
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerSeekBar(
    positionSeconds: Double,
    durationSeconds: Double,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 4.dp,
    touchHeight: Dp = 30.dp,
    enabled: Boolean = true,
    onScrubChange: (Double?) -> Unit = {},
    thumbnailTimeline: ThumbnailTimeline? = null,
    thumbnailRevision: Long = 0L,
    thumbnailImage: (ThumbnailEntry) -> ImageBitmap? = { null },
    onThumbnailRequested: (ThumbnailEntry) -> Unit = {},
    onThumbnailMissing: (Long) -> Unit = {},
) {
    var dragging by remember { mutableStateOf<Double?>(null) }
    var hoverSeconds by remember { mutableStateOf<Double?>(null) }
    var barWidthPx by remember { mutableStateOf(0f) }
    val previewFingerprint = thumbnailTimeline?.index?.fingerprint
    var lastImage by remember(previewFingerprint) { mutableStateOf<ImageBitmap?>(null) }
    var lastEntry by remember(previewFingerprint) { mutableStateOf<ThumbnailEntry?>(null) }
    val density = LocalDensity.current
    val duration = durationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    val fraction = (dragging ?: positionSeconds.takeIf(Double::isFinite).orZero())
        .let { if (duration > 0.0) (it / duration).coerceIn(0.0, 1.0).toFloat() else 0f }
    val previewSeconds = dragging ?: hoverSeconds
    val previewFraction = previewSeconds?.let {
        if (duration > 0.0) (it / duration).coerceIn(0.0, 1.0) else 0.0
    }
    val previewEntry = remember(previewFingerprint, thumbnailTimeline?.index?.generatedAt, thumbnailRevision, previewSeconds) {
        previewSeconds?.let { seconds ->
            thumbnailTimeline?.index?.nearest((seconds * 1000.0).toLong(), NEAREST_PREVIEW_MS)
        }
    }
    val previewImage = remember(previewEntry, thumbnailRevision) {
        previewEntry?.let(thumbnailImage)
    }
    LaunchedEffect(previewEntry, previewImage) {
        if (previewEntry != null && previewImage == null) onThumbnailRequested(previewEntry)
    }
    LaunchedEffect(previewEntry, previewImage) {
        if (previewEntry != null && previewImage != null) {
            lastEntry = previewEntry
            lastImage = previewImage
        }
    }
    LaunchedEffect(previewSeconds, previewEntry, thumbnailTimeline?.index?.fingerprint) {
        val seconds = previewSeconds ?: return@LaunchedEffect
        if (previewEntry == null) onThumbnailMissing((seconds * 1000.0).toLong())
    }
    val shownEntry = if (previewEntry != null && previewImage != null) previewEntry else lastEntry
    val shownImage = previewImage ?: lastImage
    val trackColor = Color.White.copy(alpha = if (enabled && duration > 0.0) 0.30f else 0.14f)
    val playedColor = Color.White.copy(alpha = if (enabled && duration > 0.0) 0.92f else 0.2f)

    BoxWithConstraints(modifier.fillMaxWidth().height(touchHeight + 18.dp)) {
        val barModifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(touchHeight)
            .onSizeChanged { barWidthPx = it.width.toFloat() }
            .onPointerEvent(PointerEventType.Enter) { event ->
                updateHover(event.changes.firstOrNull()?.position?.x, barWidthPx, density.density, duration) { hoverSeconds = it }
            }
            .onPointerEvent(PointerEventType.Move) { event ->
                updateHover(event.changes.firstOrNull()?.position?.x, barWidthPx, density.density, duration) { hoverSeconds = it }
            }
            .onPointerEvent(PointerEventType.Exit) { hoverSeconds = null }
            .pointerInput(duration, enabled) {
                detectTapGestures { point ->
                    if (enabled && duration > 0.0) onSeek((point.x / size.width * duration).coerceIn(0.0, duration))
                }
            }
            .pointerInput(duration, enabled) {
                detectDragGestures(
                    onDragStart = { point ->
                        if (enabled && duration > 0.0) {
                            dragging = (point.x / size.width * duration).coerceIn(0.0, duration)
                            hoverSeconds = dragging
                            onScrubChange(dragging)
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        if (enabled && duration > 0.0) {
                            dragging = (change.position.x / size.width * duration).coerceIn(0.0, duration)
                            hoverSeconds = dragging
                            onScrubChange(dragging)
                        }
                    },
                    onDragEnd = { dragging?.let(onSeek); dragging = null; onScrubChange(null) },
                    onDragCancel = { dragging = null; onScrubChange(null) },
                )
            }
        Box(barModifier) {
            Canvas(Modifier.fillMaxWidth().height(touchHeight)) {
                val inset = 6.dp.toPx()
                val left = inset
                val right = (size.width - inset).coerceAtLeast(left)
                val y = size.height / 2f
                val stroke = if (dragging != null) (trackHeight.toPx() * 1.7f).coerceAtLeast(8.dp.toPx()) else trackHeight.toPx().coerceAtLeast(4.dp.toPx())
                drawLine(trackColor, Offset(left, y), Offset(right, y), stroke, StrokeCap.Round)
                val x = left + (right - left) * fraction
                if (duration > 0.0) drawLine(playedColor, Offset(left, y), Offset(x, y), stroke, StrokeCap.Round)
                drawCircle(playedColor, if (dragging != null) 7.dp.toPx() else 4.dp.toPx(), Offset(x, y))
            }
        }
        if (previewSeconds != null && previewFraction != null && duration > 0.0) {
            val previewWidth = if (maxWidth < 360.dp) 120.dp else 160.dp
            val previewHeight = previewWidth * 9f / 16f
            val imageVisible = shownImage != null && shownEntry != null
            val popupHeight = previewHeight + 30.dp
            val popupX = (maxWidth * previewFraction.toFloat() - previewWidth / 2f)
                .coerceIn(0.dp, (maxWidth - previewWidth).coerceAtLeast(0.dp))
            Column(
                Modifier.align(Alignment.TopStart).offset(x = popupX, y = -(popupHeight + 6.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (imageVisible) {
                    Canvas(
                        Modifier.width(previewWidth).height(previewHeight).clip(RoundedCornerShape(5.dp)),
                    ) {
                        val entry = shownEntry ?: return@Canvas
                        val image = shownImage ?: return@Canvas
                        val scale = min(size.width / entry.width.toFloat(), size.height / entry.height.toFloat())
                        val destinationWidth = (entry.width * scale).roundToInt().coerceAtLeast(1)
                        val destinationHeight = (entry.height * scale).roundToInt().coerceAtLeast(1)
                        drawImage(
                            image = image,
                            srcOffset = IntOffset(entry.x, entry.y),
                            srcSize = IntSize(entry.width, entry.height),
                            dstOffset = IntOffset(
                                ((size.width - destinationWidth) / 2f).roundToInt(),
                                ((size.height - destinationHeight) / 2f).roundToInt(),
                            ),
                            dstSize = IntSize(destinationWidth, destinationHeight),
                        )
                    }
                } else {
                    Box(
                        Modifier.width(previewWidth).height(previewHeight).clip(RoundedCornerShape(5.dp))
                            .background(Color.White.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (previewEntry == null) "Preview…" else "Loading…",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                        )
                    }
                }
                Text(
                    formatPlayerTime(previewSeconds),
                    Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun updateHover(x: Float?, widthPx: Float, density: Float, duration: Double, update: (Double?) -> Unit) {
    if (x == null || widthPx <= 0f || duration <= 0.0) {
        update(null)
        return
    }
    val inset = 6f * density
    val usable = (widthPx - inset * 2f).coerceAtLeast(1f)
    val fraction = ((x - inset) / usable).coerceIn(0f, 1f)
    update(fraction * duration)
}

private const val NEAREST_PREVIEW_MS = 15_000L

private fun Double?.orZero(): Double = this ?: 0.0

internal fun formatPlayerTime(seconds: Double): String {
    val total = seconds.takeIf(Double::isFinite)?.coerceAtLeast(0.0)?.roundToLong() ?: 0L
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val remainder = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainder)
    else "%02d:%02d".format(minutes, remainder)
}