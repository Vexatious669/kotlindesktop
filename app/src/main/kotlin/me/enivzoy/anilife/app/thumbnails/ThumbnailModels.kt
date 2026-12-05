package me.enivzoy.anilife.app.thumbnails

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.abs

internal const val THUMBNAIL_INDEX_VERSION = 1
internal const val THUMBNAIL_PREVIEW_WIDTH = 160
internal const val THUMBNAIL_PREVIEW_HEIGHT = 90
internal const val THUMBNAIL_GRID_COLUMNS = 5
internal const val THUMBNAIL_GRID_ROWS = 5
internal const val THUMBNAIL_GRID_PADDING = 2
internal const val THUMBNAIL_GRID_MARGIN = 2

data class ThumbnailEntry(
    val timestampMs: Long,
    val sheetId: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

data class ThumbnailSheetInfo(
    val id: Int,
    val file: String,
    val width: Int,
    val height: Int,
)

data class ThumbnailWindow(val startMs: Long, val endMs: Long) {
    fun covers(timeMs: Long, toleranceMs: Long = 8_000L): Boolean =
        timeMs >= startMs - toleranceMs && timeMs <= endMs + toleranceMs
}

data class ThumbnailIndex(
    val fingerprint: String,
    val durationMs: Long,
    val generatedAt: Long,
    val complete: Boolean,
    val sheets: List<ThumbnailSheetInfo>,
    val entries: List<ThumbnailEntry>,
    val windows: List<ThumbnailWindow> = emptyList(),
    val source: String = "",
    val version: Int = THUMBNAIL_INDEX_VERSION,
) {
    fun nearest(timeMs: Long, maxDistanceMs: Long = Long.MAX_VALUE): ThumbnailEntry? {
        if (entries.isEmpty()) return null
        var low = 0
        var high = entries.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (entries[mid].timestampMs < timeMs) low = mid + 1 else high = mid - 1
        }
        val after = entries.getOrNull(low)
        val before = entries.getOrNull(low - 1)
        val chosen = when {
            before == null -> after
            after == null -> before
            abs(after.timestampMs - timeMs) < abs(before.timestampMs - timeMs) -> after
            else -> before
        } ?: return null
        return chosen.takeIf { maxDistanceMs == Long.MAX_VALUE || abs(it.timestampMs - timeMs) <= maxDistanceMs }
    }

    fun hasWindow(timeMs: Long): Boolean = windows.any { it.covers(timeMs) }
}

internal data class ThumbnailCell(val x: Int, val y: Int, val width: Int, val height: Int)

internal data class SpriteGrid(
    val columns: Int = THUMBNAIL_GRID_COLUMNS,
    val rows: Int = THUMBNAIL_GRID_ROWS,
    val tileWidth: Int = THUMBNAIL_PREVIEW_WIDTH,
    val tileHeight: Int = THUMBNAIL_PREVIEW_HEIGHT,
    val padding: Int = THUMBNAIL_GRID_PADDING,
    val margin: Int = THUMBNAIL_GRID_MARGIN,
) {
    val sheetWidth: Int get() = margin * 2 + columns * tileWidth + (columns - 1) * padding
    val sheetHeight: Int get() = margin * 2 + rows * tileHeight + (rows - 1) * padding

    fun cell(frame: Int): ThumbnailCell {
        val column = frame % columns
        val row = frame / columns
        return ThumbnailCell(
            x = margin + column * (tileWidth + padding),
            y = margin + row * (tileHeight + padding),
            width = tileWidth,
            height = tileHeight,
        )
    }
}

enum class ThumbnailTrackKind { AUTO, VTT, SPRITE_SHEET }

data class ThumbnailTrackHint(
    val url: String,
    val kind: ThumbnailTrackKind = ThumbnailTrackKind.AUTO,
    val headers: Map<String, String> = emptyMap(),
    val tileWidth: Int = THUMBNAIL_PREVIEW_WIDTH,
    val tileHeight: Int = THUMBNAIL_PREVIEW_HEIGHT,
    val columns: Int? = null,
    val rows: Int? = null,
    val intervalMs: Long? = null,
    val startMs: Long = 0L,
    val count: Int? = null,
)

data class ThumbnailMedia(
    val fingerprint: String,
    val localPath: Path?,
    val remoteUrl: String?,
    val headers: Map<String, String>,
    val durationMs: Long,
    val providerTrack: ThumbnailTrackHint?,
    val format: String,
    val provider: String,
    val server: String,
    val audio: String,
    val title: String,
    val episode: Double,
    val seriesId: Long,
    val resolvedUrl: String? = null,
) {
    val isLocal: Boolean get() = localPath != null
    val inputUrl: String? get() = resolvedUrl ?: remoteUrl
}

data class ThumbnailTimeline(
    val index: ThumbnailIndex,
    val directory: Path,
)

internal fun localThumbnailFingerprint(path: Path): String = runCatching {
    val normalized = path.toAbsolutePath().normalize()
    val text = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
        normalized.toString().lowercase()
    } else {
        normalized.toString()
    }
    val size = Files.size(normalized)
    val modified = Files.getLastModifiedTime(normalized).toMillis()
    sha256("local|$text|$size|$modified")
}.getOrElse {
    sha256("local|${path.toAbsolutePath().normalize()}")
}

internal fun remoteThumbnailFingerprint(
    seriesId: Long,
    episode: Double,
    provider: String,
    server: String,
    audio: String,
    format: String,
    title: String,
): String = sha256(
    listOf(
        "remote", seriesId.toString(), episode.toString(), provider, server, audio, format, title,
    ).joinToString("|"),
)

internal fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }