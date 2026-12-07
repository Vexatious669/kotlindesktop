package me.enivzoy.anilife.app.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.enivzoy.anilife.core.model.AnimeCard

class TrackingAccountTest {
    @Test
    fun autoFollowsTheOnlyLinkedProvider() {
        assertEquals(
            AccountService.MY_ANIME_LIST,
            resolveTrackingProvider(null, setOf(AccountService.MY_ANIME_LIST)),
        )
        assertEquals(
            AccountService.ANI_LIST,
            resolveTrackingProvider(null, setOf(AccountService.ANI_LIST)),
        )
        assertNull(resolveTrackingProvider(null, emptySet()))
    }

    @Test
    fun anExplicitSelectionWinsOnlyWhileThatProviderIsLinked() {
        val both = setOf(AccountService.ANI_LIST, AccountService.MY_ANIME_LIST)
        assertEquals(AccountService.MY_ANIME_LIST, resolveTrackingProvider(AccountService.MY_ANIME_LIST, both))
        assertEquals(AccountService.ANI_LIST, resolveTrackingProvider(AccountService.ANI_LIST, both))
        assertEquals(
            AccountService.ANI_LIST,
            resolveTrackingProvider(AccountService.MY_ANIME_LIST, setOf(AccountService.ANI_LIST)),
        )
    }

    @Test
    fun bothLinkedWithoutAChoiceKeepsTheAniListDefault() {
        assertEquals(
            AccountService.ANI_LIST,
            resolveTrackingProvider(null, setOf(AccountService.ANI_LIST, AccountService.MY_ANIME_LIST)),
        )
    }

    @Test
    fun providerSettingRoundTrips() {
        assertEquals(AccountService.ANI_LIST, trackingProviderFromSetting("ANI_LIST"))
        assertEquals(AccountService.MY_ANIME_LIST, trackingProviderFromSetting("MY_ANIME_LIST"))
        assertNull(trackingProviderFromSetting("AUTO"))
        assertNull(trackingProviderFromSetting("nonsense"))
        assertEquals("MY_ANIME_LIST", trackingSettingFor(AccountService.MY_ANIME_LIST))
        assertEquals("AUTO", trackingSettingFor(null))
    }

    @Test
    fun malStatusesUseTheSharedEnumAndKeepRewatches() {
        assertEquals(AniListListStatus.CURRENT, malTrackingStatus(status("watching")))
        assertEquals(AniListListStatus.COMPLETED, malTrackingStatus(status("completed")))
        assertEquals(AniListListStatus.PLANNING, malTrackingStatus(status("plan_to_watch")))
        assertEquals(AniListListStatus.PAUSED, malTrackingStatus(status("on_hold")))
        assertEquals(AniListListStatus.DROPPED, malTrackingStatus(status("dropped")))
        assertEquals(AniListListStatus.REPEATING, malTrackingStatus(status("completed", rewatching = true)))
    }

    @Test
    fun malEntriesMatchByMalIdAndNeverTreatItAsAnAniListId() {
        val entry = TrackingEntry(
            provider = AccountService.MY_ANIME_LIST,
            entryId = 21,
            anime = AnimeCard(id = 0L, title = "One Piece", malId = 21),
            status = AniListListStatus.CURRENT,
            progress = 1050,
            score = 9.0,
            updatedAt = 0L,
        )
        assertTrue(entry.matches(AnimeCard(id = 16498, title = "One Piece", malId = 21)))
        assertFalse(entry.matches(AnimeCard(id = 21, title = "Wrong title")))
        assertEquals(21L, entry.malId)
        assertNull(entry.anilistId)

        val resolved = entry.copy(anime = AnimeCard(id = 16498, title = "One Piece", malId = 21))
        assertTrue(resolved.matches(AnimeCard(id = 16498, title = "One Piece", malId = null)))
        assertEquals(16498L, resolved.anilistId)
    }

