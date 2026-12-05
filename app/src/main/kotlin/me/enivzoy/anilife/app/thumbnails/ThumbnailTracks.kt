package me.enivzoy.anilife.app.thumbnails

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import org.jetbrains.skia.Image as SkiaImage

private val thumbnailLogger = KotlinLogging.logger("AniLife.thumbnails")

internal class ThumbnailTrackLoader(
    private val client: HttpClient = defaultClient(),
) {
    private val videoVariants = ConcurrentHashMap<String, String>()

    fun forgetVideoVariant(fingerprint: String) {
        videoVariants.remove(fingerprint)
    }

    suspend fun resolveVideoVariant(media: ThumbnailMedia): String? {
        videoVariants[media.fingerprint]?.let { return it }
        val source = media.remoteUrl ?: return null
        val looksHls = media.format.equals("hls", ignoreCase = true) || source.contains(".m3u8", ignoreCase = true)
        if (!looksHls) return null
        val fetched = fetch(source, media.headers, 2 * 1024 * 1024) ?: return null
        val variants = ThumbnailTrackParser.parseHlsVariants(String(fetched.bytes, Charsets.UTF_8), fetched.url)
        val videoOnly = variants.filter { it.height != null }
        val selected = (videoOnly.ifEmpty { variants }).minByOrNull { it.bandwidth ?: Long.MAX_VALUE } ?: return null
        videoVariants[media.fingerprint] = selected.url
        thumbnailLogger.info {
            "resolved thumbnail video variant fingerprint=${media.fingerprint.take(12)} " +
                "bandwidth=${selected.bandwidth} height=${selected.height}"
        }
        return selected.url
    }

    suspend fun load(media: ThumbnailMedia, directory: Path): ThumbnailIndex? {
        media.providerTrack?.let { hint ->
            val loaded = runCatching { loadProviderTrack(media, hint, directory) }.getOrElse { failure ->
                thumbnailLogger.warn(failure) { "provider thumbnail track failed fingerprint=${media.fingerprint.take(12)}" }
                null
            }
            if (loaded != null) return loaded
        }
        val looksHls = media.format.equals("hls", ignoreCase = true) ||
            media.remoteUrl?.contains(".m3u8", ignoreCase = true) == true
        if (!looksHls || media.remoteUrl == null) return null
        return runCatching { loadHls(media, directory) }.getOrElse { failure ->
            thumbnailLogger.warn(failure) { "HLS thumbnail discovery failed fingerprint=${media.fingerprint.take(12)}" }
            null
        }
    }

    private suspend fun loadProviderTrack(media: ThumbnailMedia, hint: ThumbnailTrackHint, directory: Path): ThumbnailIndex? {
        val headers = media.headers + hint.headers
        val kind = when (hint.kind) {
            ThumbnailTrackKind.VTT -> ThumbnailTrackKind.VTT
            ThumbnailTrackKind.SPRITE_SHEET -> ThumbnailTrackKind.SPRITE_SHEET
            ThumbnailTrackKind.AUTO -> if (hint.url.substringBefore('?').lowercase().endsWith(".vtt")) {
                ThumbnailTrackKind.VTT
            } else {
                ThumbnailTrackKind.SPRITE_SHEET
            }
        }
        thumbnailLogger.info {
            "provider thumbnail source found fingerprint=${media.fingerprint.take(12)} kind=$kind"
        }
        return when (kind) {
            ThumbnailTrackKind.VTT -> loadVtt(media, hint, headers, directory)
            ThumbnailTrackKind.SPRITE_SHEET -> loadSpriteHint(media, hint, headers, directory)
            ThumbnailTrackKind.AUTO -> null
        }
    }

    private suspend fun loadVtt(
        media: ThumbnailMedia,
        hint: ThumbnailTrackHint,
        headers: Map<String, String>,
        directory: Path,
    ): ThumbnailIndex? {
        val fetched = fetch(hint.url, headers, 2 * 1024 * 1024) ?: return null
        val cues = ThumbnailTrackParser.parseWebVtt(String(fetched.bytes, Charsets.UTF_8), fetched.url)
        if (cues.isEmpty()) return null
        val sheetsByUrl = LinkedHashMap<String, ThumbnailSheetInfo>()
        val failedUrls = mutableSetOf<String>()
        val entries = mutableListOf<ThumbnailEntry>()
        var totalBytes = 0L
        var skipped = 0
        var truncated = false
        for (cue in cues) {
            if (sheetsByUrl.size >= 48 || totalBytes >= 24L * 1024 * 1024) {
                truncated = true
                break
            }
            val x = cue.x
            val y = cue.y
            val width = cue.width
            val height = cue.height
            if (x == null || y == null || width == null || height == null) {
                skipped++
                continue
            }
            var sheet = sheetsByUrl[cue.url]
            if (sheet == null) {
                if (cue.url in failedUrls) {
                    skipped++
                    continue
                }
                val image = fetch(cue.url, headers, 6 * 1024 * 1024)
                if (image == null) {
                    failedUrls += cue.url
                    skipped++
                    continue
                }
                totalBytes += image.bytes.size
                val dimensions = imageDimensions(image.bytes)
                if (dimensions == null || dimensions.first > 8_192 || dimensions.second > 8_192) {
                    failedUrls += cue.url
                    skipped++
                    continue
                }
                val id = sheetsByUrl.size
                val file = fileFor(directory, id, cue.url)
                Files.write(directory.resolve(file), image.bytes)
                sheet = ThumbnailSheetInfo(id, file, dimensions.first, dimensions.second)
                sheetsByUrl[cue.url] = sheet
            }
            if (width <= 0 || height <= 0 || x < 0 || y < 0 || x + width > sheet.width || y + height > sheet.height) {
                skipped++
                continue
            }
            entries += ThumbnailEntry(cue.startMs, sheet.id, x, y, width, height, cue.endMs)
        }
        if (entries.isEmpty()) return null
        return ThumbnailIndex(
            fingerprint = media.fingerprint,
            durationMs = media.durationMs,
            generatedAt = System.currentTimeMillis(),
            complete = !truncated && skipped == 0,
            sheets = sheetsByUrl.values.sortedBy(ThumbnailSheetInfo::id),
            entries = entries.sortedBy(ThumbnailEntry::timestampMs),
            source = "provider-vtt",
        )
    }

    private suspend fun loadSpriteHint(
        media: ThumbnailMedia,
        hint: ThumbnailTrackHint,
        headers: Map<String, String>,
        directory: Path,
    ): ThumbnailIndex? {
        val columns = hint.columns ?: return null
        val rows = hint.rows ?: return null
        if (columns <= 0 || rows <= 0) return null
        val fetched = fetch(hint.url, headers, 8 * 1024 * 1024) ?: return null
        val dimensions = imageDimensions(fetched.bytes) ?: return null
        if (dimensions.first > 8_192 || dimensions.second > 8_192) return null
        val file = fileFor(directory, 0, hint.url)
        Files.write(directory.resolve(file), fetched.bytes)
        val tileWidth = hint.tileWidth.takeIf { it > 0 } ?: (dimensions.first / columns).coerceAtLeast(1)
        val tileHeight = hint.tileHeight.takeIf { it > 0 } ?: (dimensions.second / rows).coerceAtLeast(1)
        val interval = hint.intervalMs?.takeIf { it > 0 } ?: 10_000L
        val count = hint.count?.coerceAtMost(columns * rows) ?: (columns * rows)
        val sheet = ThumbnailSheetInfo(0, file, dimensions.first, dimensions.second)
        val entries = (0 until count).mapNotNull { index ->
            val column = index % columns
            val row = index / columns
            val x = column * tileWidth
            val y = row * tileHeight
            if (x + tileWidth > dimensions.first || y + tileHeight > dimensions.second) return@mapNotNull null
            ThumbnailEntry(hint.startMs + index * interval, 0, x, y, tileWidth, tileHeight)
        }
        if (entries.isEmpty()) return null
        return ThumbnailIndex(
            fingerprint = media.fingerprint,
            durationMs = media.durationMs,
            generatedAt = System.currentTimeMillis(),
            complete = true,
            sheets = listOf(sheet),
            entries = entries.sortedBy(ThumbnailEntry::timestampMs),
            source = "provider-sprite",
        )
    }

    private suspend fun loadHls(media: ThumbnailMedia, directory: Path): ThumbnailIndex? {
        val sourceUrl = media.remoteUrl ?: return null
        val manifest = fetch(sourceUrl, media.headers, 2 * 1024 * 1024) ?: return null
        val body = String(manifest.bytes, Charsets.UTF_8)
        if (!body.contains("#EXTM3U", ignoreCase = true)) return null
        val imageStream = ThumbnailTrackParser.hlsImageStreamUri(body, manifest.url) ?: return null
        val playlistFetched = fetch(imageStream, media.headers, 2 * 1024 * 1024) ?: return null
        val playlist = ThumbnailTrackParser.parseHlsImagePlaylist(String(playlistFetched.bytes, Charsets.UTF_8), playlistFetched.url)
            ?: return null
        thumbnailLogger.info {
            "HLS thumbnail track found fingerprint=${media.fingerprint.take(12)} segments=${playlist.segments.size} tiles=${playlist.tiles != null}"
        }
        val sheets = mutableListOf<ThumbnailSheetInfo>()
        val entries = mutableListOf<ThumbnailEntry>()
        var bytes = 0L
        var nextId = 0
        for (segment in playlist.segments) {
            if (nextId >= 12 || bytes >= 24L * 1024 * 1024) break
            val image = fetch(segment.url, media.headers, 8 * 1024 * 1024) ?: continue
            bytes += image.bytes.size
            val dimensions = imageDimensions(image.bytes) ?: continue
            if (dimensions.first > 8_192 || dimensions.second > 8_192) continue
            val file = fileFor(directory, nextId, segment.url)
            Files.write(directory.resolve(file), image.bytes)
            val sheet = ThumbnailSheetInfo(nextId, file, dimensions.first, dimensions.second)
            sheets += sheet
            val tiles = playlist.tiles
            if (tiles != null) {
                val count = minOf(
                    tiles.columns * tiles.rows,
                    ceil(segment.durationMs.toDouble() / tiles.intervalMs.toDouble()).toInt().coerceAtLeast(1),
                )
                val interval = tiles.intervalMs.coerceAtLeast(1L)
                for (index in 0 until count) {
                    val column = index % tiles.columns
                    val row = index / tiles.columns
                    val x = column * tiles.tileWidth
                    val y = row * tiles.tileHeight
                    if (x + tiles.tileWidth > dimensions.first || y + tiles.tileHeight > dimensions.second) continue
                    entries += ThumbnailEntry(segment.startMs + index * interval, nextId, x, y, tiles.tileWidth, tiles.tileHeight)
                }
            } else {
                entries += ThumbnailEntry(segment.startMs, nextId, 0, 0, dimensions.first, dimensions.second)
            }
            nextId++
        }
        if (entries.isEmpty()) return null
        val complete = playlist.segments.size <= 12
        val coveredEnd = (entries.maxOfOrNull(ThumbnailEntry::timestampMs) ?: 0L) +
            (playlist.tiles?.intervalMs ?: 10_000L)
        return ThumbnailIndex(
            fingerprint = media.fingerprint,
            durationMs = media.durationMs,
            generatedAt = System.currentTimeMillis(),
            complete = complete,
            sheets = sheets,
            entries = entries.sortedBy(ThumbnailEntry::timestampMs),
            windows = listOf(ThumbnailWindow(0L, if (complete) media.durationMs.coerceAtLeast(coveredEnd) else coveredEnd)),
            source = "hls-image",
        )
    }

    private suspend fun fetch(url: String, headers: Map<String, String>, maxBytes: Int): FetchedBytes? =
        withContext(Dispatchers.IO) {
            val uri = runCatching { URI(url) }.getOrNull() ?: return@withContext null
            if (uri.scheme?.lowercase() !in setOf("http", "https")) return@withContext null
            val builder = runCatching {
                HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(20))
                    .GET()
            }.getOrNull() ?: return@withContext null
            headers.forEach { (key, value) ->
                if (key.lowercase() !in restrictedHeaders) runCatching { builder.header(key, value) }
            }
            if (headers.none { it.key.equals("User-Agent", true) }) {
                runCatching { builder.header("User-Agent", "AniLife/1.0") }
            }
            val response = runCatching { client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream()) }.getOrNull()
                ?: return@withContext null
            if (response.statusCode() !in 200..299) return@withContext null
            val bytes = response.body().use { input ->
                val buffer = ByteArray(64 * 1024)
                val output = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return@withContext null
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
            FetchedBytes(bytes, response.uri().toString())
        }

    private fun imageDimensions(bytes: ByteArray): Pair<Int, Int>? =
        runCatching {
            val image = SkiaImage.makeFromEncoded(bytes)
            image.width to image.height
        }.getOrNull()

    private fun fileFor(directory: Path, id: Int, url: String): String {
        val extension = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "jpg")
            .lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "avif") }
            ?: "jpg"
        return "track-%03d.%s".format(id, extension)
    }

    private data class FetchedBytes(val bytes: ByteArray, val url: String)

    companion object {
        private val restrictedHeaders = setOf(
            "host", "connection", "content-length", "expect", "upgrade", "date", "transfer-encoding", "keep-alive",
        )

        private fun defaultClient(): HttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build()
    }
}