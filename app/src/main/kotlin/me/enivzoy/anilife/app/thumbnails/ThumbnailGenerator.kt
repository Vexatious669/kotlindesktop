package me.enivzoy.anilife.app.thumbnails

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private val thumbnailLogger = KotlinLogging.logger("AniLife.thumbnails")

internal data class ThumbnailGenerationRequest(
    val media: ThumbnailMedia,
    val startMs: Long = 0L,
    val lengthMs: Long = 0L,
    val intervalMs: Long = 4_000L,
    val keyframesOnly: Boolean = false,
    val maxSheets: Int = 80,
    val sheetIdOffset: Int = 0,
    val sourceLabel: String = "",
)

internal data class GeneratedThumbnailSheet(
    val sheet: ThumbnailSheetInfo,
    val entries: List<ThumbnailEntry>,
)

internal data class ThumbnailGenerationResult(
    val sheets: List<GeneratedThumbnailSheet>,
    val complete: Boolean,
    val failure: String? = null,
)

internal object ThumbnailTools {
    fun ffmpeg(): String? = find("ffmpeg")
    fun ffprobe(): String? = find("ffprobe")

    private fun find(name: String): String? {
        val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val executable = if (isWindows) "$name.exe" else name
        val managed = System.getProperty("AniLife.ffmpeg.dir")
            ?: File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "AniLife/runtime/ffmpeg").absolutePath
        val directories = if (isWindows) {
            listOf(managed)
        } else {
            listOf(managed) + System.getenv("PATH")?.split(File.pathSeparator).orEmpty()
        }
        return directories.asSequence()
            .map { File(it, executable) }
            .firstOrNull { it.isFile && it.canExecute() }
            ?.absolutePath
    }
}

internal interface ThumbnailProducer {
    fun available(): Boolean
    suspend fun generate(
        request: ThumbnailGenerationRequest,
        outputDirectory: Path,
        onSheet: suspend (GeneratedThumbnailSheet) -> Unit,
    ): ThumbnailGenerationResult
    fun destroyActive()
}

