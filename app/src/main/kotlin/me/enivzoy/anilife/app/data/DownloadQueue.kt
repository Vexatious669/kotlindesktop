package me.enivzoy.anilife.app.data

import me.enivzoy.anilife.core.model.AnimeCard
import io.github.oshai.kotlinlogging.KotlinLogging

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.nio.file.Path
import java.util.UUID

private val downloadLogger = KotlinLogging.logger {}

enum class DownloadStatus { Queued, Running, Done, Failed, Cancelled }

// lets tests drive the queue without network or files
fun interface DownloadRunner {
    suspend fun run(
        job: DownloadJob,
        url: String,
        headers: Map<String, String>,
        onProgress: (Long, Long?, Float?) -> Unit,
    ): LocalEpisode
}

data class DownloadJob(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val episode: Double,
    val url: String,
    val audio: String,
    val downloadRoot: Path?,
    val anime: AnimeCard? = null,
    val episodeTitle: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val provider: String? = null,
    val maxHeight: Int = Int.MAX_VALUE,
    val resolve: (suspend (exclusions: DownloadSourceExclusions) -> AnimeVideoSource?)? = null,
    val status: DownloadStatus = DownloadStatus.Queued,
    val downloaded: Long = 0L,
    val total: Long? = null,
    val progressFraction: Float? = null,
    val error: String? = null,
    val localEpisode: LocalEpisode? = null,
    val onDownloaded: ((DownloadJob, LocalEpisode) -> Unit)? = null,
)

internal fun downloadProgressFraction(downloaded: Long, total: Long?): Float =
    if (total != null && total > 0L) (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) else 0f

