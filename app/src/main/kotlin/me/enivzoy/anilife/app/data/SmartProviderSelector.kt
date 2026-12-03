package me.enivzoy.anilife.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

enum class ProviderSelectionMode { PLAYBACK, DOWNLOAD }

internal data class ProviderOutcome(
    val provider: String,
    val elapsedMs: Long,
    val sources: List<AnimeVideoSource>,
    val failure: Throwable? = null,
)

internal class SmartProviderSelector(
    private val performance: SeriesProviderPerformanceStore = SeriesProviderPerformanceStoreInstance,
    private val maxParallel: Int = 4,
    private val probeTimeoutMs: Long = 15_000L,
) {
    private val limit = maxParallel.coerceAtLeast(1)
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun select(
        seriesId: String,
        providers: List<String>,
        isNsfw: Boolean,
        mode: ProviderSelectionMode,
        onProgress: (attempt: Int, total: Int) -> Unit = { _, _ -> },
        onSource: (AnimeVideoSource) -> Unit = {},
        resolve: suspend (String) -> List<AnimeVideoSource>,
    ): List<AnimeVideoSource> = coroutineScope {
        val routed = providers
            .distinctBy { it.lowercase() }
            .filter { isNsfw || !isNsfwProviderName(it) }
        if (routed.isEmpty()) return@coroutineScope emptyList()

        val now = System.currentTimeMillis()
        val healthy = routed.filterNot { performance.coolingDown(seriesId, it, now) }
        val eligible = healthy.ifEmpty { routed }
        val ranked = if (isNsfw) {
            eligible.sortedWith(
                compareByDescending<String> { isNsfwProviderName(it) }
                    .thenBy { priorityIndex(providers, it) },
            )
        } else {
            eligible
        }

        val preferred = performance.preferredProviders(
            seriesId = seriesId,
            providers = ranked,
            forDownload = mode == ProviderSelectionMode.DOWNLOAD,
        )
        val remaining = ranked.filterNot { candidate -> preferred.any { it.equals(candidate, ignoreCase = true) } }
        val firstBatch = if (preferred.isEmpty()) {
            ranked.take(limit)
        } else {
            val challengers = if (isNsfw) {
                remaining.filter { isNsfwProviderName(it) } + remaining.filterNot { isNsfwProviderName(it) }
            } else {
                remaining.shuffled()
            }
            (preferred + challengers).distinctBy { it.lowercase() }.take(limit)
        }

        val collected = mutableListOf<AnimeVideoSource>()
        var successes = 0
        var emitted = false
        var tested = firstBatch
        var offset = 0
        val semaphore = Semaphore(limit)
        while (tested.isNotEmpty() && successes < 2) {
            val outcomes = launchBatch(tested, semaphore, seriesId, isNsfw, resolve)
            var received = 0
            while (received < tested.size && successes < 2) {
                val outcome = outcomes.receive()
                received++
                val accepted = outcome.sources.filter {
                    isNsfw || (!isNsfwProviderName(it.provider) && !it.isAdult)
                }
                if (outcome.failure == null && accepted.isNotEmpty()) {
                    successes++
                    collected += accepted
                    if (!emitted) {
                        emitted = true
                        accepted.firstOrNull()?.let(onSource)
                    }
                }
                onProgress(received, tested.size)
            }
            if (successes >= 2) break
            if (preferred.isNotEmpty() && successes > 0) break
            offset += tested.size
            tested = ranked.drop(offset).take(limit)
        }
        mergeVideoSources(collected)
    }

    private fun launchBatch(
        batch: List<String>,
        semaphore: Semaphore,
        seriesId: String,
        isNsfw: Boolean,
        resolve: suspend (String) -> List<AnimeVideoSource>,
    ): ReceiveChannel<ProviderOutcome> {
        val channel = Channel<ProviderOutcome>(Channel.UNLIMITED)
        batch.forEach { provider ->
            background.launch {
                semaphore.withPermit {
                    val started = System.nanoTime()
                    val outcome = try {
                        val sources = withTimeoutOrNull(probeTimeoutMs) { resolve(provider) }.orEmpty()
                        val elapsed = (System.nanoTime() - started) / 1_000_000L
                        if (elapsed > probeTimeoutMs) {
                            ProviderOutcome(provider, elapsed, emptyList(), IllegalStateException("provider exceeded probe timeout"))
                        } else {
                            ProviderOutcome(provider, elapsed, sources)
                        }
                    } catch (cancelled: CancellationException) {
                        ProviderOutcome(provider, (System.nanoTime() - started) / 1_000_000L, emptyList(), cancelled)
                    } catch (failure: Throwable) {
                        ProviderOutcome(provider, (System.nanoTime() - started) / 1_000_000L, emptyList(), failure)
                    }
                    val accepted = outcome.sources.filter {
                        isNsfw || (!isNsfwProviderName(it.provider) && !it.isAdult)
                    }
                    if (outcome.failure == null && accepted.isNotEmpty()) {
                        performance.recordSuccess(
                            seriesId = seriesId,
                            providerId = outcome.provider,
                            isNsfw = isNsfwProviderName(outcome.provider),
                            resolutionMs = outcome.elapsedMs,
                        )
                    } else {
                        performance.recordFailure(
                            seriesId = seriesId,
                            providerId = outcome.provider,
                            isNsfw = isNsfwProviderName(outcome.provider),
                            resolutionMs = outcome.elapsedMs,
                        )
                    }
                    channel.send(outcome)
                }
            }
        }
        return channel
    }

    private fun priorityIndex(order: List<String>, provider: String): Int =
        order.indexOfFirst { it.equals(provider, ignoreCase = true) }.let { if (it < 0) Int.MAX_VALUE else it }
}