package me.enivzoy.anilife.app.data

import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SmartProviderSelectorTest {
    private fun source(provider: String) = AnimeVideoSource(
        provider = provider,
        server = "server",
        audio = "sub",
        format = "hls",
        quality = "1080p",
        url = "https://cdn.example/$provider.m3u8",
        headers = emptyMap(),
    )

    @Test
    fun probesAtMostFourProvidersAtOnceAndEmitsTheFirstSuccess() = runBlocking {
        val root = Files.createTempDirectory("AniLife-selector-parallel")
        try {
            val store = SeriesProviderPerformanceStore(root.resolve("performance.properties").toFile())
            val selector = SmartProviderSelector(store, maxParallel = 4, probeTimeoutMs = 2_000L)
            val running = AtomicInteger()
            val peak = AtomicInteger()
            val emitted = AtomicBoolean()
            val called = Collections.synchronizedList(mutableListOf<String>())

            val result = selector.select(
                seriesId = "1",
                providers = listOf("a", "b", "c", "d", "e", "f"),
                isNsfw = false,
                mode = ProviderSelectionMode.PLAYBACK,
                onSource = { emitted.set(true) },
            ) { provider ->
                called += provider
                val current = running.incrementAndGet()
                peak.updateAndGet { maxOf(it, current) }
                try {
                    delay(if (provider == "a") 10L else 100L)
                    listOf(source(provider))
                } finally {
                    running.decrementAndGet()
                }
            }

            delay(200L)
            assertEquals(4, called.size)
            assertTrue(peak.get() <= 4)
            assertTrue(emitted.get())
            assertTrue(result.isNotEmpty())
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun sfwLookupNeverCallsAnAdultProvider() = runBlocking {
        val root = Files.createTempDirectory("AniLife-selector-sfw")
        try {
            val store = SeriesProviderPerformanceStore(root.resolve("performance.properties").toFile())
            val selector = SmartProviderSelector(store, maxParallel = 1)
            val called = mutableListOf<String>()

            selector.select(
                seriesId = "1",
                providers = listOf("hanime", "safe"),
                isNsfw = false,
                mode = ProviderSelectionMode.PLAYBACK,
            ) { provider ->
                called += provider
                listOf(source(provider))
            }

            assertEquals(listOf("safe"), called)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun parserCarriesAdultMetadata() {
        val parsed = ProviderServerParser.parse(
            mapOf(
                "name" to "server",
                "adult" to true,
                "streams" to listOf(mapOf("url" to "https://cdn.example/a.m3u8", "quality" to "1080p")),
            ),
            providerName = "safe",
            requestedDub = false,
        )
        assertTrue(parsed.single().isAdult)
    }

    @Test
    fun sfwLookupRejectsAnAdultStreamFromAStandardProvider() = runBlocking {
        val root = Files.createTempDirectory("AniLife-selector-adult-stream")
        try {
            val store = SeriesProviderPerformanceStore(root.resolve("performance.properties").toFile())
            val selector = SmartProviderSelector(store, maxParallel = 1)

            val result = selector.select(
                seriesId = "1",
                providers = listOf("safe"),
                isNsfw = false,
                mode = ProviderSelectionMode.PLAYBACK,
            ) { provider -> listOf(source(provider).copy(isAdult = true)) }

            assertTrue(result.isEmpty())
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun nsfwLookupStartsWithTheAdultProvider() = runBlocking {
        val root = Files.createTempDirectory("AniLife-selector-nsfw")
        try {
            val store = SeriesProviderPerformanceStore(root.resolve("performance.properties").toFile())
            val selector = SmartProviderSelector(store, maxParallel = 1)
            val called = mutableListOf<String>()

            selector.select(
                seriesId = "1",
                providers = listOf("safe", "hanime"),
                isNsfw = true,
                mode = ProviderSelectionMode.PLAYBACK,
            ) { provider ->
                called += provider
                listOf(source(provider))
            }

            assertEquals("hanime", called.first())
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun knownWinnersLeadTheNextBatchWithTwoChallengers() = runBlocking {
        val root = Files.createTempDirectory("AniLife-selector-preferred")
        try {
            val store = SeriesProviderPerformanceStore(root.resolve("performance.properties").toFile())
            store.recordSuccess("1", "p1", false, 50L)
            store.recordSuccess("1", "p2", false, 60L)
            val selector = SmartProviderSelector(store, maxParallel = 4)
            val called = Collections.synchronizedList(mutableListOf<String>())

            selector.select(
                seriesId = "1",
                providers = listOf("p1", "p2", "p3", "p4", "p5", "p6"),
                isNsfw = false,
                mode = ProviderSelectionMode.PLAYBACK,
            ) { provider ->
                called += provider
                delay(10L)
                listOf(source(provider))
            }

            assertEquals(4, called.size)
            assertTrue(called.containsAll(listOf("p1", "p2")))
            assertEquals(4, called.distinct().size)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}