class DownloadQueueManager(
    private val repository: AniListRepository?,
    private val scope: CoroutineScope,
    private val concurrency: Int = 3,
    private val runner: DownloadRunner? = null,
    private val performance: SeriesProviderPerformanceStore = SeriesProviderPerformanceStoreInstance,
) {
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    private val semaphore = Semaphore(concurrency.coerceAtLeast(1))
    private val handles = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val transferDurations = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val retriesInFlight = mutableSetOf<String>()
    private val enqueueLock = Any()

    fun enqueue(
        title: String,
        episode: Double,
        url: String,
        audio: String,
        downloadRoot: Path?,
        anime: AnimeCard? = null,
        episodeTitle: String? = null,
        headers: Map<String, String> = emptyMap(),
        provider: String? = null,
        maxHeight: Int = Int.MAX_VALUE,
        resolve: (suspend (exclusions: DownloadSourceExclusions) -> AnimeVideoSource?)? = null,
        onDownloaded: ((DownloadJob, LocalEpisode) -> Unit)? = null,
    ): String {
        val effectiveRoot = downloadRoot ?: DirectMediaDownloader.defaultDownloadDirectory()
        val rootKey = localDownloadPathKey(effectiveRoot)
        val titleKey = title.trim().lowercase()
        val job = DownloadJob(
            title = title,
            episode = episode,
            url = url,
            audio = audio,
            downloadRoot = effectiveRoot,
            anime = anime,
            episodeTitle = episodeTitle,
            headers = headers,
            provider = provider,
            maxHeight = maxHeight,
            resolve = resolve,
            onDownloaded = onDownloaded,
        )
        synchronized(enqueueLock) {
            // Check and insert under the same lock: two callers must not both observe "no job"
            // and enqueue the same episode.
            _jobs.value.firstOrNull { existing ->
                (existing.status == DownloadStatus.Queued || existing.status == DownloadStatus.Running) &&
                    existing.episode == episode &&
                    existing.audio.equals(audio, ignoreCase = true) &&
                    existing.title.trim().lowercase() == titleKey &&
                    existing.downloadRoot?.let(::localDownloadPathKey) == rootKey
            }?.let { return it.id }
            _jobs.update { it + job }
        }
        launchJob(job)
        return job.id
    }

    private fun launchJob(job: DownloadJob) {
        val handle = scope.launch {
            semaphore.withPermit {
                _jobs.update { list ->
                    list.map {
                        if (it.id == job.id) {
                            it.copy(status = DownloadStatus.Running, downloaded = 0L, total = null, progressFraction = null, error = null)
                        } else it
                    }
                }
                val startedAt = System.nanoTime()
                try {
                    val result = download(job)
                    val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
                    val transferMs = transferDurations.remove(job.id) ?: elapsedMs
                    job.provider?.let { provider ->
                        job.anime?.let { anime ->
                            performance.recordDownload(
                                seriesId = anime.id.toString(),
                                providerId = provider,
                                bytes = result.bytes,
                                elapsedMs = transferMs,
                                isNsfw = adultProviderLookup(anime.isAdult, anime.genres),
                            )
                        }
                    }
                    coroutineContext.ensureActive()
                    _jobs.update { list ->
                        list.map {
                            if (it.id == job.id) it.copy(
                                status = DownloadStatus.Done,
                                localEpisode = result,
                                downloaded = result.bytes,
                                total = result.bytes,
                                progressFraction = 1f,
                            ) else it
                        }
                    }
                    val completed = _jobs.value.firstOrNull { it.id == job.id && it.status == DownloadStatus.Done }
                    if (completed != null) {
                        try {
                            job.onDownloaded?.invoke(completed, result)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            downloadLogger.warn(failure) { "download complete but follow-up failed job=${job.id}" }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    _jobs.update { list -> list.map { if (it.id == job.id) it.copy(status = DownloadStatus.Cancelled) else it } }
                    throw e
                } catch (t: Throwable) {
                    transferDurations.remove(job.id)
                    job.provider?.let { provider ->
                        job.anime?.let { anime ->
                            performance.recordFailure(
                                seriesId = anime.id.toString(),
                                providerId = provider,
                                isNsfw = adultProviderLookup(anime.isAdult, anime.genres),
                                resolutionMs = (System.nanoTime() - startedAt) / 1_000_000L,
                            )
                        }
                    }
                    _jobs.update { list ->
                        list.map {
                            if (it.id == job.id) it.copy(
                                status = DownloadStatus.Failed,
                                error = t.message?.takeIf(String::isNotBlank) ?: "The video download failed.",
                            ) else it
                        }
                    }
                }
            }
        }
        handles[job.id] = handle
    }

    // Sources are signed and expire, so every attempt resolves again instead of reusing the queued URL.
    private suspend fun download(job: DownloadJob): LocalEpisode {
        val resolve = job.resolve
        var exclusions = DownloadSourceExclusions()
        var source = resolve?.invoke(exclusions)
        if (source == null && (resolve != null || job.url.isBlank())) {
            error("No enabled downloadable video source was found for this episode. Check Settings > Servers.")
        }
        var attempt = 0
        while (true) {
            attempt++
            val url = source?.url ?: job.url
            val headers = source?.headers ?: job.headers
            try {
                var firstProgressAt = 0L
                var lastProgressAt = 0L
                val progress: (Long, Long?, Float?) -> Unit = { downloaded: Long, total: Long?, fraction: Float? ->
                    val now = System.nanoTime()
                    if (firstProgressAt == 0L) firstProgressAt = now
                    lastProgressAt = now
                    _jobs.update { list ->
                        list.map { current ->
                            if (current.id != job.id) current
                            else current.copy(
                                downloaded = downloaded,
                                total = total,
                                progressFraction = fraction ?: if (total != null && total > 0L) downloadProgressFraction(downloaded, total) else null,
                            )
                        }
                    }
                }
                val episode = if (runner != null) {
                    runner.run(job, url, headers, progress)
                } else {
                    val downloader = requireNotNull(repository) { "No download runner is configured." }
                    downloader.downloadDirect(
                        url = url,
                        animeTitle = job.title,
                        episode = job.episode,
                        audio = job.audio,
                        downloadRoot = job.downloadRoot,
                        headers = headers,
                        maxHeight = job.maxHeight,
                        onProgress = progress,
                    )
                }
                if (firstProgressAt > 0L && lastProgressAt > firstProgressAt) {
                    transferDurations[job.id] = (lastProgressAt - firstProgressAt) / 1_000_000L
                }
                return episode
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                val sourceFailure = failure.sourceException()
                val retryable = sourceFailure?.reason?.retryWithFreshSource == true
                if (source != null) ServerLog.warn("Download failed ${ServerLog.label(source)} attempt=$attempt reason=${sourceFailure?.reason ?: failure.javaClass.simpleName} http=${sourceFailure?.status ?: "n/a"} retryable=$retryable")
                if (resolve == null || attempt >= MAX_SOURCE_ATTEMPTS || !retryable) throw failure
                if (sourceFailure?.reason == SourceFailure.RateLimited) {
                    sourceFailure.retryAfterMillis?.takeIf { it > 0L }?.let { waitMillis ->
                        downloadLogger.info { "rate limited; waiting ${waitMillis}ms before resolving another source" }
                        delay(waitMillis)
                    }
                }
                exclusions = exclusions.copy(
                    urls = exclusions.urls + url,
                    servers = source?.let { exclusions.servers + downloadServerIdentity(it) } ?: exclusions.servers,
                )
                downloadLogger.warn {
                    "download source rejected; trying another source attempt=$attempt provider=${source?.provider ?: "unknown"} " +
                        "server=${source?.server ?: "unknown"} reason=${sourceFailure?.reason} http=${sourceFailure?.status ?: "n/a"} " +
                        "retryAfterMs=${sourceFailure?.retryAfterMillis ?: "n/a"}"
                }
                val fresh = resolve(exclusions) ?: throw IllegalStateException(
                    "The video source failed (${failure.message}) and no untried provider/server was available. Try another server or retry later.",
                    failure,
                )
                if (fresh.url in exclusions.urls || downloadServerIdentity(fresh) in exclusions.servers) {
                    throw IllegalStateException(
                        "The source resolver returned a provider/server that already failed. Try another server or retry later.",
                        failure,
                    )
                }
                source = fresh
                _jobs.update { list ->
                    list.map {
                        if (it.id == job.id) {
                            it.copy(
                                url = fresh.url,
                                headers = fresh.headers,
                                downloaded = 0L,
                                total = null,
                                progressFraction = null,
                            )
                        } else it
                    }
                }
            }
        }
    }

    fun cancel(id: String) {
        handles[id]?.cancel()
        _jobs.update { list ->
            list.map {
                if (it.id == id && (it.status == DownloadStatus.Queued || it.status == DownloadStatus.Running)) {
                    it.copy(status = DownloadStatus.Cancelled)
                } else it
            }
        }
    }

    fun retry(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        if (job.status != DownloadStatus.Failed && job.status != DownloadStatus.Cancelled) return
        synchronized(enqueueLock) {
            if (!retriesInFlight.add(id)) return
        }
        scope.launch {
            try {
                // The old coroutine may still be blocked in a socket read; wait for it to
                // observe cancellation before starting the next attempt, otherwise both
                // attempts write the same destination and the last status wins arbitrarily.
                handles[id]?.cancelAndJoin()
                synchronized(enqueueLock) {
                    handles.remove(id)
                    _jobs.update { list ->
                        list.map {
                            if (it.id == id) {
                                it.copy(
                                    status = DownloadStatus.Queued,
                                    downloaded = 0L,
                                    total = null,
                                    progressFraction = null,
                                    error = null,
                                )
                            } else {
                                it
                            }
                        }
                    }
                }
                val fresh = _jobs.value.firstOrNull { it.id == id } ?: return@launch
                launchJob(fresh)
            } finally {
                synchronized(enqueueLock) { retriesInFlight.remove(id) }
            }
        }
    }

    fun remove(id: String) {
        cancel(id)
        _jobs.update { list -> list.filter { it.id != id } }
        handles.remove(id)
    }

    fun clearFinished() {
        _jobs.update { list -> list.filter { it.status != DownloadStatus.Done && it.status != DownloadStatus.Failed && it.status != DownloadStatus.Cancelled } }
    }

    private companion object {
        const val MAX_SOURCE_ATTEMPTS = 4
    }
}