    @Test
    fun malProfileUsesRealStatisticsInsteadOfInventingWatchTime() {
        val profile = MyAnimeListProfile(
            user = MyAnimeListUser(7, "alice", "https://cdn/avatar.jpg", "2017-09-11T15:27:46+00:00"),
            statistics = MalAnimeStatistics(
                items = 42,
                watching = 3,
                completed = 20,
                onHold = 5,
                dropped = 4,
                planToWatch = 10,
                daysWatched = 12.5,
                meanScore = 7.8,
            ),
        )
        val list = listOf(
            status("watching", score = 8, watched = 12, episodes = 24, updatedAt = 200L),
            status("completed", score = 9, watched = 12, episodes = 12, updatedAt = 100L),
        )
        val cards = mapOf(21L to AnimeCard(id = 16498, title = "One Piece", malId = 21))
        val tracking = malTrackingProfile(profile, list, cards)

        assertEquals(AccountService.MY_ANIME_LIST, tracking.identity.provider)
        assertEquals("MyAnimeList", tracking.identity.provider.label)
        assertEquals("alice", tracking.identity.name)
        assertEquals(42, tracking.animeCount)
        assertEquals(300, tracking.watchHours)
        assertEquals(7.8, tracking.meanScore)
        assertEquals(3, tracking.statuses[AniListListStatus.CURRENT])
        assertEquals(10, tracking.statuses[AniListListStatus.PLANNING])
        assertEquals(1, tracking.watching.size)
        assertEquals(16498L, tracking.watching.single().anime.id)
        assertEquals(12, tracking.watching.single().watchedEpisodes)
        assertEquals(24, tracking.watching.single().totalEpisodes)
        assertEquals(0.5f, tracking.watching.single().progress)
    }

    @Test
    fun malProfileWithoutStatisticsLeavesWatchTimeUnavailable() {
        val profile = MyAnimeListProfile(
            user = MyAnimeListUser(7, "alice", null, null),
            statistics = null,
        )
        val list = listOf(
            status("watching", score = 8, watched = 5, episodes = 12, updatedAt = 100L),
            status("completed", score = 6, watched = 12, episodes = 12, updatedAt = 50L),
        )
        val tracking = malTrackingProfile(profile, list, emptyMap())
        assertNull(tracking.watchHours)
        assertEquals(2, tracking.animeCount)
        assertEquals(7.0, tracking.meanScore)
        assertEquals(1, tracking.statuses[AniListListStatus.CURRENT])
        assertEquals(1, tracking.statuses[AniListListStatus.COMPLETED])
        assertEquals(0L, tracking.watching.single().anime.id)
    }

    @Test
    fun malWatchingWithUnknownTotalKeepsExistingFallback() {
        val profile = MyAnimeListProfile(user = MyAnimeListUser(7, "alice", null, null), statistics = null)
        val item = malTrackingProfile(profile, listOf(status("watching", watched = 5)), emptyMap()).watching.single()
        assertEquals(5, item.watchedEpisodes)
        assertEquals(6, item.totalEpisodes)
        assertEquals(5f / 6f, item.progress)
    }

    @Test
    fun settingsPersistTheProviderSelection() {
        val root = Files.createTempDirectory("anilife-tracking-settings")
        try {
            val file = root.resolve("settings.properties").toFile()
            AppSettingsStore(file).update {
                it.copy(trackingProvider = "MY_ANIME_LIST")
            }
            val restored = AppSettingsStore(file).settings.value
            assertEquals("MY_ANIME_LIST", restored.trackingProvider)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun status(
        value: String,
        rewatching: Boolean = false,
        score: Int = 0,
        watched: Int = 0,
        episodes: Int? = null,
        updatedAt: Long = 0L,
    ) = MyAnimeListEntry(
        id = 21,
        title = "One Piece",
        status = value,
        watched = watched,
        score = score,
        episodes = episodes,
        rewatching = rewatching,
        updatedAt = updatedAt,
    )
}