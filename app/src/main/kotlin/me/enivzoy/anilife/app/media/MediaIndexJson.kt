package me.enivzoy.anilife.app.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Manual DTO parsing. The project does not apply the kotlinx-serialization compiler plugin. */
object MediaIndexJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parsePointer(raw: ByteArray): MediaIndexPointer {
        val root = parseObject(raw, "release pointer")
        return MediaIndexPointer(
            schemaVersion = root.requiredString("schemaVersion"),
            contract = root.requiredString("contract"),
            releaseId = root.requiredString("releaseId"),
            releaseManifest = root.requiredString("releaseManifest"),
            contentHash = root.requiredString("contentHash"),
            manifestSha256 = root.requiredString("manifestSha256"),
            generatedAt = root.requiredString("generatedAt"),
            publishedAt = root.requiredString("publishedAt"),
            counts = parseCounts(root.requiredObject("counts")),
        )
    }

    fun parseReleaseManifest(raw: ByteArray): MediaIndexReleaseManifest {
        val root = parseObject(raw, "release manifest")
        val identity = root.requiredObject("identity")
        val manifests = root.requiredObject("manifests")
        return MediaIndexReleaseManifest(
            schemaVersion = root.requiredString("schemaVersion"),
            contract = root.requiredString("contract"),
            releaseId = root.requiredString("releaseId"),
            generatedAt = root.requiredString("generatedAt"),
            contentHash = root.requiredString("contentHash"),
            counts = parseCounts(root.requiredObject("counts")),
            catalog = root.requiredObject("catalog").requiredFiles(),
            home = root.requiredObject("home").requiredFile(),
            browse = root.requiredObject("browse").requiredFile(),
            search = root.requiredObject("search").requiredFiles(),
            ids = root.requiredObject("ids").requiredFiles(),
            aux = root.requiredObject("aux").requiredFiles(),
            identityLedger = identity.requiredObject("ledger").requiredFile(),
            mediaManifests = manifests.requiredObject("media").requiredFiles(),
            episodeManifests = manifests.requiredObject("episodes").requiredFiles(),
        )
    }

    fun parseBucketManifest(raw: ByteArray): MediaIndexBucketManifest {
        val root = parseObject(raw, "bucket manifest")
        return MediaIndexBucketManifest(
            schemaVersion = root.requiredString("schemaVersion"),
            bucket = root.requiredString("bucket"),
            files = root.requiredArray("files").mapNotNull { element ->
                (element as? JsonObject)?.let { file ->
                    MediaIndexBucketFile(
                        key = file.requiredString("key"),
                        path = file.requiredString("path"),
                        bytes = file.requiredLong("bytes"),
                        sha256 = file.requiredString("sha256"),
                    )
                } ?: throw MediaIndexException("A bucket file entry is not an object.")
            },
        )
    }

    fun parseHome(raw: ByteArray): MediaIndexHome {
        val root = parseObject(raw, "home catalogue")
        val rows = root.requiredObject("rows").entries.associate { (key, value) ->
            key to (value as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseRow) }
        }
        return MediaIndexHome(
            generatedAt = root.requiredString("generatedAt"),
            rows = rows,
        )
    }

    fun parseBrowse(raw: ByteArray): MediaIndexBrowse {
        val root = parseObject(raw, "browse catalogue")
        return MediaIndexBrowse(
            generatedAt = root.requiredString("generatedAt"),
            rows = root.requiredArray("rows").mapNotNull { (it as? JsonObject)?.let(::parseRow) },
        )
    }

    fun parseRow(root: JsonObject): MediaIndexRow {
        val titles = root.requiredObject("titles")
        val mediaKey = root.requiredString("mediaKey")
        val anilistId = root.requiredLong("anilistId")
        require(MediaIndexContract.anilistId(mediaKey) == anilistId) {
            "The compact row $mediaKey does not match AniList id $anilistId."
        }
        val poster = (root["poster"] as? JsonObject)?.let { image ->
            val url = image.requiredString("url")
            MediaIndexPoster(
                url = MediaIndexContract.requireHttpUrl(url, "poster"),
                source = image.requiredString("source"),
                color = image.string("color"),
            )
        }
        return MediaIndexRow(
            mediaKey = mediaKey,
            anilistId = anilistId,
            titles = parseTitles(titles),
            poster = poster,
            year = root.int("year"),
            format = root.string("format"),
            status = root.string("status"),
            episodes = root.int("episodes"),
            episodesAvailable = root.bool("episodesAvailable") ?: false,
            score = root.int("score"),
            popularity = root.int("popularity"),
            genres = root.strings("genres"),
            isAdult = root.bool("isAdult"),
            visibility = parseVisibility(root.requiredString("visibility")),
        )
    }

    fun parseMedia(raw: ByteArray): MediaIndexMedia {
        val root = parseObject(raw, "media record")
        require(root.requiredString("kind") == "ANIME") { "The media record is not an anime." }
        val ids = root.requiredObject("ids")
        val episodes = root.requiredObject("episodes")
        val provenance = root.requiredObject("provenance")
        val images = (root["images"] as? JsonObject).orEmpty()
            .mapNotNull { (key, value) ->
                val image = value as? JsonObject ?: return@mapNotNull null
                val parsed = runCatching {
                    MediaIndexImage(
                        url = MediaIndexContract.requireHttpUrl(image.requiredString("url"), "image"),
                        source = image.requiredString("source"),
                        kind = image.requiredString("kind"),
                        color = image.string("color"),
                        attribution = image.string("attribution"),
                        permission = image.string("permission"),
                    )
                }.getOrNull() ?: return@mapNotNull null
                key to parsed
            }
            .toMap()
        val relations = root.array("relations").orEmpty().mapNotNull { element ->
            val relation = element as? JsonObject ?: return@mapNotNull null
            val relationIds = relation.requiredObject("ids")
            val anilist = relationIds.long("anilist") ?: return@mapNotNull null
            MediaIndexRelation(
                relationType = relation.string("relationType") ?: "RELATED",
                kind = relation.string("kind") ?: "UNKNOWN",
                anilistId = anilist,
                malId = relationIds.long("mal"),
                mediaKey = relation.string("mediaKey"),
                resolved = relation.bool("resolved") ?: false,
                name = relation.string("name"),
                node = relation["node"] as? JsonObject,
            )
        }
        val recommendations = root.array("recommendations").orEmpty().mapNotNull { element ->
            val recommendation = element as? JsonObject ?: return@mapNotNull null
            val recommendationIds = recommendation.requiredObject("ids")
            val anilist = recommendationIds.long("anilist") ?: return@mapNotNull null
            MediaIndexRecommendation(
                anilistId = anilist,
                mediaKey = recommendation.string("mediaKey"),
                resolved = recommendation.bool("resolved") ?: false,
                card = recommendation["card"] as? JsonObject,
            )
        }
        val trailer = root["trailer"] as? JsonObject
        val nextAiring = root["nextAiringEpisode"] as? JsonObject
        return MediaIndexMedia(
            schemaVersion = root.requiredString("schemaVersion"),
            mediaKey = root.requiredString("mediaKey"),
            ids = MediaIndexIds(
                anilist = ids.requiredLong("anilist"),
                mal = ids.long("mal"),
                tmdb = ids.long("tmdb"),
                kitsu = ids.long("kitsu"),
                anidb = ids.long("anidb"),
                simkl = ids.long("simkl"),
                tvdb = ids.long("tvdb"),
                bangumi = ids.long("bangumi"),
            ),
            titles = parseTitles(root.requiredObject("titles")),
            synopsis = (root["synopsis"] as? JsonObject)?.string("text"),
            format = root.string("format"),
            status = root.string("status"),
            season = root.string("season"),
            seasonYear = root.int("seasonYear"),
            declaredEpisodes = episodes.int("declared"),
            episodesAvailable = episodes.bool("available") ?: false,
            durationMinutes = root.int("durationMinutes"),
            genres = root.strings("genres"),
            tags = root.array("tags").orEmpty().mapNotNull { element ->
                val tag = element as? JsonObject ?: return@mapNotNull null
                MediaIndexTag(
                    name = tag.string("name") ?: return@mapNotNull null,
                    rank = tag.int("rank"),
                    spoiler = tag.bool("spoiler") ?: false,
                )
            },
            score = (root["score"] as? JsonObject)?.let { score ->
                MediaIndexScore(
                    value = score.double("value") ?: return@let null,
                    scale = score.int("scale") ?: return@let null,
                    source = score.string("source") ?: return@let null,
                )
            },
            popularity = root.int("popularity"),
            isAdult = root.bool("isAdult"),
            visibility = parseVisibility(root.requiredString("visibility")),
            countryOfOrigin = root.string("countryOfOrigin"),
            startDate = parseDate(root["startDate"] as? JsonObject),
            endDate = parseDate(root["endDate"] as? JsonObject),
            studios = root.array("studios").orEmpty().mapNotNull { element ->
                val studio = element as? JsonObject ?: return@mapNotNull null
                MediaIndexStudio(
                    id = studio.long("id") ?: return@mapNotNull null,
                    name = studio.string("name") ?: return@mapNotNull null,
                    animation = studio.bool("animation"),
                )
            },
            images = images,
            relations = relations,
            recommendations = recommendations,
            series = root.strings("series"),
            seriesIds = root.array("seriesIds").orEmpty().mapNotNull { (it as? JsonPrimitive)?.longOrNull },
            trailerSite = trailer?.string("site"),
            trailerId = trailer?.string("id"),
            nextAiringEpisode = nextAiring?.int("episode"),
            nextAiringAt = nextAiring?.long("airingAt"),
            meanScore = root.int("meanScore"),
            favourites = root.int("favourites"),
            provenanceSource = provenance.string("source") ?: "",
        )
    }

    fun parseEpisodeList(raw: ByteArray): MediaIndexEpisodeList {
        val root = parseObject(raw, "episode list")
        require(root.requiredString("kind") == "ANIME") { "The episode list is not for an anime." }
        val provenance = root["provenance"] as? JsonObject
        return MediaIndexEpisodeList(
            schemaVersion = root.requiredString("schemaVersion"),
            mediaKey = root.requiredString("mediaKey"),
            availability = root.requiredString("availability"),
            episodes = root.requiredArray("episodes").mapNotNull { element ->
                val episode = element as? JsonObject ?: return@mapNotNull null
                val still = episode["still"] as? JsonObject
                MediaIndexEpisode(
                    number = episode.int("number") ?: return@mapNotNull null,
                    title = episode.string("title"),
                    synopsis = episode.string("synopsis"),
                    airDate = episode.string("airDate"),
                    runtimeMinutes = episode.int("runtimeMinutes"),
                    rating = episode.double("rating"),
                    still = still?.string("url")?.let {
                        MediaIndexContract.requireHttpUrl(it, "episode still")
                    },
                    source = episode.string("source") ?: "",
                )
            },
            provenanceSource = provenance?.string("source") ?: "",
        )
    }

    fun parseSearchShard(raw: ByteArray): MediaIndexSearchShard {
        val root = parseObject(raw, "search shard")
        return MediaIndexSearchShard(
            schemaVersion = root.requiredString("schemaVersion"),
            bucket = root.requiredString("bucket"),
            rows = root.requiredArray("rows").mapNotNull { element ->
                val row = element as? JsonObject ?: return@mapNotNull null
                MediaIndexSearchRow(
                    mediaKey = row.requiredString("mediaKey"),
                    names = row.strings("names")
                        .map(MediaIndexContract::normalizeSearch)
                        .filter(String::isNotBlank)
                        .distinct(),
                    visibility = parseVisibility(row.requiredString("visibility")),
                )
            },
        )
    }

    fun parseIdShard(raw: ByteArray): MediaIndexIdShard {
        val root = parseObject(raw, "id shard")
        require(root.requiredString("kind") == "ANIME") { "The id shard is not for anime." }
        val ids = root.requiredObject("ids").mapNotNull { (key, value) ->
            val id = key.toLongOrNull() ?: return@mapNotNull null
            val mediaKey = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            id to mediaKey
        }.toMap()
        return MediaIndexIdShard(
            schemaVersion = root.requiredString("schemaVersion"),
            provider = root.requiredString("provider"),
            shard = root.requiredInt("shard"),
            ids = ids,
        )
    }

    fun parseAiring(raw: ByteArray): List<MediaIndexAiring> {
        val root = parseArray(raw, "airing index")
        return root.mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val id = entry.long("id") ?: return@mapNotNull null
            val episode = entry.int("next_episode") ?: return@mapNotNull null
            val airingAt = parseInstant(entry.string("next_airing_at")) ?: return@mapNotNull null
            MediaIndexAiring(id, episode, airingAt)
        }
    }

    fun parseBackdrops(raw: ByteArray): MediaIndexBackdrops {
        val root = parseObject(raw, "backdrops index")
        val titles = root["titles"] as? JsonObject ?: return MediaIndexBackdrops(emptyMap())
        return MediaIndexBackdrops(
            titles.mapNotNull { (key, value) ->
                val id = key.toLongOrNull() ?: return@mapNotNull null
                val url = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                id to url
            }.toMap(),
        )
    }

    fun parseSchedule(raw: ByteArray): List<MediaIndexScheduleEntry> {
        val root = parseArray(raw, "schedule month")
        return root.mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            MediaIndexScheduleEntry(
                anilistId = entry.long("id") ?: return@mapNotNull null,
                episode = entry.int("episode") ?: return@mapNotNull null,
                airingAt = entry.long("airingAt") ?: return@mapNotNull null,
                english = entry.string("english"),
                romaji = entry.string("romaji"),
                cover = entry.string("cover")?.let {
                    MediaIndexContract.requireHttpUrl(it, "schedule cover")
                },
                format = entry.string("format"),
                year = entry.int("year"),
            )
        }
    }

    fun parseInstant(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(value).toEpochSecond()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun parseTitles(root: JsonObject): MediaIndexTitles = MediaIndexTitles(
        english = root.string("english"),
        romaji = root.string("romaji"),
        native = root.string("native"),
        display = root.string("display"),
        synonyms = root.array("synonyms").orEmpty().mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> element.string("value")
                else -> null
            }
        }.filter(String::isNotBlank),
    )

    private fun parseDate(root: JsonObject?): MediaIndexDate? {
        if (root == null) return null
        val year = root.int("year") ?: return null
        return MediaIndexDate(year = year, month = root.int("month"), day = root.int("day"))
    }

    private fun parseCounts(root: JsonObject): MediaIndexCounts = MediaIndexCounts(
        media = root.requiredInt("media"),
        episodeLists = root.requiredInt("episodeLists"),
        episodes = root.requiredInt("episodes"),
        relations = root.requiredInt("relations"),
        adult = root.requiredInt("adult"),
        auxFiles = root.requiredInt("auxFiles"),
    )

    private fun parseVisibility(value: String): MediaIndexVisibility = when (value) {
        "general" -> MediaIndexVisibility.GENERAL
        "adult" -> MediaIndexVisibility.ADULT
        "unknown-conservative" -> MediaIndexVisibility.UNKNOWN_CONSERVATIVE
        else -> throw MediaIndexException("Unknown Media Index visibility '$value'.")
    }

    private fun JsonObject.requiredFiles(): List<MediaIndexFileRef> =
        requiredArray("files").map { element ->
            (element as? JsonObject)?.requiredFile()
                ?: throw MediaIndexException("A release file entry is not an object.")
        }

    private fun JsonObject.requiredFile(): MediaIndexFileRef = MediaIndexFileRef(
        path = requiredString("path"),
        bytes = requiredLong("bytes"),
        sha256 = requiredString("sha256"),
    )

    private fun parseObject(raw: ByteArray, context: String): JsonObject {
        val element = try {
            json.parseToJsonElement(raw.toString(Charsets.UTF_8))
        } catch (failure: Exception) {
            throw MediaIndexException("The $context is not valid JSON.", failure)
        }
        return element as? JsonObject ?: throw MediaIndexException("The $context is not a JSON object.")
    }

    private fun parseArray(raw: ByteArray, context: String): JsonArray {
        val element = try {
            json.parseToJsonElement(raw.toString(Charsets.UTF_8))
        } catch (failure: Exception) {
            throw MediaIndexException("The $context is not valid JSON.", failure)
        }
        return element as? JsonArray ?: throw MediaIndexException("The $context is not a JSON array.")
    }

    private fun JsonObject.requiredObject(key: String): JsonObject =
        this[key] as? JsonObject ?: throw MediaIndexException("The document is missing the '$key' object.")

    private fun JsonObject.requiredArray(key: String): JsonArray =
        this[key] as? JsonArray ?: throw MediaIndexException("The document is missing the '$key' array.")

    private fun JsonObject.requiredString(key: String): String =
        string(key)?.takeIf(String::isNotBlank)
            ?: throw MediaIndexException("The document is missing the '$key' string.")

    private fun JsonObject.requiredLong(key: String): Long =
        long(key) ?: throw MediaIndexException("The document is missing the '$key' number.")

    private fun JsonObject.requiredInt(key: String): Int =
        int(key) ?: throw MediaIndexException("The document is missing the '$key' number.")

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.strings(key: String): List<String> =
        array(key).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
}