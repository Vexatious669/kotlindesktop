package me.enivzoy.anilife.app.thumbnails

import java.net.URI

internal data class ThumbnailCue(
    val startMs: Long,
    val endMs: Long,
    val url: String,
    val x: Int? = null,
    val y: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
)

internal data class HlsTilesSpec(
    val tileWidth: Int,
    val tileHeight: Int,
    val columns: Int,
    val rows: Int,
    val intervalMs: Long,
)

internal data class HlsImageSegment(
    val startMs: Long,
    val durationMs: Long,
    val url: String,
)

internal data class HlsImagePlaylist(
    val segments: List<HlsImageSegment>,
    val tiles: HlsTilesSpec?,
)

internal data class HlsVariant(
    val url: String,
    val bandwidth: Long?,
    val height: Int?,
)

internal object ThumbnailTrackParser {
    private val tileKeys = listOf("thumbnailTrack", "thumbnail_track", "storyboard", "thumbnails", "previewTrack", "preview_track")

    fun parse(stream: Map<*, *>, server: Map<*, *>): ThumbnailTrackHint? =
        tileKeys.firstNotNullOfOrNull { key -> hint(stream[key]) }
            ?: tileKeys.firstNotNullOfOrNull { key -> hint(server[key]) }

    internal fun hint(value: Any?): ThumbnailTrackHint? {
        return when (value) {
            is String -> fromUrl(value)
            is Map<*, *> -> fromMap(value)
            else -> null
        }
    }

