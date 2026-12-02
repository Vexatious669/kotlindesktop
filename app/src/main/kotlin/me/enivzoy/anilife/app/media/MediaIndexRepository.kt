package me.enivzoy.anilife.app.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.enivzoy.anilife.core.model.AnimeCard
import me.enivzoy.anilife.core.model.AnimeDetail
import me.enivzoy.anilife.core.model.AiringEntry
import me.enivzoy.anilife.core.model.Home
import me.enivzoy.anilife.core.model.HomeCategory
import me.enivzoy.anilife.core.model.HomeRowPage
import me.enivzoy.anilife.core.model.SearchPage
import java.time.Instant
import java.time.ZoneOffset
import java.time.YearMonth
import java.util.concurrent.ConcurrentHashMap

/**
 * Read-only access to a verified Media Index v1 release.
 *
 * The mutable pointer is checked independently from immutable release files. A failed pointer,
 * manifest or record verification never clears the last usable release; callers can keep serving
 * it while the live provider is unavailable. UI code must call this repository, never the CDN.
 */
class MediaIndexRepository(
    private val transport: MediaIndexTransport = HttpMediaIndexTransport(),
    private val cache: MediaIndexCache = MediaIndexCache(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val pointerTtlMillis: Long = 10 * 60_000L,
) {
    private val refreshMutex = Mutex()

    @Volatile
    private var active: ActiveRelease? = loadCachedRelease()

    @Volatile
    private var lastPointerCheck: Long = 0L

    @Volatile
    private var lastError: String? = null

    private val mutableStatus = MutableStateFlow(initialStatus())
    val status: StateFlow<MediaIndexStatus> = mutableStatus.asStateFlow()

    /**
     * Fetch the pointer when it is stale and promote a new release only after the pointer,
     * release manifest, counts and paths agree. Any failure leaves the current release intact.
     */
    suspend fun refresh(force: Boolean = false): MediaIndexStatus {
        val current = active
        val now = clock()
        if (!force && current != null && now - lastPointerCheck in 0 until pointerTtlMillis) {
            return mutableStatus.value
        }
        return refreshMutex.withLock {
            val locked = active
            val lockedNow = clock()
            if (!force && locked != null && lockedNow - lastPointerCheck in 0 until pointerTtlMillis) {
                return@withLock mutableStatus.value
            }
            try {
                val pointerRaw = transport.fetch(
                    MediaIndexContract.POINTER_PATH,
                    noCache = true,
                    maxBytes = MAX_POINTER_BYTES,
                )
                val pointer = MediaIndexContract.validatePointer(MediaIndexJson.parsePointer(pointerRaw))
                if (locked != null &&
                    locked.pointer.releaseId == pointer.releaseId &&
                    locked.pointer.manifestSha256 == pointer.manifestSha256
                ) {
                    // The immutable release is already verified; only refresh the mutable pointer.
                    withContext(Dispatchers.IO) { cache.writePointer(pointerRaw) }
                    locked.fromDisk = false
                    lastPointerCheck = lockedNow
                    lastError = null
                    publish(MediaIndexMode.LIVE, locked)
                    return@withLock mutableStatus.value
                }

                val manifestRaw = transport.fetch(
                    pointer.releaseManifest,
                    noCache = false,
                    maxBytes = MAX_MANIFEST_BYTES,
                )
                val actualManifestHash = MediaIndexContract.sha256Hex(manifestRaw)
                if (actualManifestHash != pointer.manifestSha256) {
                    throw MediaIndexException(
                        "The release manifest hash does not match the pointer.",
                    )
                }
                val manifest = MediaIndexContract.validateRelease(
                    pointer,
                    MediaIndexJson.parseReleaseManifest(manifestRaw),
                )
                // Write the manifest first. The pointer is the commit marker.
                withContext(Dispatchers.IO) {
                    cache.writeReleaseManifest(pointer.releaseId, manifestRaw, pointer.manifestSha256)
                    cache.writePointer(pointerRaw)
                }
                val promoted = ActiveRelease(pointer = pointer, manifest = manifest, fromDisk = false)
                active = promoted
                lastPointerCheck = lockedNow
                lastError = null
                withContext(Dispatchers.IO) {
                    runCatching {
                        cache.pruneReleases(setOfNotNull(pointer.releaseId, locked?.pointer?.releaseId))
                    }
                }
                publish(MediaIndexMode.LIVE, promoted)
                mutableStatus.value
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastPointerCheck = lockedNow
                lastError = failure.message
                val fallback = active
                val mode = when {
                    fallback == null -> MediaIndexMode.UNAVAILABLE
                    fallback.fromDisk -> MediaIndexMode.LOCAL
                    else -> MediaIndexMode.INDEX
                }
                publish(mode, fallback)
                mutableStatus.value
            }
        }
    }

    suspend fun home(showAdult: Boolean, strict: Boolean, titleLanguage: String): Home {
        val release = requireRelease()
        val home = release.home() ?: throw MediaIndexException("The release has no home catalogue.")
        val backdrops = release.backdropMap()
        val airing = release.airingMap()
        fun row(key: String): List<AnimeCard> = (home.rows[key] ?: emptyList())
            .asSequence()
            .filter { it.allowedFor(showAdult, strict) }
            .map { row ->
                row.toAnimeCard(
                    titleLanguage = titleLanguage,
                    banner = backdrops[row.anilistId],
                    nextAiring = airing[row.anilistId]?.toNextAiring(),
                )
            }
            .distinctBy(AnimeCard::id)
            .toList()

        val result = Home(
            trending = row("trending"),
            seasonal = row("season"),
            popular = row("popular"),
            topRated = row("topRated"),
            upcoming = row("upcoming"),
            newest = row("newest"),
            movies = row("movies"),
        )
        if (result.trending.isEmpty() && result.seasonal.isEmpty() && result.popular.isEmpty() &&
            result.topRated.isEmpty() && result.upcoming.isEmpty() && result.newest.isEmpty() &&
            result.movies.isEmpty()
        ) {
            throw MediaIndexException("The Media Index release has no visible home rows.")
        }
        return result
    }

    suspend fun homeCategory(
        category: HomeCategory,
        page: Int,
        airedBefore: Long,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
        seedId: Long? = null,
    ): HomeRowPage {
        require(page > 0) { "Page must be positive" }
        val release = requireRelease()
        if (page > 1) return HomeRowPage(emptyList(), false)
        if (category == HomeCategory.RECOMMENDED) {
            val seedId = requireNotNull(seedId) { "A recommendation seed is required" }
            val seed = release.media(seedId)?.media ?: return HomeRowPage(emptyList(), false)
            val cards = seed.recommendations.mapNotNull { recommendation ->
                recommendation.card?.let { inlineCard(it, titleLanguage, conservativeAdult = true) }
            }
                .filter { card ->
                    card.id != seed.ids.anilist &&
                        card.visible(showAdult, strict)
                }
                .distinctBy(AnimeCard::id)
            return HomeRowPage(cards, false)
        }

        val key = when (category) {
            HomeCategory.NEWEST -> "newest"
            HomeCategory.TRENDING -> "trending"
            HomeCategory.SEASONAL -> "season"
            HomeCategory.POPULAR -> "popular"
            HomeCategory.TOP_RATED -> "topRated"
            HomeCategory.MOVIES -> "movies"
            HomeCategory.UPCOMING -> "upcoming"
            HomeCategory.RECOMMENDED -> error("Handled above")
        }
        val home = release.home() ?: return HomeRowPage(emptyList(), false)
        val backdrops = release.backdropMap()
        val airing = release.airingMap()
        val cards = (home.rows[key] ?: emptyList())
            .asSequence()
            .filter { it.allowedFor(showAdult, strict) }
            .map { row ->
                row.toAnimeCard(
                    titleLanguage = titleLanguage,
                    banner = backdrops[row.anilistId],
                    nextAiring = airing[row.anilistId]?.toNextAiring(),
                )
            }
            .distinctBy(AnimeCard::id)
            .toList()
        // The home file is a cold-start snapshot with 20 rows per category. It is the whole
        // page; the next page is deliberately absent rather than fabricated.
        return HomeRowPage(cards, false)
    }

    suspend fun search(
        query: String,
        genre: String?,
        page: Int,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): SearchPage {
        require(page > 0) { "Page must be positive" }
        val release = requireRelease()
        val normalized = MediaIndexContract.normalizeSearch(query)
        if (normalized.isEmpty()) {
            if (genre != null) {
                return browseByGenre(release, genre, page, showAdult, strict, titleLanguage)
            }
            return SearchPage(trending(release, showAdult, strict, titleLanguage), false)
        }
        if (genre != null) {
            // The static search shards carry names only. A text+genre request stays on the live
            // provider; genre-only browsing is served from the compact browse catalogue.
            throw MediaIndexException("Text search with a genre filter is not available offline.")
        }

        val buckets = MediaIndexContract.searchBucketsFor(normalized)
        if (buckets.isEmpty()) return SearchPage()
        val shards = coroutineScope {
            buckets.map { bucket -> async { release.searchShard(bucket)?.shard } }.awaitAll()
        }
        var order = 0
        val ranked = LinkedHashMap<String, RankedRow>()
        shards.filterNotNull().forEach { shard ->
            shard.rows.forEach { row ->
                if (!row.visibility.allowedFor(showAdult)) return@forEach
                val rank = row.names.asSequence()
                    .mapNotNull { MediaIndexContract.rankName(it, normalized) }
                    .minOrNull() ?: return@forEach
                val candidate = RankedRow(row.mediaKey, rank, order++)
                val existing = ranked[row.mediaKey]
                if (existing == null ||
                    candidate.rank < existing.rank ||
                    (candidate.rank == existing.rank && candidate.order < existing.order)
                ) {
                    ranked[row.mediaKey] = candidate
                }
            }
        }
        val ordered = ranked.values.sortedWith(
            compareBy<RankedRow>({ it.rank }, { it.order }, { it.mediaKey }),
        )
        val start = (page - 1) * SEARCH_PAGE_SIZE
        val keys = ordered.drop(start).take(SEARCH_PAGE_SIZE).map(RankedRow::mediaKey)
        val cards = release.cardsForKeys(
            keys = keys,
            titleLanguage = titleLanguage,
            showAdult = showAdult,
            strict = strict,
            requireAny = true,
        )
        return SearchPage(cards, ordered.size > start + SEARCH_PAGE_SIZE)
    }

    /** The detail record, or null when this AniList id is not in the release. */
    suspend fun detail(
        anilistId: Long,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): AnimeDetail? {
        val release = requireRelease()
        val media = release.media(anilistId)?.media ?: return null
        if (!media.visibility.allowedFor(showAdult) || (!showAdult && media.isAdult == true)) {
            throw MediaIndexHiddenException(
                if (showAdult) "This title is not in the Adult catalogue." else "This title is hidden in normal mode.",
            )
        }
        if (!strictAllows(media.genres, strict)) {
            throw MediaIndexHiddenException("This title is blocked by the Strict Filter.")
        }
        val backdrop = release.backdropMap()[anilistId]
        return media.toAnimeDetail(
            titleLanguage = titleLanguage,
            backdrop = backdrop,
            visible = { card -> card.visible(showAdult, strict) },
        )
    }

    suspend fun media(anilistId: Long): MediaIndexMedia? =
        requireRelease().media(anilistId)?.media

    /** The episode list is null when the release explicitly has no confident match. */
    suspend fun episodeList(anilistId: Long): MediaIndexEpisodeList? =
        requireRelease().episodeList(anilistId)?.list

    suspend fun episodeMetadata(anilistId: Long): Map<Int, MediaIndexEpisode> =
        episodeList(anilistId)?.episodes?.associateBy(MediaIndexEpisode::number).orEmpty()

    suspend fun episodeTitles(anilistId: Long): Map<Int, String> =
        episodeMetadata(anilistId).mapNotNull { (number, episode) ->
            episode.title?.takeIf(String::isNotBlank)?.let { number to it }
        }.toMap()

    suspend fun cardsByIds(
        ids: Collection<Long>,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): List<AnimeCard> {
        val release = requireRelease()
        val keys = ids.asSequence().filter { it > 0 }.distinct()
            .map(MediaIndexContract::mediaKey)
            .toList()
        return release.cardsForKeys(keys, titleLanguage, showAdult, strict)
    }

    /** Unfiltered lookup for account libraries: visibility is applied by the caller's UI. */
    suspend fun cardsByIdsUnfiltered(ids: Collection<Long>, titleLanguage: String): List<AnimeCard> {
        val release = requireRelease()
        val keys = ids.asSequence().filter { it > 0 }.distinct()
            .map(MediaIndexContract::mediaKey)
            .toList()
        return release.cardsForKeys(
            keys = keys,
            titleLanguage = titleLanguage,
            showAdult = false,
            strict = false,
            filterVisibility = false,
        )
    }

    suspend fun cardsByMalIds(
        malIds: Collection<Long>,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): List<AnimeCard> {
        val release = requireRelease()
        val resolved = malToMediaKeys(release, malIds)
        if (resolved.isEmpty()) return emptyList()
        val byKey = resolved.entries.associate { (malId, mediaKey) -> mediaKey to malId }
        val cards = release.cardsForKeys(
            byKey.keys.toList(),
            titleLanguage,
            showAdult,
            strict,
        )
        return cards.mapNotNull { card ->
            val malId = byKey[MediaIndexContract.mediaKey(card.id)] ?: return@mapNotNull null
            card.copy(malId = malId)
        }
    }

    suspend fun cardsByMalIdsUnfiltered(malIds: Collection<Long>, titleLanguage: String): List<AnimeCard> {
        val release = requireRelease()
        val resolved = malToMediaKeys(release, malIds)
        if (resolved.isEmpty()) return emptyList()
        val byKey = resolved.entries.associate { (malId, mediaKey) -> mediaKey to malId }
        val cards = release.cardsForKeys(
            keys = byKey.keys.toList(),
            titleLanguage = titleLanguage,
            showAdult = false,
            strict = false,
            filterVisibility = false,
        )
        return cards.mapNotNull { card ->
            val malId = byKey[MediaIndexContract.mediaKey(card.id)] ?: return@mapNotNull null
            card.copy(malId = malId)
        }
    }

    suspend fun malToAniListIds(malIds: Collection<Long>): Map<Long, Long> {
        val release = requireRelease()
        return malToMediaKeys(release, malIds).mapNotNull { (malId, mediaKey) ->
            MediaIndexContract.anilistId(mediaKey)?.let { malId to it }
        }.toMap()
    }

    /**
     * Offline schedule fallback. It is deliberately conservative: an entry is returned only when
     * its compact row is visible, because the schedule file itself has no visibility field.
     */
    suspend fun schedule(
        from: Long,
        until: Long,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): List<AiringEntry> {
        if (until <= from) return emptyList()
        val release = requireRelease()
        val months = monthsBetween(from, until)
        val entries = months.flatMap { month ->
            release.schedule(month)
        }.filter { it.airingAt in from..until }
        if (entries.isEmpty()) return emptyList()
        val browse = release.browse() ?: throw MediaIndexException("The release has no browse catalogue.")
        val rows = browse.rows.associateBy(MediaIndexRow::anilistId)
        return entries.mapNotNull { entry ->
            val row = rows[entry.anilistId] ?: return@mapNotNull null
            if (!row.allowedFor(showAdult, strict)) {
                return@mapNotNull null
            }
            AiringEntry(
                airingAt = entry.airingAt,
                episode = entry.episode,
                anime = row.toAnimeCard(titleLanguage),
            )
        }
            .distinctBy { it.anime.id to it.airingAt }
            .sortedBy(AiringEntry::airingAt)
    }

    private suspend fun trending(
        release: ActiveRelease,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): List<AnimeCard> {
        val home = release.home() ?: return emptyList()
        return (home.rows["trending"] ?: emptyList())
            .asSequence()
            .filter { it.allowedFor(showAdult, strict) }
            .map { it.toAnimeCard(titleLanguage) }
            .distinctBy(AnimeCard::id)
            .toList()
    }

    private suspend fun browseByGenre(
        release: ActiveRelease,
        genre: String,
        page: Int,
        showAdult: Boolean,
        strict: Boolean,
        titleLanguage: String,
    ): SearchPage {
        val browse = release.browse() ?: throw MediaIndexException("The release has no browse catalogue.")
        val filtered = browse.rows.asSequence()
            .filter { row ->
                row.genres.any { it.equals(genre, ignoreCase = true) } &&
                    row.allowedFor(showAdult, strict)
            }
            .sortedWith(
                compareByDescending<MediaIndexRow> { it.popularity ?: -1 }
                    .thenByDescending { it.score ?: -1 }
                    .thenBy { it.anilistId },
            )
            .toList()
        val start = (page - 1) * SEARCH_PAGE_SIZE
        val airing = release.airingMap()
        val cards = filtered.drop(start).take(SEARCH_PAGE_SIZE).map { row ->
            row.toAnimeCard(
                titleLanguage = titleLanguage,
                nextAiring = airing[row.anilistId]?.toNextAiring(),
            )
        }
        return SearchPage(cards, filtered.size > start + SEARCH_PAGE_SIZE)
    }

    private suspend fun malToMediaKeys(
        release: ActiveRelease,
        malIds: Collection<Long>,
    ): Map<Long, String> {
        val ids = malIds.filter { it > 0 }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val grouped = ids.groupBy { MediaIndexContract.idShard(it) }
        val shards = coroutineScope {
            grouped.keys.map { shard ->
                async { shard to release.idShard("mal", shard)?.shard }
            }.awaitAll().toMap()
        }
        return buildMap {
            grouped.forEach { (shard, providerIds) ->
                val idShard = shards[shard] ?: return@forEach
                providerIds.forEach { id ->
                    idShard.ids[id]?.let { mediaKey -> put(id, mediaKey) }
                }
            }
        }
    }

    private suspend fun requireRelease(): ActiveRelease {
        refresh()
        return active ?: throw MediaIndexUnavailableException(
            lastError ?: "The Media Index is not available.",
        )
    }

    private fun initialStatus(): MediaIndexStatus {
        val release = active ?: return MediaIndexStatus(
            mode = MediaIndexMode.UNAVAILABLE,
            checkedAt = clock(),
        )
        return MediaIndexStatus(
            mode = MediaIndexMode.LOCAL,
            releaseId = release.pointer.releaseId,
            schemaVersion = release.pointer.schemaVersion,
            generatedAt = release.pointer.generatedAt,
            mediaCount = release.pointer.counts.media,
            episodeListCount = release.pointer.counts.episodeLists,
            checkedAt = clock(),
            fromDisk = true,
        )
    }

    private fun publish(mode: MediaIndexMode, release: ActiveRelease?) {
        mutableStatus.value = MediaIndexStatus(
            mode = mode,
            releaseId = release?.pointer?.releaseId,
            schemaVersion = release?.pointer?.schemaVersion,
            generatedAt = release?.pointer?.generatedAt,
            mediaCount = release?.pointer?.counts?.media ?: 0,
            episodeListCount = release?.pointer?.counts?.episodeLists ?: 0,
            lastError = lastError,
            checkedAt = clock(),
            fromDisk = release?.fromDisk ?: false,
        )
    }

    private fun loadCachedRelease(): ActiveRelease? = try {
        val pointerRaw = cache.readPointer() ?: return null
        val pointer = MediaIndexContract.validatePointer(MediaIndexJson.parsePointer(pointerRaw))
        val manifestRaw = cache.readReleaseManifest(pointer.releaseId, pointer.manifestSha256) ?: return null
        val manifest = MediaIndexContract.validateRelease(
            pointer,
            MediaIndexJson.parseReleaseManifest(manifestRaw),
        )
        ActiveRelease(pointer, manifest, fromDisk = true)
    } catch (_: Exception) {
        null
    }

    private suspend fun loadFile(
        release: ActiveRelease,
        ref: MediaIndexFileRef,
    ): ByteArray = loadFile(release, ref.path, ref.sha256, ref.bytes)

    private suspend fun loadFile(
        release: ActiveRelease,
        file: MediaIndexBucketFile,
    ): ByteArray = loadFile(release, file.path, file.sha256, file.bytes)

    private suspend fun loadFile(
        release: ActiveRelease,
        path: String,
        sha256: String,
        bytes: Long,
    ): ByteArray {
        val safePath = MediaIndexContract.requireSafeRelativePath(path, "release file")
        val cached = withContext(Dispatchers.IO) {
            cache.readVerified(release.pointer.releaseId, safePath, sha256, bytes)
        }
        if (cached != null) return cached
        val raw = transport.fetch(
            "${release.pointer.releaseRoot}/$safePath",
            noCache = false,
            maxBytes = bytes + 1,
        )
        if (raw.size.toLong() != bytes) {
            throw MediaIndexException(
                "The Media Index file $safePath is ${raw.size} bytes, expected $bytes.",
            )
        }
        if (MediaIndexContract.sha256Hex(raw) != sha256) {
            throw MediaIndexException("The Media Index file $safePath failed its hash check.")
        }
        withContext(Dispatchers.IO) {
            cache.writeVerified(release.pointer.releaseId, safePath, sha256, bytes, raw)
        }
        return raw
    }

    private fun monthsBetween(from: Long, until: Long): List<YearMonth> {
        val start = Instant.ofEpochSecond(from).atZone(ZoneOffset.UTC).toLocalDate()
        val end = Instant.ofEpochSecond(until).atZone(ZoneOffset.UTC).toLocalDate()
        var month = YearMonth.from(start)
        val last = YearMonth.from(end)
        val months = mutableListOf<YearMonth>()
        while (!month.isAfter(last) && months.size < MAX_SCHEDULE_MONTHS) {
            months += month
            month = month.plusMonths(1)
        }
        return months
    }

    private class LoaderCache<V : Any> {
        private val values = ConcurrentHashMap<String, V>()
        private val locks = ConcurrentHashMap<String, Mutex>()

        fun peek(key: String): V? = values[key]

        suspend fun get(key: String, load: suspend () -> V?): V? {
            values[key]?.let { return it }
            val lock = locks.computeIfAbsent(key) { Mutex() }
            return lock.withLock {
                values[key] ?: load()?.also { values[key] = it }
            }
        }
    }

    private data class BucketLookup(val manifest: MediaIndexBucketManifest?)
    private data class MediaLookup(val media: MediaIndexMedia?)
    private data class EpisodeLookup(val list: MediaIndexEpisodeList?)
    private data class SearchLookup(val shard: MediaIndexSearchShard?)
    private data class IdLookup(val shard: MediaIndexIdShard?)
    private data class CardBatch(val cards: List<AnimeCard>, val found: Int)

    private data class RankedRow(val mediaKey: String, val rank: Int, val order: Int)

    private inner class ActiveRelease(
        val pointer: MediaIndexPointer,
        val manifest: MediaIndexReleaseManifest,
        @Volatile var fromDisk: Boolean,
    ) {
        private val homeCache = LoaderCache<MediaIndexHome>()
        private val browseCache = LoaderCache<MediaIndexBrowse>()
        private val mediaBucketCache = LoaderCache<BucketLookup>()
        private val episodeBucketCache = LoaderCache<BucketLookup>()
        private val mediaCache = LoaderCache<MediaLookup>()
        private val episodeCache = LoaderCache<EpisodeLookup>()
        private val searchCache = LoaderCache<SearchLookup>()
        private val idCache = LoaderCache<IdLookup>()
        private val auxCache = LoaderCache<ByteArray>()
        private val airingCache = LoaderCache<Map<Long, MediaIndexAiring>>()
        private val backdropCache = LoaderCache<MediaIndexBackdrops>()
        private val scheduleCache = LoaderCache<List<MediaIndexScheduleEntry>>()

        suspend fun home(): MediaIndexHome? = homeCache.get("home") {
            val raw = loadFile(this@ActiveRelease, manifest.home)
            val parsed = MediaIndexJson.parseHome(raw)
            require(REQUIRED_HOME_ROWS.all(parsed.rows::containsKey)) {
                "The home catalogue is missing a required row."
            }
            parsed
        }

        suspend fun browse(): MediaIndexBrowse? = withContext(Dispatchers.IO) {
            browseCache.get("browse") {
                MediaIndexJson.parseBrowse(loadFile(this@ActiveRelease, manifest.browse))
            }
        }

        suspend fun media(anilistId: Long): MediaLookup? {
            val key = MediaIndexContract.mediaKey(anilistId)
            return mediaCache.get(key) {
                val bucket = MediaIndexContract.bucketFor(key)
                val bucketManifest = bucket(bucket, MediaIndexContract.RecordKind.MEDIA)
                    ?: return@get MediaLookup(null)
                val file = bucketManifest.fileFor(key) ?: return@get MediaLookup(null)
                val parsed = MediaIndexJson.parseMedia(loadFile(this@ActiveRelease, file))
                require(parsed.schemaVersion == MediaIndexContract.SCHEMA_VERSION) {
                    "Unsupported media record schema."
                }
                require(parsed.mediaKey == key) { "The media record key does not match $key." }
                require(parsed.ids.anilist == anilistId) {
                    "The media record's AniList id does not match $anilistId."
                }
                MediaLookup(parsed)
            }
        }

        suspend fun episodeList(anilistId: Long): EpisodeLookup? {
            val key = MediaIndexContract.mediaKey(anilistId)
            return episodeCache.get(key) {
                val bucket = MediaIndexContract.bucketFor(key)
                val bucketManifest = bucket(bucket, MediaIndexContract.RecordKind.EPISODES)
                    ?: return@get EpisodeLookup(null)
                val file = bucketManifest.fileFor(key) ?: return@get EpisodeLookup(null)
                val parsed = MediaIndexJson.parseEpisodeList(loadFile(this@ActiveRelease, file))
                require(parsed.mediaKey == key) { "The episode list key does not match $key." }
                if (parsed.availability != "AVAILABLE" || parsed.episodes.isEmpty()) {
                    EpisodeLookup(null)
                } else {
                    EpisodeLookup(parsed)
                }
            }
        }

        suspend fun searchShard(bucket: String): SearchLookup? {
            val ref = manifest.searchFile(bucket) ?: return null
            return searchCache.get(bucket) {
                val parsed = MediaIndexJson.parseSearchShard(loadFile(this@ActiveRelease, ref))
                MediaIndexContract.validateSearchShard(parsed, bucket)
                SearchLookup(parsed)
            }
        }

        suspend fun idShard(provider: String, shard: Int): IdLookup? {
            val ref = manifest.idFile(provider, shard) ?: return null
            val key = "$provider:$shard"
            return idCache.get(key) {
                val parsed = MediaIndexJson.parseIdShard(loadFile(this@ActiveRelease, ref))
                MediaIndexContract.validateIdShard(parsed, provider, shard)
                IdLookup(parsed)
            }
        }

        suspend fun cardsForKeys(
            keys: List<String>,
            titleLanguage: String,
            showAdult: Boolean,
            strict: Boolean,
            filterVisibility: Boolean = true,
            requireAny: Boolean = false,
        ): List<AnimeCard> {
            if (keys.isEmpty()) return emptyList()
            val browseRows = if (filterVisibility) {
                browseCache.peek("browse")?.rows?.associateBy(MediaIndexRow::mediaKey)
            } else {
                null
            }
            val cards = if (browseRows != null) {
                val airing = airingMap()
                keys.mapNotNull { key ->
                    val row = browseRows[key] ?: return@mapNotNull null
                    if (filterVisibility && !row.allowedFor(showAdult, strict)) {
                        return@mapNotNull null
                    }
                    row.toAnimeCard(
                        titleLanguage = titleLanguage,
                        nextAiring = airing[row.anilistId]?.toNextAiring(),
                    )
                }
            } else {
                val batch = loadCards(keys, titleLanguage, showAdult, strict, filterVisibility)
                if (requireAny && batch.found == 0) {
                    throw MediaIndexException(
                        "No matching Media Index records could be verified.",
                    )
                }
                batch.cards
            }
            return cards
        }

        suspend fun backdropMap(): Map<Long, String> = try {
            backdropCache.get("backdrops") {
                val ref = manifest.auxFile("backdrops.json") ?: return@get MediaIndexBackdrops(emptyMap())
                MediaIndexJson.parseBackdrops(loadFile(this@ActiveRelease, ref))
            }?.titles.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            System.err.println("[media-index] backdrops unavailable: ${failure.message}")
            emptyMap()
        }

        suspend fun airingMap(): Map<Long, MediaIndexAiring> = try {
            airingCache.get("airing") {
                val ref = manifest.auxFile("airing.json") ?: return@get emptyMap()
                MediaIndexJson.parseAiring(loadFile(this@ActiveRelease, ref)).associateBy { it.anilistId }
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            System.err.println("[media-index] airing index unavailable: ${failure.message}")
            emptyMap()
        }

        suspend fun schedule(month: YearMonth): List<MediaIndexScheduleEntry> {
            val path = "schedule/${month.year}-${month.monthValue.toString().padStart(2, '0')}.json"
            return scheduleCache.get(path) {
                val ref = manifest.auxFile(path) ?: return@get emptyList()
                MediaIndexJson.parseSchedule(loadFile(this@ActiveRelease, ref))
            }.orEmpty()
        }

        private suspend fun bucket(
            bucket: String,
            kind: MediaIndexContract.RecordKind,
        ): MediaIndexBucketManifest? {
            val cache = if (kind == MediaIndexContract.RecordKind.MEDIA) mediaBucketCache else episodeBucketCache
            return cache.get(bucket) {
                val ref = when (kind) {
                    MediaIndexContract.RecordKind.MEDIA -> manifest.mediaManifest(bucket)
                    MediaIndexContract.RecordKind.EPISODES -> manifest.episodeManifest(bucket)
                } ?: return@get BucketLookup(null)
                val parsed = MediaIndexJson.parseBucketManifest(loadFile(this@ActiveRelease, ref))
                MediaIndexContract.validateBucketManifest(parsed, bucket, kind)
                BucketLookup(parsed)
            }?.manifest
        }

        private suspend fun loadCards(
            keys: List<String>,
            titleLanguage: String,
            showAdult: Boolean,
            strict: Boolean,
            filterVisibility: Boolean,
        ): CardBatch = coroutineScope {
            val limiter = Semaphore(6)
            val loaded = keys.map { key ->
                async {
                    limiter.withPermit {
                        try {
                            media(MediaIndexContract.anilistId(key) ?: return@withPermit null)
                                ?.media
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            System.err.println("[media-index] record $key failed: ${failure.message}")
                            null
                        }
                    }
                }
            }.awaitAll()
            val cards = loaded.mapNotNull { media ->
                if (media != null &&
                    (!filterVisibility || media.allowedFor(showAdult, strict))
                ) {
                    media.toAnimeCard(titleLanguage)
                } else {
                    null
                }
            }
            CardBatch(cards = cards, found = loaded.count { it != null })
        }
    }

    private companion object {
        const val SEARCH_PAGE_SIZE = 30
        const val MAX_POINTER_BYTES = 1L * 1024 * 1024
        const val MAX_MANIFEST_BYTES = 8L * 1024 * 1024
        val REQUIRED_HOME_ROWS = setOf(
            "spotlight",
            "trending",
            "popular",
            "topRated",
            "season",
            "newest",
            "upcoming",
            "movies",
        )
        const val MAX_SCHEDULE_MONTHS = 24
    }
}