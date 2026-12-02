package me.enivzoy.anilife.app.data

import me.enivzoy.anilife.core.model.AnimeCard
import me.enivzoy.anilife.core.model.AnimeDetail
import me.enivzoy.anilife.core.model.Home
import me.enivzoy.anilife.core.model.SearchPage
import me.enivzoy.anilife.core.net.AniListClient
import me.enivzoy.anilife.core.net.AniListException
import me.enivzoy.anilife.core.net.MAX_LOOKUP_BATCH
import me.enivzoy.anilife.app.media.MediaIndexHiddenException
import me.enivzoy.anilife.app.media.MediaIndexRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

 



/** Titles found by a bulk lookup, and how many batches could not be fetched at all. */
data class CardLookup(val cards: List<AnimeCard>, val failedBatches: Int)

class AniListRepository(
    private val client: AniListClient = AniListClient(cache = FileResponseCache()),
    titleLanguage: String = "english",
    private val videoProviders: AnimeVideoProviders = AnimeVideoProviders(),
    val library: LocalLibraryStore = LocalLibraryStore(),
    private val mediaIndex: MediaIndexRepository? = null,
) {
    private val homeMutex = Mutex()
    private val homeSnapshot = HomeSnapshotStore()
    private val downloads = LocalDownloadsStore()

    val libraryEntries: StateFlow<List<AnimeCard>> = library.entries
    val localEpisodes: StateFlow<List<LocalEpisode>> = downloads.entries

    @Volatile
    private var titleLanguage = titleLanguage

    @Volatile
    private var onlyAdult = false

    @Volatile
    private var strictRequested = false

    private val homeModeLock = Any()
    private var homeModeGeneration = 0L

    fun setContentFilter(disco: Boolean, strict: Boolean) = synchronized(homeModeLock) {
        strictRequested = strict
        val hideEcchi = strict && !disco
        if (onlyAdult == disco && client.strictFilter == hideEcchi) return@synchronized
        onlyAdult = disco
        client.strictFilter = hideEcchi
        homeModeGeneration++
        homeCache = null
    }

    fun setOnlyAdult(enabled: Boolean) = setContentFilter(enabled, strictRequested)

    @Volatile
    private var homeCache: Home? = homeSnapshot.read()?.withTitlePreference(titleLanguage)

    init {
        client.titleLanguage = titleLanguage
    }

    fun setTitleLanguage(language: String) {
        if (titleLanguage == language) return
        titleLanguage = language
        client.titleLanguage = language
        homeCache = homeCache?.withTitlePreference(language)
        library.setTitleLanguage(language)
        downloads.setTitleLanguage(language)
    }

    fun setPreferEnglishTitles(preferEnglish: Boolean) = setTitleLanguage(if (preferEnglish) "english" else "romaji")

    fun cachedHome(): Home? = homeCache

    suspend fun home(force: Boolean = false): Home {
        if (!force) homeCache?.let { return it }
        return homeMutex.withLock {
            if (!force) homeCache?.let { return@withLock it }
            val (adult, generation) = synchronized(homeModeLock) { onlyAdult to homeModeGeneration }
            val result = mediaIndex?.let { index ->
                try {
                    if (force) index.refresh(force = true)
                    index.home(adult, client.strictFilter, titleLanguage).takeIf { it.hasRows() }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    System.err.println("Media Index home unavailable; using AniList: ${failure.message}")
                    null
                }
            } ?: client.home(showAdult = adult)
            result.also { home ->
                synchronized(homeModeLock) {
                    if (homeModeGeneration == generation) homeCache = home
                }
                if (!adult) withContext(Dispatchers.IO) { homeSnapshot.write(home) }
            }
        }
    }

    suspend fun search(query: String, genre: String? = null, page: Int = 1): SearchPage {
        val indexed = mediaIndex?.let { index ->
            try {
                index.search(
                    query = query,
                    genre = genre,
                    page = page,
                    showAdult = onlyAdult,
                    strict = client.strictFilter,
                    titleLanguage = titleLanguage,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                System.err.println("Media Index search unavailable; using AniList: ${failure.message}")
                null
            }
        }
        if (indexed != null && (indexed.results.isNotEmpty() || !onlyAdult)) return indexed
        return client.search(query = query, genre = genre, page = page, showAdult = onlyAdult)
    }

    internal suspend fun searchNormal(query: String): SearchPage = client.search(query = query, showAdult = false)

    suspend fun homeCategory(category: me.enivzoy.anilife.core.model.HomeCategory, page: Int, airedBefore: Long, seedId: Long? = null): me.enivzoy.anilife.core.model.HomeRowPage {
        val indexed = mediaIndex?.let { index ->
            try {
                index.homeCategory(
                    category = category,
                    page = page,
                    airedBefore = airedBefore,
                    showAdult = onlyAdult,
                    strict = client.strictFilter,
                    titleLanguage = titleLanguage,
                    seedId = seedId,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                System.err.println("Media Index category unavailable; using AniList: ${failure.message}")
                null
            }
        }
        if (indexed != null && (indexed.cards.isNotEmpty() || !onlyAdult)) return indexed
        return client.homeCategory(category, page, airedBefore, showAdult = onlyAdult, seedId = seedId)
    }

    suspend fun detail(id: Long): AnimeDetail {
        val indexed = mediaIndex?.let { index ->
            try {
                index.detail(
                    anilistId = id,
                    showAdult = onlyAdult,
                    strict = client.strictFilter,
                    titleLanguage = titleLanguage,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (hidden: MediaIndexHiddenException) {
                throw AniListException(hidden.message ?: "This title is hidden.")
            } catch (failure: Exception) {
                System.err.println("Media Index detail unavailable; using AniList: ${failure.message}")
                null
            }
        }
        val detail = if (indexed != null) {
            // Media Index has no characters or live airing data. Enrich from AniList when it is
            // reachable, but keep the verified static record as the source of the rest.
            val live = withTimeoutOrNull(6_000) {
                try {
                    client.detail(id)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            mergeIndexDetail(indexed, live)
        } else {
            client.detail(id)
        }
        val hideEcchi = client.strictFilter
        val blocked = detail.genres.any { it.equals("Ecchi", ignoreCase = true) }
        if (!onlyAdult && detail.isAdult) {
            throw AniListException("This title is hidden in normal mode.")
        }
        if (!onlyAdult && hideEcchi && blocked) {
            throw AniListException("This title is blocked by the Strict Filter.")
        }
        fun AnimeCard.visible(): Boolean =
            if (onlyAdult) isAdult else !isAdult && !(hideEcchi && genres.any { it.equals("Ecchi", ignoreCase = true) })
        return detail.copy(
            relations = detail.relations.filter { it.anime.visible() },
            recommendations = detail.recommendations.filter { it.visible() },
        )
    }

    suspend fun schedule(): List<me.enivzoy.anilife.core.model.AiringEntry> {
        val now = System.currentTimeMillis() / 1000
        return try {
            client.schedule(days = 7, since = now - 2 * 86_400L)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val fallback = mediaIndex?.let { index ->
                try {
                    index.schedule(
                        from = now - 2 * 86_400L,
                        until = now + 7 * 86_400L,
                        showAdult = onlyAdult,
                        strict = client.strictFilter,
                        titleLanguage = titleLanguage,
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (indexFailure: Exception) {
                    System.err.println("Media Index schedule unavailable: ${indexFailure.message}")
                    emptyList()
                }
            }.orEmpty()
            if (fallback.isNotEmpty()) fallback else throw failure
        }
    }

    private fun mergeIndexDetail(index: AnimeDetail, live: AnimeDetail?): AnimeDetail {
        if (live == null) return index
        return index.copy(
            malId = index.malId ?: live.malId,
            synonyms = index.synonyms.ifEmpty { live.synonyms },
            description = index.description ?: live.description,
            duration = index.duration ?: live.duration,
            source = index.source ?: live.source,
            studios = index.studios.ifEmpty { live.studios },
            startDate = index.startDate ?: live.startDate,
            endDate = index.endDate ?: live.endDate,
            trailer = index.trailer ?: live.trailer,
            relations = index.relations.ifEmpty { live.relations },
            recommendations = index.recommendations.ifEmpty { live.recommendations },
            characters = live.characters,
            tags = index.tags.ifEmpty { live.tags },
            logo = index.logo ?: live.logo,
            cover = index.cover ?: live.cover,
            color = index.color ?: live.color,
            banner = index.banner ?: live.banner,
            format = index.format ?: live.format,
            status = index.status ?: live.status,
            episodes = index.episodes ?: live.episodes,
            score = index.score ?: live.score,
            year = index.year ?: live.year,
            season = index.season ?: live.season,
            genres = index.genres.ifEmpty { live.genres },
            nextAiring = live.nextAiring ?: index.nextAiring,
            isAdult = index.isAdult || live.isAdult,
        )
    }

    private fun Home.hasRows(): Boolean =
        trending.isNotEmpty() || seasonal.isNotEmpty() || popular.isNotEmpty() ||
            topRated.isNotEmpty() || upcoming.isNotEmpty() || newest.isNotEmpty() || movies.isNotEmpty()

    suspend fun schedule(from: Long, until: Long): List<me.enivzoy.anilife.core.model.AiringEntry> =
        try {
            client.scheduleRange(from, until, showAdult = onlyAdult)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val fallback = mediaIndex?.let { index ->
                try {
                    index.schedule(
                        from = from,
                        until = until,
                        showAdult = onlyAdult,
                        strict = client.strictFilter,
                        titleLanguage = titleLanguage,
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (indexFailure: Exception) {
                    System.err.println("Media Index schedule unavailable: ${indexFailure.message}")
                    emptyList()
                }
            }.orEmpty()
            if (fallback.isNotEmpty()) fallback else throw failure
        }

    /** What has aired in the last [hours], used to announce new episodes of library titles. */
    suspend fun recentlyAired(hours: Int): List<me.enivzoy.anilife.core.model.AiringEntry> {
        val now = System.currentTimeMillis() / 1000
        return try {
            client.schedule(days = 1, since = now - hours * 3600L)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val fallback = mediaIndex?.let { index ->
                try {
                    index.schedule(
                        from = now - hours * 3600L,
                        until = now,
                        showAdult = onlyAdult,
                        strict = client.strictFilter,
                        titleLanguage = titleLanguage,
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (indexFailure: Exception) {
                    System.err.println("Media Index recent schedule unavailable: ${indexFailure.message}")
                    emptyList()
                }
            }.orEmpty()
            if (fallback.isNotEmpty()) fallback else throw failure
        }
    }

    suspend fun random(): AnimeCard? = client.random(showAdult = onlyAdult)

    suspend fun discoverDownloadedMedia(root: java.nio.file.Path): Int = withContext(Dispatchers.IO) {
        val discovered = LocalDownloadDiscovery.scan(root)
        downloads.addMissing(discovered)
        discovered.size
    }

    suspend fun detectLocalMedia(root: java.nio.file.Path, audio: String, onProgress: (String, String) -> Unit = { _, _ -> }): AutoDetectResult {
        val result = MediaAutoDetector.scan(root, audio, { query -> search(query).results }, onProgress)
        return result.copy(
            folders = result.folders.map { folder ->
                val anime = folder.matches.firstOrNull()
                val titles = anime?.let { episodeTitles(it, folder.episodes.map(LocalEpisode::episode)) }.orEmpty()
                folder.copy(episodes = folder.episodes.map { episode ->
                    episode.copy(episodeTitle = titles[episode.episode])
                })
            },
        )
    }

    suspend fun episodeTitles(anime: AnimeCard, episodes: Collection<Double>): Map<Double, String> {
        val wholeNumbers = episodes.filter { it > 0 && it % 1.0 == 0.0 }.map(Double::toInt)
        if (wholeNumbers.isEmpty()) return emptyMap()
        val titles = mutableMapOf<Int, String>()
        mediaIndex?.let { index ->
            try {
                titles += index.episodeTitles(anime.id).filterKeys { it in wholeNumbers }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                System.err.println("Media Index episode-title lookup failed; trying AniList: ${failure.message}")
            }
        }
        val missingFromIndex = wholeNumbers.filterNot(titles::containsKey)
        if (missingFromIndex.isNotEmpty()) {
            try {
                titles += client.episodeTitles(anime.id).filterKeys { it in missingFromIndex }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                System.err.println("AniList episode-title lookup failed; trying MyAnimeList: ${failure.message}")
            }
        }
        val malId = anime.malId
        val missing = wholeNumbers.filterNot(titles::containsKey)
        if (malId != null && missing.isNotEmpty()) {
            try {
                titles += videoProviders.episodeTitles(malId, missing.max()).filterKeys { it in missing }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                System.err.println("MyAnimeList episode-title lookup failed: ${failure.message}")
            }
        }
        return titles.mapKeys { it.key.toDouble() }
    }

    /**
     * Full details for many titles at once, by AniList id or by MyAnimeList id, 50 to a request.
     *
     * With [failFast] a batch that cannot be fetched throws and nothing is returned, so a caller
     * that must not half-finish (an import) can leave its data untouched. Without it the batch is
     * counted in [CardLookup.failedBatches] and the rest carry on, for callers that can fall back to
     * what they already know (a restore, which must still work offline).
     */
    suspend fun lookupCards(
        ids: Collection<Long>,
        byMalId: Boolean = false,
        failFast: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): CardLookup {
        val batches = ids.distinct().chunked(MAX_LOOKUP_BATCH)
        val found = mutableListOf<AnimeCard>()
        var failed = 0
        batches.forEachIndexed { index, batch ->
            onProgress(index, batches.size)
            try {
                found += withRateLimitRetry {
                    if (byMalId) client.cardsByMalIds(batch) else client.cardsByIds(batch)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val indexed = mediaIndex?.let { index ->
                    try {
                        if (byMalId) {
                            index.cardsByMalIdsUnfiltered(batch, titleLanguage)
                        } else {
                            index.cardsByIdsUnfiltered(batch, titleLanguage)
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (indexFailure: Exception) {
                        System.err.println("Media Index bulk lookup failed: ${indexFailure.message}")
                        null
                    }
                }
                if (!indexed.isNullOrEmpty() && (!failFast || indexed.size >= batch.size)) {
                    found += indexed
                } else {
                    if (failFast) throw failure
                    System.err.println("Bulk title lookup failed for ${batch.size} titles: ${failure.message}")
                    failed++
                }
            }
        }
        onProgress(batches.size, batches.size)
        return CardLookup(found, failed)
    }

    private suspend fun <T> withRateLimitRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (failure: AniListException) {
                // AniList allows about 90 requests a minute; a long list can brush against that.
                if (!failure.message.contains("rate limit", ignoreCase = true) || attempt >= 2) throw failure
                attempt++
                delay(30_000)
            }
        }
    }

    fun addToLibrary(anime: AnimeCard) = library.add(anime)

    fun addToLibrary(anime: List<AnimeCard>) = library.addAll(anime)

    fun removeFromLibrary(id: Long) = library.remove(id)

    fun addLocalEpisodes(episodes: List<LocalEpisode>) = downloads.addAll(episodes)

    suspend fun downloadDirect(
        url: String,
        animeTitle: String,
        episode: Double,
        audio: String,
        downloadRoot: java.nio.file.Path? = null,
        headers: Map<String, String> = emptyMap(),
        maxHeight: Int = Int.MAX_VALUE,
        onProgress: ((Long, Long?, Float?) -> Unit)? = null,
    ): LocalEpisode {
        val matchedAnime = try {
            search(animeTitle).results
                .maxByOrNull { MediaAutoDetector.matchScore(animeTitle, it) }
                ?.takeIf { MediaAutoDetector.matchScore(animeTitle, it) >= 0.55 }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            System.err.println("AniList title match for direct download failed: ${failure.message}")
            null
        }
        val episodeTitle = matchedAnime?.let { episodeTitles(it, listOf(episode))[episode] }
        return DirectMediaDownloader.download(
            url = url,
            animeTitle = matchedAnime?.title ?: animeTitle,
            episode = episode,
            audio = audio,
            downloadRoot = downloadRoot ?: DirectMediaDownloader.defaultDownloadDirectory(),
            anime = matchedAnime,
            episodeTitle = episodeTitle,
            headers = headers,
            maxHeight = maxHeight,
            onProgress = onProgress,
        ).also { downloads.addAll(listOf(it)) }
    }

    fun removeLocalEpisode(episode: LocalEpisode) = downloads.remove(episode)

    fun importPortableLibrary(json: java.nio.file.Path, media: java.nio.file.Path): PortableImportResult =
        PortableLibraryImporter.read(json, media).also { result ->
            require(!CaveDownloadArea.contains(media) && result.episodes.none { CaveDownloadArea.contains(it.path) } && result.anime.none { it.isAdult }) {
                "This library contains Cave content and cannot be imported into the main area."
            }
            addToLibrary(result.anime)
            addLocalEpisodes(result.episodes)
        }

    private fun Home.withTitlePreference(language: String) = copy(
        trending = trending.map { it.withTitlePreference(language) },
        seasonal = seasonal.map { it.withTitlePreference(language) },
        popular = popular.map { it.withTitlePreference(language) },
        topRated = topRated.map { it.withTitlePreference(language) },
        upcoming = upcoming.map { it.withTitlePreference(language) },
        newest = newest.map { it.withTitlePreference(language) },
        movies = movies.map { it.withTitlePreference(language) },
    )
}

