package me.enivzoy.anilife.app.media

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaIndexRepositoryTest {
    @TempDir
    lateinit var temp: Path

    private fun repository(
        fixture: MediaIndexFixture,
        transport: MediaIndexTransport = fixture.transport(),
        cache: MediaIndexCache = fixture.cache(),
        clock: () -> Long = { 1_800_000_000_000L },
    ): MediaIndexRepository = MediaIndexRepository(
        transport = transport,
        cache = cache,
        clock = clock,
        pointerTtlMillis = 10 * 60_000L,
    )

    @Test
    fun `refresh promotes a verified release and maps home rows`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        val status = repository.refresh()
        assertEquals(MediaIndexMode.LIVE, status.mode)
        assertEquals(MediaIndexFixture.RELEASE_ID, status.releaseId)
        assertEquals(4, status.mediaCount)

        val home = repository.home(showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(listOf(1L, 2L, 4L), home.trending.map { it.id })
        val bebop = home.trending.first { it.id == 1L }
        assertEquals("Cowboy Bebop", bebop.title)
        assertEquals("https://example.com/cover-1.jpg", bebop.cover)
        assertEquals("https://example.com/backdrop-1.jpg", bebop.banner)
        assertEquals(3, bebop.nextAiring?.episode)
        assertEquals(26, bebop.episodes)
        assertFalse(bebop.isAdult)

        val strict = repository.home(showAdult = false, strict = true, titleLanguage = "english")
        assertEquals(listOf(1L, 2L), strict.trending.map { it.id })

        val adult = repository.home(showAdult = true, strict = false, titleLanguage = "english")
        assertEquals(listOf(3L), adult.trending.map { it.id })
        assertTrue(adult.trending.single().isAdult)
    }

    @Test
    fun `detail maps static fields relations and recommendations`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val detail = assertNotNull(repository.detail(1, showAdult = false, strict = false, titleLanguage = "english"))
        assertEquals(1, detail.id)
        assertEquals(1, detail.malId)
        assertEquals("Synopsis for Cowboy Bebop.", detail.description)
        assertEquals(24, detail.duration)
        assertEquals(listOf("Sunrise"), detail.studios)
        assertEquals(listOf("Space"), detail.tags)
        assertEquals("https://example.com/banner-1.jpg", detail.banner)
        assertEquals("https://example.com/logo-1.png", detail.logo)
        assertEquals(1, detail.relations.size)
        assertEquals(2, detail.relations.single().anime.id)
        assertEquals("SEQUEL", detail.relations.single().kind)
        assertEquals(1, detail.recommendations.size)
        assertEquals(2, detail.recommendations.single().id)
        assertEquals(3, detail.nextAiring?.episode)

        assertFailsWith<MediaIndexException> {
            repository.detail(3, showAdult = false, strict = false, titleLanguage = "english")
        }
        val adult = assertNotNull(repository.detail(3, showAdult = true, strict = false, titleLanguage = "english"))
        assertTrue(adult.isAdult)
        assertNull(repository.detail(999, showAdult = false, strict = false, titleLanguage = "english"))
    }

    @Test
    fun `search ranks buckets and applies visibility and strict filters`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val cow = repository.search("cow", null, 1, showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(listOf(1L, 2L), cow.results.map { it.id })
        assertFalse(cow.hasNext)

        val hiddenAdult = repository.search("adult", null, 1, showAdult = false, strict = false, titleLanguage = "english")
        assertTrue(hiddenAdult.results.isEmpty())
        val shownAdult = repository.search("adult", null, 1, showAdult = true, strict = false, titleLanguage = "english")
        assertEquals(listOf(3L), shownAdult.results.map { it.id })

        val kana = repository.search("かな", null, 1, showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(listOf(4L), kana.results.map { it.id })
        val strictKana = repository.search("かな", null, 1, showAdult = false, strict = true, titleLanguage = "english")
        assertTrue(strictKana.results.isEmpty())

        val action = repository.search("", "Action", 1, showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(listOf(1L, 2L), action.results.map { it.id })
        assertFailsWith<MediaIndexException> {
            repository.search("cow", "Action", 1, showAdult = false, strict = false, titleLanguage = "english")
        }
        Unit
    }

    @Test
    fun `MAL ids resolve through the shard and keep the AniList id`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val cards = repository.cardsByMalIds(listOf(2), showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(1, cards.size)
        assertEquals(2, cards.single().id)
        assertEquals(2, cards.single().malId)

        assertEquals(mapOf(1500L to 5L), repository.malToAniListIds(listOf(1500)))
        assertTrue(
            repository.cardsByMalIds(listOf(1500), showAdult = false, strict = false, titleLanguage = "english")
                .isEmpty(),
        )
        assertEquals(
            listOf(1L, 2L),
            repository.cardsByIds(listOf(1, 2), showAdult = false, strict = false, titleLanguage = "english")
                .map { it.id },
        )
    }

    @Test
    fun `episode metadata is a consumer position and missing lists stay explicit`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val list = assertNotNull(repository.episodeList(1))
        assertEquals(listOf(1, 2), list.episodes.map { it.number })
        assertEquals("Asteroid Blues", repository.episodeTitles(1)[1])
        assertEquals("https://example.com/still-2.jpg", repository.episodeMetadata(1)[2]?.still)
        assertNull(repository.episodeList(2))
        assertTrue(repository.episodeMetadata(2).isEmpty())
    }

    @Test
    fun `offline schedule uses compact visibility`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val normal = repository.schedule(
            from = 1_796_500_000L,
            until = 1_796_500_100L,
            showAdult = false,
            strict = false,
            titleLanguage = "english",
        )
        assertEquals(listOf(1L), normal.map { it.anime.id })
        val adult = repository.schedule(
            from = 1_796_500_000L,
            until = 1_796_500_100L,
            showAdult = true,
            strict = false,
            titleLanguage = "english",
        )
        assertEquals(listOf(3L), adult.map { it.anime.id })
    }

    @Test
    fun `a verified release survives an offline restart`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val cache = fixture.cache()
        val online = repository(fixture, cache = cache)
        online.refresh()
        online.home(showAdult = false, strict = false, titleLanguage = "english")
        online.detail(1, showAdult = false, strict = false, titleLanguage = "english")
        online.episodeList(1)

        val offline = repository(
            fixture,
            transport = FailingTransport(),
            cache = cache,
        )
        assertEquals(MediaIndexMode.LOCAL, offline.status.value.mode)
        val home = offline.home(showAdult = false, strict = false, titleLanguage = "english")
        assertEquals(listOf(1L, 2L, 4L), home.trending.map { it.id })
        assertNotNull(offline.detail(1, showAdult = false, strict = false, titleLanguage = "english"))
        assertNotNull(offline.episodeList(1))
        assertEquals(MediaIndexMode.LOCAL, offline.status.value.mode)
    }

    @Test
    fun `a failed pointer keeps the previous release active`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()
        repository.home(showAdult = false, strict = false, titleLanguage = "english")

        val orphan = """
            {"schemaVersion":"1.1.0","contract":"anilife.media","releaseId":"rel-fedcba9876543210",
             "releaseManifest":"releases/rel-fedcba9876543210/manifest.json",
             "contentHash":"${MediaIndexFixture.CONTENT_HASH}","manifestSha256":"${"0".repeat(64)}",
             "generatedAt":"${MediaIndexFixture.GENERATED_AT}","publishedAt":"${MediaIndexFixture.GENERATED_AT}",
             "counts":{"media":4,"episodeLists":1,"episodes":2,"relations":1,"adult":1,"auxFiles":3}}
        """.trimIndent()
        Files.write(fixture.root.resolve("manifest.json"), orphan.toByteArray(Charsets.UTF_8))

        val status = repository.refresh(force = true)
        assertEquals(MediaIndexMode.INDEX, status.mode)
        assertEquals(MediaIndexFixture.RELEASE_ID, status.releaseId)
        assertEquals(listOf(1L, 2L, 4L), repository.home(false, false, "english").trending.map { it.id })
    }

    @Test
    fun `a tampered record is rejected without poisoning home`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val repository = repository(fixture)
        repository.refresh()

        val record = fixture.root.resolve(
            "releases/${MediaIndexFixture.RELEASE_ID}/${MediaIndexContract.mediaRecordPath("al-1")}",
        )
        Files.write(record, """{"tampered":true}""".toByteArray(Charsets.UTF_8))

        assertFailsWith<MediaIndexException> {
            repository.detail(1, showAdult = false, strict = false, titleLanguage = "english")
        }
        assertEquals(listOf(1L, 2L, 4L), repository.home(false, false, "english").trending.map { it.id })
    }

    @Test
    fun `a corrupted cache file is not trusted`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val cache = fixture.cache()
        val online = repository(fixture, cache = cache)
        online.refresh()
        online.detail(1, showAdult = false, strict = false, titleLanguage = "english")

        val cached = cache.cacheRoot().resolve(
            "releases/${MediaIndexFixture.RELEASE_ID}/${MediaIndexContract.mediaRecordPath("al-1")}",
        )
        Files.write(cached, """{"tampered":true}""".toByteArray(Charsets.UTF_8))

        val offline = repository(fixture, transport = FailingTransport(), cache = cache)
        assertFailsWith<MediaIndexException> {
            offline.detail(1, showAdult = false, strict = false, titleLanguage = "english")
        }
        Unit
    }

    private class FailingTransport : MediaIndexTransport {
        override suspend fun fetch(path: String, noCache: Boolean, maxBytes: Long): ByteArray =
            throw MediaIndexException("offline")
    }
}