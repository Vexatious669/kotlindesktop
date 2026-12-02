package me.enivzoy.anilife.app.media

/**
 * The state of the locally verified Media Index release.
 *
 * [LIVE] means the mutable pointer was fetched during this session and the release it names was
 * verified. [INDEX] means the pointer could not be reached but an earlier verified release is
 * still usable. [LOCAL] is the same idea for a release restored from disk at startup. [UNAVAILABLE]
 * means there is no verified release at all; callers must fall back to their live provider.
 */
enum class MediaIndexMode { LIVE, INDEX, LOCAL, UNAVAILABLE }

data class MediaIndexStatus(
    val mode: MediaIndexMode,
    val releaseId: String? = null,
    val schemaVersion: String? = null,
    val generatedAt: String? = null,
    val mediaCount: Int = 0,
    val episodeListCount: Int = 0,
    val lastError: String? = null,
    val checkedAt: Long = 0L,
    val fromDisk: Boolean = false,
) {
    val usable: Boolean get() = mode != MediaIndexMode.UNAVAILABLE
}

open class MediaIndexException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The record exists but the caller's visibility settings do not allow it. Never fall back to a
 * less strict source for this answer. */
class MediaIndexHiddenException(message: String) : MediaIndexException(message)

class MediaIndexUnavailableException(message: String, cause: Throwable? = null) :
    MediaIndexException(message, cause)

/** A file in a release manifest. Paths are relative to the immutable release root. */
data class MediaIndexFileRef(
    val path: String,
    val bytes: Long,
    val sha256: String,
)

data class MediaIndexCounts(
    val media: Int = 0,
    val episodeLists: Int = 0,
    val episodes: Int = 0,
    val relations: Int = 0,
    val adult: Int = 0,
    val auxFiles: Int = 0,
)

/** The only mutable file in the contract. */
data class MediaIndexPointer(
    val schemaVersion: String,
    val contract: String,
    val releaseId: String,
    val releaseManifest: String,
    val contentHash: String,
    val manifestSha256: String,
    val generatedAt: String,
    val publishedAt: String,
    val counts: MediaIndexCounts,
) {
    val releaseRoot: String get() = "releases/$releaseId"
}

data class MediaIndexReleaseManifest(
    val schemaVersion: String,
    val contract: String,
    val releaseId: String,
    val generatedAt: String,
    val contentHash: String,
    val counts: MediaIndexCounts,
    val catalog: List<MediaIndexFileRef>,
    val home: MediaIndexFileRef,
    val browse: MediaIndexFileRef,
    val search: List<MediaIndexFileRef>,
    val ids: List<MediaIndexFileRef>,
    val aux: List<MediaIndexFileRef>,
    val identityLedger: MediaIndexFileRef,
    val mediaManifests: List<MediaIndexFileRef>,
    val episodeManifests: List<MediaIndexFileRef>,
) {
    fun mediaManifest(bucket: String): MediaIndexFileRef? =
        mediaManifests.firstOrNull { it.path == "manifests/media/$bucket.json" }

    fun episodeManifest(bucket: String): MediaIndexFileRef? =
        episodeManifests.firstOrNull { it.path == "manifests/episodes/$bucket.json" }

    fun searchFile(bucket: String): MediaIndexFileRef? =
        search.firstOrNull { it.path == "search/universal/$bucket.json" }

    fun idFile(provider: String, shard: Int): MediaIndexFileRef? =
        ids.firstOrNull { it.path == "ids/$provider/anime/${MediaIndexContract.idShardName(shard)}.json" }

    fun auxFile(path: String): MediaIndexFileRef? = aux.firstOrNull { it.path == path }
}

data class MediaIndexBucketFile(
    val key: String,
    val path: String,
    val bytes: Long,
    val sha256: String,
)

/** One hash bucket of media or episode records. */
data class MediaIndexBucketManifest(
    val schemaVersion: String,
    val bucket: String,
    val files: List<MediaIndexBucketFile>,
) {
    fun fileFor(key: String): MediaIndexBucketFile? = files.firstOrNull { it.key == key }
}

data class MediaIndexTitles(
    val english: String? = null,
    val romaji: String? = null,
    val native: String? = null,
    val display: String? = null,
    val synonyms: List<String> = emptyList(),
) {
    fun pick(language: String): String = when (language) {
        "romaji" -> romaji ?: display ?: english ?: native
        "native" -> native ?: display ?: romaji ?: english
        else -> english ?: display ?: romaji ?: native
    } ?: "Untitled"
}

data class MediaIndexPoster(
    val url: String,
    val source: String,
    val color: String? = null,
)

/** Shared row shape for home and browse. */
data class MediaIndexRow(
    val mediaKey: String,
    val anilistId: Long,
    val titles: MediaIndexTitles,
    val poster: MediaIndexPoster? = null,
    val year: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val episodesAvailable: Boolean = false,
    val score: Int? = null,
    val popularity: Int? = null,
    val genres: List<String> = emptyList(),
    val isAdult: Boolean? = null,
    val visibility: MediaIndexVisibility = MediaIndexVisibility.UNKNOWN_CONSERVATIVE,
)

