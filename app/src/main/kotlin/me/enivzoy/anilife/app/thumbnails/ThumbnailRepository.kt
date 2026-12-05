package me.enivzoy.anilife.app.thumbnails

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import me.enivzoy.anilife.core.diagnostics.ActionBreadcrumbs
import org.jetbrains.skia.Image as SkiaImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min

private val thumbnailLogger = KotlinLogging.logger("AniLife.thumbnails")

internal class ThumbnailRepository(
    private val cache: ThumbnailDiskCache = ThumbnailDiskCache(),
    private val generator: ThumbnailProducer = ThumbnailGenerator(),
    private val trackLoader: ThumbnailTrackLoader = ThumbnailTrackLoader(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val timelines = MutableStateFlow<Map<String, ThumbnailTimeline>>(emptyMap())
    private val revision = MutableStateFlow(0L)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val windowStates = ConcurrentHashMap<String, WindowState>()
    private val frameStates = ConcurrentHashMap<String, WindowState>()
    private val generationLocks = ConcurrentHashMap<String, Mutex>()
    private val indexLocks = ConcurrentHashMap<String, Mutex>()
    private val inputLocks = ConcurrentHashMap<String, Mutex>()
    private val resolvedInputs = ConcurrentHashMap<String, ThumbnailMedia>()
    private val sheetCounters = ConcurrentHashMap<String, AtomicInteger>()
    private val loaded = ConcurrentHashMap.newKeySet<String>()
    private val trackAttempted = ConcurrentHashMap.newKeySet<String>()
    private val sheetMemory = object : LinkedHashMap<SheetKey, ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SheetKey, ImageBitmap>): Boolean =
            size > MAX_CACHED_SHEETS || estimatedBytes() > MAX_CACHED_BYTES
    }
    private val sheetLock = Any()
    private val decoding = ConcurrentHashMap<SheetKey, kotlinx.coroutines.Deferred<ImageBitmap?>>()
    private val failedSheets = ConcurrentHashMap.newKeySet<SheetKey>()
    private val globalGeneration = Semaphore(1)
    private val frameGeneration = Semaphore(1)

    val timelinesState: StateFlow<Map<String, ThumbnailTimeline>> = timelines.asStateFlow()
    val revisionState: StateFlow<Long> = revision.asStateFlow()

    fun prepare(media: ThumbnailMedia, startPositionMs: Long) {
        val directory = cache.directory(media.fingerprint) ?: return
        timelines.value[media.fingerprint]?.index?.takeIf { it.complete }?.let { return }
        val currentJob = jobs[media.fingerprint]
        if (currentJob?.isActive == true) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                Files.createDirectories(directory)
                val existing = loadCached(media, directory)
                if (existing?.index?.complete == true) return@launch
                val wantsTrack = media.providerTrack != null || media.format.equals("hls", true) ||
                    media.remoteUrl?.contains(".m3u8", ignoreCase = true) == true
                if (wantsTrack && trackAttempted.add(media.fingerprint)) {
                    val track = trackLoader.load(media, directory)
                    if (track != null) {
                        val normalized = track.copy(
                            durationMs = track.durationMs.takeIf { it > 0L } ?: media.durationMs,
                            generatedAt = clock(),
                        )
                        indexLock(media.fingerprint).withLock {
                            saveAndPublish(media, directory, normalized)
                        }
                        thumbnailLogger.info {
                            "thumbnail track ready fingerprint=${media.fingerprint.take(12)} source=${normalized.source} entries=${normalized.entries.size}"
                        }
                        ActionBreadcrumbs.record("Thumbnail track ready source=${normalized.source} entries=${normalized.entries.size}")
                        return@launch
                    }
                }
                if (media.isLocal) {
                    generateLocal(media, directory)
                } else {
                    generateRemoteWindow(media, directory, startPositionMs.coerceAtLeast(0L))
                }
            } catch (cancelled: CancellationException) {
                thumbnailLogger.info { "thumbnail preparation cancelled fingerprint=${media.fingerprint.take(12)}" }
                throw cancelled
            } catch (failure: Throwable) {
                thumbnailLogger.warn(failure) { "thumbnail preparation failed fingerprint=${media.fingerprint.take(12)}" }
            } finally {
                jobs.remove(media.fingerprint, currentCoroutineContext()[Job])
            }
        }
        jobs[media.fingerprint] = job
        job.start()
    }

    fun requestWindow(media: ThumbnailMedia, timeMs: Long) {
        if (media.isLocal) return
        val timeline = timelines.value[media.fingerprint] ?: return
        if (timeline.index.complete || timeline.index.hasWindow(timeMs)) return
        if (timeline.index.nearest(timeMs, WINDOW_NEAR_MS) != null) return
        synchronized(windowStates) {
            val state = windowStates.computeIfAbsent(media.fingerprint) { WindowState() }
            state.pendingMs = timeMs
            if (state.job?.isActive == true) return
            val job = scope.launch {
                try {
                    while (true) {
                        delay(WINDOW_DEBOUNCE_MS)
                        val target = synchronized(windowStates) {
                            val pending = state.pendingMs
                            state.pendingMs = null
                            pending
                        } ?: break
                        val current = timelines.value[media.fingerprint]?.index
                        if (current != null && current.windows.size >= MAX_REMOTE_WINDOWS) break
                        if (current != null && current.hasWindow(target)) continue
                        generateRemoteWindow(media, cache.directory(media.fingerprint) ?: break, target)
                        if (synchronized(windowStates) { state.pendingMs } == null) break
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    thumbnailLogger.warn(failure) { "remote thumbnail window failed fingerprint=${media.fingerprint.take(12)}" }
                } finally {
                    synchronized(windowStates) { state.job = null }
                }
            }
            state.job = job
        }
    }

    fun requestFrame(media: ThumbnailMedia, timeMs: Long) {
        if (media.isLocal) return
        val timeline = timelines.value[media.fingerprint]
        if (timeline != null && (timeline.index.complete || timeline.index.source.startsWith("provider"))) return
        if (timeline?.index?.nearest(timeMs, FAST_FRAME_NEAR_MS) != null) return
        synchronized(frameStates) {
            val state = frameStates.computeIfAbsent(media.fingerprint) { WindowState() }
            state.pendingMs = timeMs
            if (state.job?.isActive == true) return
            val job = scope.launch {
                try {
                    while (true) {
                        delay(FAST_FRAME_DEBOUNCE_MS)
                        val target = synchronized(frameStates) {
                            val pending = state.pendingMs
                            state.pendingMs = null
                            pending
                        } ?: break
                        val current = timelines.value[media.fingerprint]?.index
                        if (current != null && current.nearest(target, FAST_FRAME_NEAR_MS) != null) continue
                        generateFastFrame(media, cache.directory(media.fingerprint) ?: break, target)
                        if (synchronized(frameStates) { state.pendingMs } == null) break
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    thumbnailLogger.warn(failure) { "fast thumbnail frame failed fingerprint=${media.fingerprint.take(12)}" }
                } finally {
                    synchronized(frameStates) { state.job = null }
                }
            }
            state.job = job
        }
    }

    fun cancel(fingerprint: String) {
        jobs.remove(fingerprint)?.cancel()
        synchronized(windowStates) {
            windowStates.remove(fingerprint)?.job?.cancel()
        }
        synchronized(frameStates) {
            frameStates.remove(fingerprint)?.job?.cancel()
        }
        resolvedInputs.remove(fingerprint)
        trackLoader.forgetVideoVariant(fingerprint)
    }

    fun image(fingerprint: String, entry: ThumbnailEntry): ImageBitmap? {
        val key = SheetKey(fingerprint, entry.sheetId)
        synchronized(sheetLock) { sheetMemory[key] }?.let { return it }
        ensureSheet(fingerprint, entry)
        return null
    }

    fun ensureSheet(fingerprint: String, entry: ThumbnailEntry) {
        val key = SheetKey(fingerprint, entry.sheetId)
        if (synchronized(sheetLock) { key in sheetMemory }) return
        if (key in failedSheets) return
        val timeline = timelines.value[fingerprint] ?: return
        val sheet = timeline.index.sheets.firstOrNull { it.id == entry.sheetId } ?: return
        decoding.computeIfAbsent(key) {
            scope.async {
                try {
                    val bytes = cache.readSheet(fingerprint, sheet) ?: run {
                        failedSheets += key
                        return@async null
                    }
                    val startedAt = System.nanoTime()
                    val decoded = runCatching { SkiaImage.makeFromEncoded(bytes) }.getOrNull()
                    if (decoded == null) {
                        failedSheets += key
                        return@async null
                    }
                    if (decoded.width != sheet.width || decoded.height != sheet.height) {
                        thumbnailLogger.warn {
                            "thumbnail sheet size mismatch fingerprint=${fingerprint.take(12)} sheet=${sheet.id} " +
                                "expected=${sheet.width}x${sheet.height} actual=${decoded.width}x${decoded.height}"
                        }
                        failedSheets += key
                        return@async null
                    }
                    val bitmap = decoded.toComposeImageBitmap()
                    synchronized(sheetLock) { sheetMemory[key] = bitmap }
                    revision.update { it + 1 }
                    val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
                    thumbnailLogger.info {
                        "thumbnail sheet decoded fingerprint=${fingerprint.take(12)} sheet=${sheet.id} timeMs=$elapsedMs"
                    }
                    bitmap
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    thumbnailLogger.warn(failure) { "thumbnail sheet decode failed fingerprint=${fingerprint.take(12)} sheet=${sheet.id}" }
                    failedSheets += key
                    null
                } finally {
                    decoding.remove(key)
                }
            }
        }
    }

    fun close() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        windowStates.values.forEach { it.job?.cancel() }
        windowStates.clear()
        frameStates.values.forEach { it.job?.cancel() }
        frameStates.clear()
        scope.cancel()
        generator.destroyActive()
    }

    private fun loadCached(media: ThumbnailMedia, directory: Path): ThumbnailTimeline? {
        timelines.value[media.fingerprint]?.let { return it }
        if (!loaded.add(media.fingerprint)) return null
        val index = cache.load(media.fingerprint) ?: run {
            thumbnailLogger.info { "thumbnail cache miss fingerprint=${media.fingerprint.take(12)}" }
            return null
        }
        val normalized = index.copy(
            durationMs = index.durationMs.takeIf { it > 0L } ?: media.durationMs,
        )
        val timeline = ThumbnailTimeline(normalized, directory)
        publish(timeline)
        thumbnailLogger.info {
            "thumbnail cache hit fingerprint=${media.fingerprint.take(12)} entries=${normalized.entries.size} complete=${normalized.complete}"
        }
        return timeline
    }

    private suspend fun generateLocal(media: ThumbnailMedia, directory: Path) {
        if (!generator.available()) {
            thumbnailLogger.warn { "ffmpeg unavailable for thumbnail generation" }
            return
        }
        val mutex = generationLocks.computeIfAbsent(media.fingerprint) { Mutex() }
        mutex.withLock {
            globalGeneration.withPermit {
                val request = ThumbnailGenerationRequest(
                    media = media,
                    intervalMs = 4_000L,
                    keyframesOnly = true,
                    maxSheets = 80,
                    sourceLabel = "local",
                )
                val result = withTimeout(LOCAL_GENERATION_TIMEOUT_MS) {
                    generator.generate(request, directory) { sheet ->
                        appendGeneratedSheet(media, directory, sheet)
                    }
                }
                if (result.complete) {
                    indexLock(media.fingerprint).withLock {
                        val current = timelines.value[media.fingerprint]?.index
                        if (current != null) {
                            saveAndPublish(
                                media,
                                directory,
                                current.copy(generatedAt = clock(), complete = true, source = "local"),
                            )
                        }
                        ActionBreadcrumbs.record("Thumbnail timeline complete entries=${current?.entries?.size ?: 0}")
                    }
                } else {
                    thumbnailLogger.warn { "thumbnail generation incomplete fingerprint=${media.fingerprint.take(12)} reason=${result.failure}" }
                }
            }
        }
    }

    private suspend fun generateRemoteWindow(media: ThumbnailMedia, directory: Path, timeMs: Long) {
        if (!generator.available()) return
        val current = timelines.value[media.fingerprint]?.index
        if (current != null && current.windows.size >= MAX_REMOTE_WINDOWS) return
        val window = remoteThumbnailWindow(timeMs, media.durationMs)
        val start = window.startMs
        val end = window.endMs
        if (end - start < 10_000L) return
        if (current != null && current.windows.any { it.covers(timeMs) }) return
        val offset = reserveSheetIds(media.fingerprint, 2)
        val input = resolveInput(media)
        val mutex = generationLocks.computeIfAbsent(media.fingerprint) { Mutex() }
        mutex.withLock {
            globalGeneration.withPermit {
                thumbnailLogger.info {
                    "remote thumbnail window start fingerprint=${media.fingerprint.take(12)} startMs=$start lengthMs=${end - start}"
                }
                val request = ThumbnailGenerationRequest(
                    media = input.copy(durationMs = end - start),
                    startMs = start,
                    lengthMs = end - start,
                    intervalMs = 10_000L,
                    keyframesOnly = true,
                    maxSheets = 2,
                    sheetIdOffset = offset,
                    sourceLabel = "remote-window",
                )
                val result = withTimeout(REMOTE_GENERATION_TIMEOUT_MS) {
                    generator.generate(request, directory) { sheet ->
                        appendGeneratedSheet(media, directory, sheet)
                    }
                }
                indexLock(media.fingerprint).withLock {
                    val latest = timelines.value[media.fingerprint]?.index ?: return@withPermit
                    val window = ThumbnailWindow(start, end)
                    val windows = (latest.windows.filterNot { it.startMs == start && it.endMs == end } + window)
                        .sortedBy(ThumbnailWindow::startMs)
                    saveAndPublish(
                        media,
                        directory,
                        latest.copy(
                            generatedAt = clock(),
                            windows = windows,
                            source = if (result.sheets.isEmpty()) latest.source else "remote-window",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun generateFastFrame(media: ThumbnailMedia, directory: Path, timeMs: Long) {
        if (!generator.available()) return
        val start = (timeMs - FAST_FRAME_LEAD_MS).coerceAtLeast(0L)
        val length = if (media.durationMs > 0L) {
            min(FAST_FRAME_LENGTH_MS, (media.durationMs - start).coerceAtLeast(0L))
        } else {
            FAST_FRAME_LENGTH_MS
        }
        if (length < 1_500L) return
        val offset = reserveSheetIds(media.fingerprint, 1)
        val input = resolveInput(media)
        frameGeneration.withPermit {
            thumbnailLogger.info {
                "fast thumbnail frame start fingerprint=${media.fingerprint.take(12)} startMs=$start lengthMs=$length"
            }
            withTimeout(FAST_FRAME_TIMEOUT_MS) {
                generator.generate(
                    ThumbnailGenerationRequest(
                        media = input.copy(durationMs = length),
                        startMs = start,
                        lengthMs = length,
                        intervalMs = 1_500L,
                        keyframesOnly = false,
                        maxSheets = 1,
                        sheetIdOffset = offset,
                        sourceLabel = "hover-frame",
                    ),
                    directory,
                ) { sheet -> appendGeneratedSheet(media, directory, sheet) }
            }
        }
    }

    private suspend fun appendGeneratedSheet(media: ThumbnailMedia, directory: Path, sheet: GeneratedThumbnailSheet) {
        invalidateSheet(media.fingerprint, sheet.sheet.id)
        indexLock(media.fingerprint).withLock {
            val current = timelines.value[media.fingerprint]?.index ?: ThumbnailIndex(
                fingerprint = media.fingerprint,
                durationMs = media.durationMs,
                generatedAt = clock(),
                complete = false,
                sheets = emptyList(),
                entries = emptyList(),
            )
            val sheets = (current.sheets.filterNot { it.id == sheet.sheet.id } + sheet.sheet).sortedBy(ThumbnailSheetInfo::id)
            val entries = (current.entries.filterNot { it.sheetId == sheet.sheet.id } + sheet.entries)
                .distinctBy { it.timestampMs to it.sheetId }
                .sortedBy(ThumbnailEntry::timestampMs)
            saveAndPublish(
                media,
                directory,
                current.copy(
                    durationMs = current.durationMs.takeIf { it > 0L } ?: media.durationMs,
                    generatedAt = clock(),
                    sheets = sheets,
                    entries = entries,
                    source = when {
                        current.source.startsWith("provider") -> current.source
                        media.isLocal -> "local"
                        else -> "remote-timeline"
                    },
                ),
            )
        }
    }

    private suspend fun resolveInput(media: ThumbnailMedia): ThumbnailMedia {
        if (media.isLocal) return media
        val cached = resolvedInputs[media.fingerprint]
        if (cached != null && cached.remoteUrl == media.remoteUrl) return cached
        val lock = inputLocks.computeIfAbsent(media.fingerprint) { Mutex() }
        return lock.withLock {
            val latest = resolvedInputs[media.fingerprint]
            if (latest != null && latest.remoteUrl == media.remoteUrl) return@withLock latest
            if (latest != null) {
                resolvedInputs.remove(media.fingerprint)
                trackLoader.forgetVideoVariant(media.fingerprint)
            }
            val variant = trackLoader.resolveVideoVariant(media)
            val resolved = if (variant != null) media.copy(resolvedUrl = variant) else media
            resolvedInputs[media.fingerprint] = resolved
            resolved
        }
    }

    private fun indexLock(fingerprint: String): Mutex = indexLocks.computeIfAbsent(fingerprint) { Mutex() }

    private fun reserveSheetIds(fingerprint: String, count: Int): Int {
        val currentMax = timelines.value[fingerprint]?.index?.sheets?.maxOfOrNull(ThumbnailSheetInfo::id) ?: -1
        val counter = sheetCounters.computeIfAbsent(fingerprint) { AtomicInteger(currentMax + 1) }
        return counter.getAndAdd(count)
    }

    private fun saveAndPublish(media: ThumbnailMedia, directory: Path, index: ThumbnailIndex) {
        val timeline = ThumbnailTimeline(index, directory)
        cache.save(index, directory)
        publish(timeline)
    }

    private fun invalidateSheet(fingerprint: String, sheetId: Int) {
        val key = SheetKey(fingerprint, sheetId)
        synchronized(sheetLock) { sheetMemory.remove(key) }
        decoding.remove(key)?.cancel()
        failedSheets.remove(key)
    }

    private fun publish(timeline: ThumbnailTimeline) {
        timelines.update { it + (timeline.index.fingerprint to timeline) }
        revision.update { it + 1 }
    }

    private fun estimatedBytes(): Long = sheetMemory.values.sumOf { it.width.toLong() * it.height * 4L }

    private data class SheetKey(val fingerprint: String, val sheetId: Int)

    private class WindowState {
        var job: Job? = null
        var pendingMs: Long? = null
    }

    companion object {
        private const val MAX_CACHED_SHEETS = 8
        private const val MAX_CACHED_BYTES = 96L * 1024L * 1024L
        private const val WINDOW_NEAR_MS = 10_000L
        private const val WINDOW_DEBOUNCE_MS = 350L
        private const val MAX_REMOTE_WINDOWS = 5
        private const val FAST_FRAME_NEAR_MS = 3_000L
        private const val FAST_FRAME_LEAD_MS = 1_000L
        private const val FAST_FRAME_LENGTH_MS = 3_000L
        private const val FAST_FRAME_DEBOUNCE_MS = 300L
        private const val FAST_FRAME_TIMEOUT_MS = 45_000L
        private const val LOCAL_GENERATION_TIMEOUT_MS = 10L * 60_000L
        private const val REMOTE_GENERATION_TIMEOUT_MS = 120_000L
    }
}

internal fun remoteThumbnailWindow(timeMs: Long, durationMs: Long): ThumbnailWindow {
    val start = max(0L, timeMs - 30_000L)
    val end = if (durationMs > 0L) min(durationMs, start + 90_000L) else start + 90_000L
    return ThumbnailWindow(start, end)
}

internal val ThumbnailRepositoryInstance: ThumbnailRepository by lazy {
    ThumbnailRepository().also { repository ->
        Runtime.getRuntime().addShutdownHook(Thread { repository.close() })
    }
}