    private fun fromUrl(url: String): ThumbnailTrackHint? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val kind = when {
            isVtt(trimmed) -> ThumbnailTrackKind.VTT
            isImage(trimmed) -> ThumbnailTrackKind.SPRITE_SHEET
            else -> return null
        }
        return ThumbnailTrackHint(trimmed, kind)
    }

    private fun fromMap(map: Map<*, *>): ThumbnailTrackHint? {
        val url = sequenceOf("url", "src", "uri", "file", "vtt", "playlist")
            .mapNotNull { map[it] as? String }
            .firstOrNull(String::isNotBlank)
            ?: return null
        val type = sequenceOf("type", "kind", "format")
            .mapNotNull { map[it] as? String }
            .firstOrNull()
            ?.trim()
            ?.lowercase()
        val kind = when {
            type == "vtt" || isVtt(url) -> ThumbnailTrackKind.VTT
            type == "sprite" || type == "sheet" || type == "storyboard" -> ThumbnailTrackKind.SPRITE_SHEET
            isImage(url) -> ThumbnailTrackKind.SPRITE_SHEET
            else -> ThumbnailTrackKind.AUTO
        }
        val headers = when (val raw = map["headers"]) {
            is Map<*, *> -> raw.entries.mapNotNull { entry ->
                val key = entry.key as? String ?: return@mapNotNull null
                val value = entry.value as? String ?: return@mapNotNull null
                key to value
            }.toMap()
            is List<*> -> raw.mapNotNull { pair ->
                val parts = pair as? List<*> ?: return@mapNotNull null
                val key = parts.getOrNull(0) as? String ?: return@mapNotNull null
                val value = parts.getOrNull(1) as? String ?: return@mapNotNull null
                key to value
            }.toMap()
            else -> emptyMap()
        }
        return ThumbnailTrackHint(
            url = url.trim(),
            kind = kind,
            headers = headers,
            tileWidth = map.int("tileWidth", "tile_width", "thumbWidth", "thumb_width") ?: THUMBNAIL_PREVIEW_WIDTH,
            tileHeight = map.int("tileHeight", "tile_height", "thumbHeight", "thumb_height") ?: THUMBNAIL_PREVIEW_HEIGHT,
            columns = map.int("columns", "cols", "tileColumns", "tile_columns"),
            rows = map.int("rows", "tileRows", "tile_rows"),
            intervalMs = map.long("intervalMs", "interval_ms", "durationMs", "duration_ms")
                ?: map.long("interval", "duration")?.let { if (it < 1_000L) it * 1_000L else it },
            startMs = map.long("startMs", "start_ms", "start") ?: 0L,
            count = map.int("count", "frames", "tiles"),
        )
    }

    private fun Map<*, *>.int(vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { key ->
            when (val value = this[key]) {
                is Number -> value.toInt()
                is String -> value.toIntOrNull()
                else -> null
            }
        }?.takeIf { it > 0 }

    private fun Map<*, *>.long(vararg keys: String): Long? =
        keys.firstNotNullOfOrNull { key ->
            when (val value = this[key]) {
                is Number -> value.toLong()
                is String -> value.toLongOrNull()
                else -> null
            }
        }?.takeIf { it > 0L }

    private fun isVtt(value: String): Boolean =
        value.substringBefore('?').substringBefore('#').lowercase().endsWith(".vtt")

    private fun isImage(value: String): Boolean {
        val path = value.substringBefore('?').substringBefore('#').lowercase()
        return listOf(".jpg", ".jpeg", ".png", ".webp", ".avif").any(path::endsWith)
    }

    fun parseWebVtt(body: String, baseUrl: String): List<ThumbnailCue> {
        val base = runCatching { URI(baseUrl) }.getOrNull() ?: return emptyList()
        val cleaned = body.removePrefix("\uFEFF").trimStart()
        if (!cleaned.lineSequence().firstOrNull().orEmpty().trim().startsWith("WEBVTT", ignoreCase = true)) {
            return emptyList()
        }
        val cues = mutableListOf<ThumbnailCue>()
        val lines = cleaned.lineSequence().map(String::trim).toList()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            if (!line.contains("-->")) {
                index++
                continue
            }
            val times = line.split("-->").map(String::trim)
            val start = parseVttTime(times.getOrNull(0))
            if (start == null) {
                index++
                continue
            }
            val end = (parseVttTime(times.getOrNull(1)?.substringBefore(' ')) ?: start).coerceAtLeast(start)
            index++
            while (index < lines.size && lines[index].isBlank()) index++
            val imageLine = lines.getOrNull(index)?.takeIf { it.isNotBlank() && !it.startsWith("#") && !it.contains("-->") }
            if (imageLine == null) continue
            index++
            val urlPart = imageLine.substringBefore('#').trim()
            if (urlPart.isBlank()) continue
            val resolvedUri = runCatching { base.resolve(urlPart) }.getOrNull() ?: continue
            if (resolvedUri.scheme?.lowercase() !in setOf("http", "https")) continue
            val resolved = resolvedUri.toString()
            val xywh = Regex("#xywh=(?:pixel:)?(\\d+),(\\d+),(\\d+),(\\d+)", RegexOption.IGNORE_CASE)
                .find(imageLine)
                ?.groupValues
            cues += ThumbnailCue(
                startMs = start,
                endMs = end,
                url = resolved,
                x = xywh?.getOrNull(1)?.toIntOrNull(),
                y = xywh?.getOrNull(2)?.toIntOrNull(),
                width = xywh?.getOrNull(3)?.toIntOrNull(),
                height = xywh?.getOrNull(4)?.toIntOrNull(),
            )
        }
        return cues
    }

    private fun parseVttTime(value: String?): Long? {
        val text = value?.trim() ?: return null
        val parts = text.replace(',', '.').split(':')
        if (parts.isEmpty()) return null
        val seconds = parts.lastOrNull()?.toDoubleOrNull() ?: return null
        val minutes = parts.getOrNull(parts.size - 2)?.toLongOrNull() ?: 0L
        val hours = parts.getOrNull(parts.size - 3)?.toLongOrNull() ?: 0L
        return ((hours * 3600 + minutes * 60) * 1000.0 + seconds * 1000.0).toLong().coerceAtLeast(0L)
    }

    fun parseHlsVariants(master: String, baseUrl: String): List<HlsVariant> {
        val base = runCatching { URI(baseUrl) }.getOrNull() ?: return emptyList()
        val variants = mutableListOf<HlsVariant>()
        var bandwidth: Long? = null
        var height: Int? = null
        master.lineSequence().map(String::trim).forEach { line ->
            when {
                line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) -> {
                    bandwidth = Regex("BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE)
                        .find(line)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    height = Regex("RESOLUTION=\\d+x(\\d+)", RegexOption.IGNORE_CASE)
                        .find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                }
                line.isEmpty() || line.startsWith("#") -> Unit
                bandwidth != null || height != null -> {
                    val resolved = runCatching { base.resolve(line).toString() }.getOrNull()
                    if (resolved != null) variants += HlsVariant(resolved, bandwidth, height)
                    bandwidth = null
                    height = null
                }
            }
        }
        return variants
    }

    fun hlsImageStreamUri(master: String, baseUrl: String): String? {
        val base = runCatching { URI(baseUrl) }.getOrNull() ?: return null
        val line = master.lineSequence()
            .firstOrNull { it.trim().startsWith("#EXT-X-IMAGE-STREAM-INF", ignoreCase = true) }
            ?.trim()
            ?: return null
        val uri = Regex("URI=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.getOrNull(1)
            ?: return null
        return runCatching { base.resolve(uri).toString() }.getOrNull()
    }

    fun parseHlsImagePlaylist(body: String, baseUrl: String): HlsImagePlaylist? {
        val base = runCatching { URI(baseUrl) }.getOrNull() ?: return null
        if (!body.lineSequence().any { it.trim().startsWith("#EXTM3U", ignoreCase = true) }) return null
        val tileLine = body.lineSequence().firstOrNull { it.trim().startsWith("#EXT-X-TILES", ignoreCase = true) }
        val tiles = tileLine?.let(::parseTiles)
        val segments = mutableListOf<HlsImageSegment>()
        var pendingDurationMs = 0L
        var elapsedMs = 0L
        body.lineSequence().map(String::trim).forEach { line ->
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingDurationMs = (line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0)
                        .times(1000.0).toLong().coerceAtLeast(0L)
                }
                line.isEmpty() || line.startsWith("#") -> Unit
                pendingDurationMs > 0L -> {
                    val resolved = runCatching { base.resolve(line).toString() }.getOrNull()
                    if (resolved != null) {
                        segments += HlsImageSegment(elapsedMs, pendingDurationMs, resolved)
                        elapsedMs += pendingDurationMs
                    }
                    pendingDurationMs = 0L
                }
            }
        }
        return if (segments.isEmpty()) null else HlsImagePlaylist(segments, tiles)
    }

    private fun parseTiles(line: String): HlsTilesSpec? {
        val values = Regex("([A-Z0-9-]+)=([^,\\s]+)", RegexOption.IGNORE_CASE)
            .findAll(line)
            .associate { it.groupValues[1].uppercase() to it.groupValues[2] }
        val resolution = Regex("(\\d+)x(\\d+)").find(values["RESOLUTION"].orEmpty()) ?: return null
        val layout = Regex("(\\d+)x(\\d+)").find(values["LAYOUT"].orEmpty()) ?: return null
        val duration = values["DURATION"]?.toDoubleOrNull() ?: return null
        return HlsTilesSpec(
            tileWidth = resolution.groupValues[1].toInt(),
            tileHeight = resolution.groupValues[2].toInt(),
            columns = layout.groupValues[1].toInt(),
            rows = layout.groupValues[2].toInt(),
            intervalMs = (duration * 1000.0).toLong().coerceAtLeast(1L),
        )
    }
}