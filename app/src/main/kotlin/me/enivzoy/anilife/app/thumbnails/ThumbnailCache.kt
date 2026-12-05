package me.enivzoy.anilife.app.thumbnails

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

private val thumbnailLogger = KotlinLogging.logger("AniLife.thumbnails")

internal class ThumbnailDiskCache(
    private val root: File = defaultDirectory(),
    private val maxBytes: Long = 512L * 1024L * 1024L,
    private val maxDirectories: Int = 80,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun directory(fingerprint: String): Path? {
        if (!fingerprint.matches(Regex("[0-9a-f]{64}"))) return null
        return root.toPath().resolve(fingerprint)
    }

    fun load(fingerprint: String): ThumbnailIndex? {
        val directory = directory(fingerprint) ?: return null
        val file = directory.resolve("index.json")
        if (!file.isRegularFile()) return null
        val text = runCatching { Files.readString(file) }.getOrElse { failure ->
            thumbnailLogger.warn(failure) { "could not read thumbnail index fingerprint=${fingerprint.take(12)}" }
            return null
        }
        if (text.length > 8 * 1024 * 1024) {
            thumbnailLogger.warn { "rejected oversized thumbnail index fingerprint=${fingerprint.take(12)}" }
            return null
        }
        val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: run {
            thumbnailLogger.warn { "rejected malformed thumbnail index fingerprint=${fingerprint.take(12)}" }
            return null
        }
        val index = runCatching { parse(parsed, fingerprint) }.getOrElse { failure ->
            thumbnailLogger.warn(failure) { "rejected invalid thumbnail index fingerprint=${fingerprint.take(12)}" }
            return null
        } ?: return null
        if (index.entries.isEmpty()) return null
        return index
    }

    fun save(index: ThumbnailIndex, directory: Path) {
        if (!index.fingerprint.matches(Regex("[0-9a-f]{64}"))) return
        runCatching {
            Files.createDirectories(directory)
            val target = directory.resolve("index.json")
            val temporary = directory.resolve("index.json.tmp")
            Files.writeString(temporary, encode(index))
            runCatching {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
            evict(index.fingerprint)
        }.onFailure { failure ->
            thumbnailLogger.warn(failure) { "could not save thumbnail index fingerprint=${index.fingerprint.take(12)}" }
        }
    }

    fun sheetFile(fingerprint: String, sheet: ThumbnailSheetInfo): Path? {
        val directory = directory(fingerprint) ?: return null
        val candidate = directory.resolve(sheet.file).normalize()
        return candidate.takeIf { it.startsWith(directory) }
    }

    fun writeSheet(fingerprint: String, fileName: String, bytes: ByteArray): Path? {
        val directory = directory(fingerprint) ?: return null
        val target = directory.resolve(fileName).normalize()
        if (!target.startsWith(directory)) return null
        return runCatching {
            Files.createDirectories(directory)
            Files.write(target, bytes)
            target
        }.onFailure { failure ->
            thumbnailLogger.warn(failure) { "could not write thumbnail sheet fingerprint=${fingerprint.take(12)}" }
        }.getOrNull()
    }

    fun readSheet(fingerprint: String, sheet: ThumbnailSheetInfo): ByteArray? {
        val file = sheetFile(fingerprint, sheet) ?: return null
        return runCatching { Files.readAllBytes(file) }.getOrNull()
    }

    private fun evict(keepFingerprint: String) {
        val directories = root.listFiles()?.filter { it.isDirectory } ?: return
        val entries = directories.mapNotNull { directory ->
            val fingerprint = directory.name
            if (!fingerprint.matches(Regex("[0-9a-f]{64}"))) return@mapNotNull null
            val size = directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            directory to size
        }.sortedBy { it.first.lastModified() }
        var total = entries.sumOf { it.second }
        var count = entries.size
        for ((directory, size) in entries) {
            if (total <= maxBytes && count <= maxDirectories) break
            if (directory.name == keepFingerprint) continue
            runCatching { directory.deleteRecursively() }
            thumbnailLogger.info { "thumbnail cache evicted fingerprint=${directory.name.take(12)} bytes=$size" }
            total -= size
            count--
        }
    }

    private fun encode(index: ThumbnailIndex): String = buildJsonObject {
        put("version", index.version)
        put("fingerprint", index.fingerprint)
        put("durationMs", index.durationMs)
        put("generatedAt", index.generatedAt)
        put("complete", index.complete)
        put("source", index.source)
        putJsonArray("sheets") {
            index.sheets.forEach { sheet ->
                addJsonObject {
                    put("id", sheet.id)
                    put("file", sheet.file)
                    put("width", sheet.width)
                    put("height", sheet.height)
                }
            }
        }
        putJsonArray("entries") {
            index.entries.forEach { entry ->
                addJsonObject {
                    put("timestampMs", entry.timestampMs)
                    put("sheetId", entry.sheetId)
                    put("x", entry.x)
                    put("y", entry.y)
                    put("width", entry.width)
                    put("height", entry.height)
                    entry.endMs?.let { put("endMs", it) }
                }
            }
        }
        putJsonArray("windows") {
            index.windows.forEach { window ->
                addJsonObject {
                    put("startMs", window.startMs)
                    put("endMs", window.endMs)
                }
            }
        }
    }.toString()

    private fun parse(json: JsonObject, fingerprint: String): ThumbnailIndex? {
        val version = json["version"]?.jsonPrimitive?.intOrNull ?: return null
        if (version != THUMBNAIL_INDEX_VERSION) return null
        if (json["fingerprint"]?.jsonPrimitive?.contentOrNull != fingerprint) return null
        val durationMs = json["durationMs"]?.jsonPrimitive?.longOrNull?.coerceAtLeast(0L) ?: 0L
        val generatedAt = json["generatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
        val complete = json["complete"]?.jsonPrimitive?.booleanOrNull ?: false
        val source = json["source"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val sheets = (json["sheets"] as? JsonArray).orEmpty().mapNotNull { element ->
            val sheet = element as? JsonObject ?: return@mapNotNull null
            val id = sheet["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val file = sheet["file"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val width = sheet["width"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val height = sheet["height"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            if (width <= 0 || height <= 0 || width > 8_192 || height > 8_192) return@mapNotNull null
            ThumbnailSheetInfo(id, File(file).name, width, height)
        }.associateBy(ThumbnailSheetInfo::id)
        val entries = (json["entries"] as? JsonArray).orEmpty().mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val timestampMs = entry["timestampMs"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val sheetId = entry["sheetId"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val x = entry["x"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val y = entry["y"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val width = entry["width"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val height = entry["height"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val endMs = entry["endMs"]?.jsonPrimitive?.longOrNull
            val sheet = sheets[sheetId] ?: return@mapNotNull null
            if (timestampMs < 0L || width <= 0 || height <= 0 || x < 0 || y < 0) return@mapNotNull null
            if (x + width > sheet.width || y + height > sheet.height) return@mapNotNull null
            if (durationMs > 0L && timestampMs > durationMs + 5_000L) return@mapNotNull null
            if (endMs != null && endMs < timestampMs) return@mapNotNull null
            ThumbnailEntry(timestampMs, sheetId, x, y, width, height, endMs)
        }.sortedBy(ThumbnailEntry::timestampMs)
        val windows = (json["windows"] as? JsonArray).orEmpty().mapNotNull { element ->
            val window = element as? JsonObject ?: return@mapNotNull null
            val start = window["startMs"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val end = window["endMs"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            ThumbnailWindow(start, end).takeIf { end > start && start >= 0L }
        }
        if (entries.isEmpty()) return null
        return ThumbnailIndex(
            fingerprint = fingerprint,
            durationMs = durationMs,
            generatedAt = generatedAt,
            complete = complete,
            sheets = sheets.values.sortedBy(ThumbnailSheetInfo::id),
            entries = entries,
            windows = windows,
            source = source,
            version = version,
        )
    }

    companion object {
        fun defaultDirectory(): File {
            val base = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(::File)
                ?: File(System.getProperty("user.home"), ".local/share")
            return File(base, "AniLife/thumbnail-cache")
        }
    }
}