enum class MediaIndexVisibility {
    GENERAL,
    ADULT,
    UNKNOWN_CONSERVATIVE,
    ;

    /** Conservative visibility: anything not explicitly general is potentially adult. */
    val potentiallyAdult: Boolean get() = this != GENERAL
}

data class MediaIndexHome(val generatedAt: String, val rows: Map<String, List<MediaIndexRow>>)

data class MediaIndexBrowse(val generatedAt: String, val rows: List<MediaIndexRow>)

data class MediaIndexIds(
    val anilist: Long,
    val mal: Long? = null,
    val tmdb: Long? = null,
    val kitsu: Long? = null,
    val anidb: Long? = null,
    val simkl: Long? = null,
    val tvdb: Long? = null,
    val bangumi: Long? = null,
)

data class MediaIndexImage(
    val url: String,
    val source: String,
    val kind: String,
    val color: String? = null,
    val attribution: String? = null,
    val permission: String? = null,
)

data class MediaIndexTag(val name: String, val rank: Int? = null, val spoiler: Boolean = false)

data class MediaIndexScore(val value: Double, val scale: Int, val source: String)

data class MediaIndexDate(val year: Int, val month: Int? = null, val day: Int? = null)

data class MediaIndexStudio(val id: Long, val name: String, val animation: Boolean? = null)

data class MediaIndexRelation(
    val relationType: String,
    val kind: String,
    val anilistId: Long,
    val malId: Long? = null,
    val mediaKey: String? = null,
    val resolved: Boolean = false,
    val name: String? = null,
    val node: kotlinx.serialization.json.JsonObject? = null,
)

data class MediaIndexRecommendation(
    val anilistId: Long,
    val mediaKey: String? = null,
    val resolved: Boolean = false,
    val card: kotlinx.serialization.json.JsonObject? = null,
)

/** Canonical detail record for one anime title. */
data class MediaIndexMedia(
    val schemaVersion: String,
    val mediaKey: String,
    val ids: MediaIndexIds,
    val titles: MediaIndexTitles,
    val synopsis: String? = null,
    val format: String? = null,
    val status: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val declaredEpisodes: Int? = null,
    val episodesAvailable: Boolean = false,
    val durationMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: List<MediaIndexTag> = emptyList(),
    val score: MediaIndexScore? = null,
    val popularity: Int? = null,
    val isAdult: Boolean? = null,
    val visibility: MediaIndexVisibility = MediaIndexVisibility.UNKNOWN_CONSERVATIVE,
    val countryOfOrigin: String? = null,
    val startDate: MediaIndexDate? = null,
    val endDate: MediaIndexDate? = null,
    val studios: List<MediaIndexStudio> = emptyList(),
    val images: Map<String, MediaIndexImage> = emptyMap(),
    val relations: List<MediaIndexRelation> = emptyList(),
    val recommendations: List<MediaIndexRecommendation> = emptyList(),
    val series: List<String> = emptyList(),
    val seriesIds: List<Long> = emptyList(),
    val trailerSite: String? = null,
    val trailerId: String? = null,
    val nextAiringEpisode: Int? = null,
    val nextAiringAt: Long? = null,
    val meanScore: Int? = null,
    val favourites: Int? = null,
    val provenanceSource: String = "",
)

data class MediaIndexEpisode(
    val number: Int,
    val title: String? = null,
    val synopsis: String? = null,
    val airDate: String? = null,
    val runtimeMinutes: Int? = null,
    val rating: Double? = null,
    val still: String? = null,
    val source: String = "",
)

data class MediaIndexEpisodeList(
    val schemaVersion: String,
    val mediaKey: String,
    val availability: String,
    val episodes: List<MediaIndexEpisode>,
    val provenanceSource: String = "",
) {
    val confident: Boolean get() = availability == "AVAILABLE" && episodes.isNotEmpty()
}

data class MediaIndexSearchRow(
    val mediaKey: String,
    val names: List<String>,
    val visibility: MediaIndexVisibility,
)

data class MediaIndexSearchShard(
    val schemaVersion: String,
    val bucket: String,
    val rows: List<MediaIndexSearchRow>,
)

data class MediaIndexIdShard(
    val schemaVersion: String,
    val provider: String,
    val shard: Int,
    val ids: Map<Long, String>,
)

data class MediaIndexAiring(
    val anilistId: Long,
    val nextEpisode: Int,
    val nextAiringAt: Long,
)

data class MediaIndexBackdrops(val titles: Map<Long, String>)

data class MediaIndexScheduleEntry(
    val anilistId: Long,
    val episode: Int,
    val airingAt: Long,
    val english: String? = null,
    val romaji: String? = null,
    val cover: String? = null,
    val format: String? = null,
    val year: Int? = null,
)

/** Attribution required by the Media Index data contract. */
object MediaIndexAttribution {
    const val TMDB = "This product uses the TMDB API but is not endorsed or certified by TMDB."
    const val SOURCES = "Metadata and artwork references come from AniList, TMDB, Bangumi, and AniZip."
}