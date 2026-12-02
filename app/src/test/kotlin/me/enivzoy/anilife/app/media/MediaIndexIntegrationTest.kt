package me.enivzoy.anilife.app.media

import kotlinx.coroutines.runBlocking
import me.enivzoy.anilife.app.data.AniListRepository
import me.enivzoy.anilife.app.data.LocalLibraryStore
import me.enivzoy.anilife.core.model.AnimeCard
import me.enivzoy.anilife.core.model.HomeCategory
import me.enivzoy.anilife.core.net.AniListClient
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Exercises the seam the app actually calls: AniListRepository with a Media Index and an
 * unreachable live provider. The account-free calls below must still answer from the index.
 */
class MediaIndexIntegrationTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `index answers when the live provider is unreachable`() = runBlocking {
        val fixture = MediaIndexFixture.build(temp.resolve("index"))
        val index = MediaIndexRepository(
            transport = fixture.transport(),
            cache = fixture.cache(),
            clock = { 1_800_000_000_000L },
        )
        index.refresh()

        val repository = AniListRepository(
            client = AniListClient(endpoint = "http://127.0.0.1:1"),
            mediaIndex = index,
            library = LocalLibraryStore(temp.resolve("library.properties").toFile()),
        )

        val detail = repository.detail(1)
        assertEquals(1, detail.id)
        assertEquals(1, detail.malId)
        assertEquals("Synopsis for Cowboy Bebop.", detail.description)
        assertEquals(1, detail.relations.size)
        assertEquals(1, detail.recommendations.size)
        assertEquals(0, detail.characters.size)

        val search = repository.search("cow")
        assertEquals(listOf(1L, 2L), search.results.map { it.id })

        // A filtered result is an answer, not a failure: the live provider must not be asked to
        // second-guess the index's conservative visibility.
        assertTrue(repository.search("adult").results.isEmpty())
        assertFailsWith<me.enivzoy.anilife.core.net.AniListException> { repository.detail(3) }

        val lookup = repository.lookupCards(listOf(1), failFast = true)
        assertEquals(listOf(1L), lookup.cards.map { it.id })
        assertEquals(0, lookup.failedBatches)

        val malLookup = repository.lookupCards(listOf(2), byMalId = true, failFast = true)
        assertEquals(2L, malLookup.cards.single().id)
        assertEquals(2L, malLookup.cards.single().malId)

        val category = repository.homeCategory(HomeCategory.POPULAR, 1, 0L)
        assertEquals(listOf(1L, 2L, 4L), category.cards.map { it.id })
        assertEquals(false, category.hasMore)

        val titles = repository.episodeTitles(AnimeCard(id = 1, title = "Cowboy Bebop", malId = 1), listOf(1.0, 2.0))
        assertEquals("Asteroid Blues", titles[1.0])

        val schedule = repository.schedule(1_796_500_000L, 1_796_500_100L)
        assertEquals(listOf(1L), schedule.map { it.anime.id })
        assertNotNull(schedule.single().anime.cover)
        Unit
    }
}