internal class ThumbnailGenerator(
    private val ffmpeg: String? = ThumbnailTools.ffmpeg(),
    private val ffprobe: String? = ThumbnailTools.ffprobe(),
) : ThumbnailProducer {
    private val activeProcesses = ConcurrentHashMap.newKeySet<Process>()

    override fun available(): Boolean = ffmpeg != null

    override suspend fun generate(
        request: ThumbnailGenerationRequest,
        outputDirectory: Path,
        onSheet: suspend (GeneratedThumbnailSheet) -> Unit,
    ): ThumbnailGenerationResult {
        val executable = ffmpeg ?: return ThumbnailGenerationResult(emptyList(), false, "ffmpeg unavailable")
        val media = request.media
        val durationMs = when {
            request.lengthMs > 0L -> request.lengthMs
            media.durationMs > 0L -> media.durationMs
            else -> probeDuration(media.localPath) ?: 0L
        }
        val local = media.localPath
        val keyframes = if (local != null && request.keyframesOnly) probeKeyframes(local) else null
        val averageKeyframeMs = keyframes?.takeIf { it.size >= 2 }?.let { (it.last() - it.first()) / (it.size - 1) }
        val keyframePlan = if (local == null) {
            request.keyframesOnly
        } else {
            keyframes != null && keyframes.size >= 8 &&
                keyframes.size <= 1_800 && (averageKeyframeMs ?: Long.MAX_VALUE) <= 8_000L
        }
        val intervalMs = if (local != null && !keyframePlan) {
            val cap = 1_200L
            val computed = if (durationMs > 0L) durationMs / cap else request.intervalMs
            computed.coerceAtLeast(4_000L)
        } else {
            request.intervalMs.coerceAtLeast(500L)
        }
        val filter = buildFilter(
            keyframes = keyframePlan,
            intervalMs = intervalMs,
        )
        runCatching { Files.createDirectories(outputDirectory) }
        val pattern = outputDirectory.resolve("sheet-%03d.jpg")
        val command = buildCommand(
            executable = executable,
            media = media,
            filter = filter,
            outputPattern = pattern.toString(),
            startMs = if (local == null) request.startMs else 0L,
            lengthMs = if (local == null) durationMs else 0L,
            maxSheets = request.maxSheets,
            skipNonKeyframes = keyframePlan,
            sheetIdOffset = request.sheetIdOffset,
        )
        thumbnailLogger.info {
            "thumbnail generation start fingerprint=${media.fingerprint.take(12)} " +
                "local=${local != null} keyframes=$keyframePlan intervalMs=$intervalMs startMs=${request.startMs} " +
                "lengthMs=$durationMs source=${request.sourceLabel}"
        }
        val timestamps = mutableListOf<Long>()
        val sheets = mutableListOf<GeneratedThumbnailSheet>()
        val diagnostics = ArrayDeque<String>()
        var emittedLocal = 0
        val offsetMs = if (local == null) request.startMs else 0L
        val queue = LinkedBlockingQueue<String>()
        fun consume(line: String) {
            val pts = parsePts(line)
            if (pts != null) {
                synchronized(timestamps) {
                    timestamps += ((offsetMs + (pts * 1000.0).toLong()).coerceAtLeast(0L))
                }
                return
            }
            if (diagnostics.size >= 12) diagnostics.removeFirst()
            diagnostics.addLast(sanitizeFfmpegLine(line))
        }
        suspend fun emitReady(waitForFile: Boolean) {
            while (true) {
                val snapshot = synchronized(timestamps) { timestamps.toList() }
                val completeSheets = snapshot.size / FRAMES_PER_SHEET
                if (emittedLocal >= completeSheets) return
                val sheetId = request.sheetIdOffset + emittedLocal
                val file = if (waitForFile) {
                    awaitStableSheet(outputDirectory, sheetId)
                } else {
                    quickStableSheet(outputDirectory, sheetId)
                } ?: return
                val entries = entriesFor(sheetId, emittedLocal, snapshot)
                if (entries.isEmpty()) return
                val sheet = GeneratedThumbnailSheet(
                    ThumbnailSheetInfo(sheetId, file.name, thumbnailGrid().sheetWidth, thumbnailGrid().sheetHeight),
                    entries,
                )
                sheets += sheet
                onSheet(sheet)
                emittedLocal++
            }
        }
        val process = startProcess(command)
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { queue.offer(it) }
                }
            }
        }.apply { isDaemon = true; start() }
        try {
            while (process.isAlive) {
                currentCoroutineContext().ensureActive()
                queue.poll(100, TimeUnit.MILLISECONDS)?.let(::consume)
                emitReady(false)
            }
            reader.join(3_000)
            while (true) {
                val line = queue.poll() ?: break
                consume(line)
            }
            val exit = process.waitFor()
            emitReady(true)
            val snapshot = synchronized(timestamps) { timestamps.toList() }
            if (snapshot.size % FRAMES_PER_SHEET != 0 && emittedLocal == snapshot.size / FRAMES_PER_SHEET) {
                val sheetId = request.sheetIdOffset + emittedLocal
                val file = awaitStableSheet(outputDirectory, sheetId)
                if (file != null) {
                    val entries = entriesFor(sheetId, emittedLocal, snapshot)
                    if (entries.isNotEmpty()) {
                        val sheet = GeneratedThumbnailSheet(
                            ThumbnailSheetInfo(sheetId, file.name, thumbnailGrid().sheetWidth, thumbnailGrid().sheetHeight),
                            entries,
                        )
                        sheets += sheet
                        onSheet(sheet)
                    }
                }
            }
            if (exit != 0) {
                thumbnailLogger.warn {
                    "thumbnail generation exited=$exit fingerprint=${media.fingerprint.take(12)} detail=${diagnostics.joinToString(" | ")}"
                }
                return ThumbnailGenerationResult(sheets, false, "ffmpeg exit $exit")
            }
            thumbnailLogger.info {
                "thumbnail generation done fingerprint=${media.fingerprint.take(12)} frames=${snapshot.size} sheets=${sheets.size}"
            }
            return ThumbnailGenerationResult(sheets, true)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                if (process.isAlive) {
                    process.destroyForcibly()
                    process.waitFor(10, TimeUnit.SECONDS)
                }
                activeProcesses.remove(process)
            }
        }
    }

    suspend fun probeDuration(path: Path?): Long? {
        val tool = ffprobe ?: return null
        if (path == null) return null
        val output = capture(
            listOf(tool, "-v", "error", "-show_entries", "format=duration", "-of", "default=nw=1:nk=1", path.toString()),
            maxLines = 8,
        ) ?: return null
        return output.lineSequence().map(String::trim).firstOrNull()?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.times(1000.0)?.toLong()
    }

    suspend fun probeKeyframes(path: Path): List<Long>? {
        val tool = ffprobe ?: return null
        val output = capture(
            listOf(
                tool, "-v", "error", "-skip_frame", "nokey", "-select_streams", "v:0",
                "-show_entries", "frame=pts_time", "-of", "csv=p=0", path.toString(),
            ),
            maxLines = 6_000,
        ) ?: return null
        return output.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .mapNotNull(String::toDoubleOrNull)
            .filter { it.isFinite() && it >= 0.0 }
            .map { (it * 1000.0).toLong() }
            .distinct()
            .sorted()
            .toList()
    }

    override fun destroyActive() {
        activeProcesses.toList().forEach { process ->
            runCatching { process.destroyForcibly() }
        }
        activeProcesses.clear()
    }

    private suspend fun capture(command: List<String>, maxLines: Int): String? {
        return withContext(Dispatchers.IO) {
            val process = runCatching { ProcessBuilder(command).redirectErrorStream(true).start() }.getOrNull() ?: return@withContext null
            activeProcesses += process
            val queue = LinkedBlockingQueue<String>()
            val reader = Thread {
                runCatching {
                    process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEach { queue.offer(it) }
                    }
                }
            }.apply { isDaemon = true; start() }
            try {
                val lines = mutableListOf<String>()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
                while (process.isAlive || queue.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    if (System.nanoTime() > deadline) {
                        process.destroyForcibly()
                        return@withContext null
                    }
                    val line = queue.poll(100, TimeUnit.MILLISECONDS)
                    if (line != null && lines.size < maxLines) lines += line
                }
                reader.join(2_000)
                while (true) {
                    val line = queue.poll() ?: break
                    if (lines.size < maxLines) lines += line
                }
                if (process.waitFor() != 0) return@withContext null
                lines.joinToString("\n")
            } finally {
                if (process.isAlive) process.destroyForcibly()
                activeProcesses.remove(process)
            }
        }
    }

    private fun startProcess(command: List<String>): Process {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        activeProcesses += process
        return process
    }

    private suspend fun quickStableSheet(directory: Path, sheetId: Int): File? {
        val file = directory.resolve("sheet-%03d.jpg".format(sheetId)).toFile()
        if (!file.isFile || file.length() <= 0L) return null
        val first = file.length()
        delay(25)
        return file.takeIf { it.length() == first && first > 0L }
    }

    private suspend fun awaitStableSheet(directory: Path, sheetId: Int): File? {
        val file = directory.resolve("sheet-%03d.jpg".format(sheetId)).toFile()
        repeat(60) {
            if (file.isFile && file.length() > 0L) {
                val first = file.length()
                delay(60)
                if (file.length() == first && first > 0L) return file
            }
            delay(60)
        }
        return null
    }

    private fun entriesFor(sheetId: Int, localSheet: Int, timestamps: List<Long>): List<ThumbnailEntry> {
        val grid = thumbnailGrid()
        val start = localSheet * FRAMES_PER_SHEET
        val end = (start + FRAMES_PER_SHEET).coerceAtMost(timestamps.size)
        return (start until end).mapNotNull { frame ->
            val timestamp = timestamps.getOrNull(frame) ?: return@mapNotNull null
            val cell = grid.cell(frame - start)
            ThumbnailEntry(timestamp, sheetId, cell.x, cell.y, cell.width, cell.height)
        }
    }

    private fun buildFilter(keyframes: Boolean, intervalMs: Long): String {
        val grid = thumbnailGrid()
        val selection = if (keyframes) {
            "select='eq(pict_type,I)',"
        } else {
            val seconds = (intervalMs.coerceAtLeast(1_000L) / 1000.0)
            "fps=1/${"%.3f".format(seconds).trimEnd('0').trimEnd('.')},"
        }
        return selection +
            "scale=${grid.tileWidth}:${grid.tileHeight}:force_original_aspect_ratio=decrease," +
            "pad=${grid.tileWidth}:${grid.tileHeight}:(ow-iw)/2:(oh-ih)/2," +
            "showinfo," +
            "tile=${grid.columns}x${grid.rows}:padding=${grid.padding}:margin=${grid.margin}"
    }

    internal fun buildCommand(
        executable: String,
        media: ThumbnailMedia,
        filter: String,
        outputPattern: String,
        startMs: Long,
        lengthMs: Long,
        maxSheets: Int,
        skipNonKeyframes: Boolean,
        sheetIdOffset: Int,
    ): List<String> = buildList {
        add(executable)
        addAll(listOf("-hide_banner", "-loglevel", "info", "-nostdin", "-y"))
        if (media.localPath == null) {
            addAll(listOf("-protocol_whitelist", "file,http,https,tcp,tls,crypto"))
            if (media.format.equals("hls", ignoreCase = true) || media.inputUrl?.contains(".m3u8", ignoreCase = true) == true) {
                addAll(listOf("-allowed_segment_extensions", "ALL", "-extension_picky", "0"))
            }
            addAll(listOf("-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "6"))
            val userAgent = media.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
            val referer = media.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            val other = media.headers.filterKeys { !it.equals("User-Agent", true) && !it.equals("Referer", true) }
            addAll(listOf("-user_agent", userAgent ?: "AniLife/1.0"))
            if (referer != null) addAll(listOf("-referer", referer))
            if (other.isNotEmpty()) addAll(listOf("-headers", other.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"))
            if (startMs > 0L) addAll(listOf("-ss", formatSeconds(startMs)))
            if (lengthMs > 0L) addAll(listOf("-t", formatSeconds(lengthMs)))
        }
        if (skipNonKeyframes) addAll(listOf("-skip_frame", "nokey"))
        addAll(listOf("-i", media.localPath?.toString() ?: media.inputUrl.orEmpty()))
        addAll(listOf("-map", "0:v:0"))
        addAll(listOf("-vf", filter))
        addAll(listOf("-an", "-sn", "-fps_mode", "vfr"))
        addAll(
            listOf(
                "-q:v", "5", "-frames:v", maxSheets.coerceAtLeast(1).toString(),
                "-f", "image2", "-start_number", sheetIdOffset.coerceAtLeast(0).toString(), outputPattern,
            ),
        )
    }

    private fun formatSeconds(milliseconds: Long): String =
        "%.3f".format(milliseconds / 1000.0)

    private fun parsePts(line: String): Double? {
        if (!line.contains("pts_time:")) return null
        return Regex("pts_time:(-?[0-9.]+)").find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun sanitizeFfmpegLine(line: String): String {
        var text = line.replace(Regex("https?://\\S+"), "<url>")
        text = text.replace(Regex("(?i)(authorization|cookie)\\s*:\\s*[^,]+"), "${'$'}1: <redacted>")
        return text.take(240)
    }

    companion object {
        internal const val FRAMES_PER_SHEET = THUMBNAIL_GRID_COLUMNS * THUMBNAIL_GRID_ROWS
        internal fun thumbnailGrid() = SpriteGrid()
    }
}

internal fun thumbnailEngine(): ThumbnailGenerator = ThumbnailGenerator()