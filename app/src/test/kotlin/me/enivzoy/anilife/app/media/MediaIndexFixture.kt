package me.enivzoy.anilife.app.media

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path

/**
 * Builds a small, self-consistent v1 release in a temporary directory. Every hash and byte count
 * is computed from the bytes that are actually written, so the test exercises the same verification
 * path as the CDN.
 */
internal class MediaIndexFixture private constructor(
    val root: Path,
    val releaseId: String,
    val pointerBytes: ByteArray,
    val mediaRows: List<MediaIndexRow>,
) {
    fun transport(): MediaIndexTransport = FileMediaIndexTransport(root)

    fun cache(): MediaIndexCache = MediaIndexCache(root.resolveSibling("cache-${System.nanoTime()}"))

    companion object {
        const val RELEASE_ID = "rel-0123456789abcdef"
        const val GENERATED_AT = "2026-11-17T00:00:00Z"
        const val CONTENT_HASH = "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        fun build(root: Path): MediaIndexFixture {
            Files.createDirectories(root)
            val releaseRoot = root.resolve("releases/$RELEASE_ID")
            Files.createDirectories(releaseRoot)

            fun write(path: String, bytes: ByteArray): MediaIndexFileRef {
                val target = MediaIndexContract.resolveWithin(releaseRoot, path)
                Files.createDirectories(target.parent)
                Files.write(target, bytes)
                return MediaIndexFileRef(path, bytes.size.toLong(), MediaIndexContract.sha256Hex(bytes))
            }

            fun writeJson(path: String, value: JsonElement): MediaIndexFileRef =
                write(path, value.toString().toByteArray(Charsets.UTF_8))

            val rows = listOf(
                row(
                    key = "al-1",
                    id = 1,
                    english = "Cowboy Bebop",
                    romaji = "Cowboy Bebop",
                    native = "カウボーイビバップ",
                    synonyms = listOf("Cowboy Bebop"),
                    genres = listOf("Action", "Sci-Fi"),
                    visibility = "general",
                    isAdult = false,
                    year = 1998,
                    format = "TV",
                    episodes = 26,
                    episodesAvailable = true,
                    score = 86,
                    popularity = 474_676,
                ),
                row(
                    key = "al-2",
                    id = 2,
                    english = "Cowboy Bebop: The Movie",
                    romaji = "Cowboy Bebop: Tengoku no Tobira",
                    native = "カウボーイビバップ 天国の扉",
                    synonyms = listOf("Cowboy Bebop Movie"),
                    genres = listOf("Action", "Drama"),
                    visibility = "general",
                    isAdult = false,
                    year = 2001,
                    format = "MOVIE",
                    episodes = 1,
                    episodesAvailable = false,
                    score = 82,
                    popularity = 85_533,
                ),
                row(
                    key = "al-3",
                    id = 3,
                    english = "Adult Test",
                    romaji = "Adult Test",
                    native = null,
                    synonyms = emptyList(),
                    genres = listOf("Hentai"),
                    visibility = "adult",
                    isAdult = true,
                    year = 2020,
                    format = "ONA",
                    episodes = 1,
                    episodesAvailable = false,
                    score = 70,
                    popularity = 1_000,
                ),
                row(
                    key = "al-4",
                    id = 4,
                    english = "Kana Test",
                    romaji = "Kana Test",
                    native = "かなテスト",
                    synonyms = emptyList(),
                    genres = listOf("Slice of Life", "Ecchi"),
                    visibility = "general",
                    isAdult = false,
                    year = 2024,
                    format = "TV",
                    episodes = 12,
                    episodesAvailable = false,
                    score = 75,
                    popularity = 2_000,
                ),
            )

            val home = buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("generatedAt", GENERATED_AT)
                put("rows", buildJsonObject {
                    listOf("spotlight", "trending", "popular", "topRated", "season", "newest", "upcoming", "movies")
                        .forEach { key ->
                            put(key, buildJsonArray { rows.forEach { add(compactRow(it)) } })
                        }
                })
            }
            val homeRef = writeJson("catalog/home.json", home)
            val browse = buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("generatedAt", GENERATED_AT)
                put("rows", buildJsonArray { rows.forEach { add(compactRow(it)) } })
            }
            val browseRef = writeJson("catalog/browse.json", browse)
            val catalogRef = writeJson("catalog/00.json", buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("generatedAt", GENERATED_AT)
                put("rows", JsonArray(emptyList()))
            })

            val searchBuckets = mapOf(
                "c" to listOf("al-1", "al-2"),
                "a" to listOf("al-3"),
                "k" to listOf("al-4"),
                "other-0" to listOf("al-4"),
            )
            val searchRefs = searchBuckets.flatMap { (bucket, keys) ->
                buildList {
                    add(writeJson("search/universal/$bucket.json", searchShard(bucket, keys, rows)))
                }
            }

            val mediaRefs = rows.map { media ->
                val record = mediaRecord(media, relations = if (media.anilistId == 1L) listOf(relation("al-2", 2, "SEQUEL")) else emptyList(),
                    recommendations = if (media.anilistId == 1L) listOf(recommendation("al-2", 2)) else emptyList())
                writeJson(MediaIndexContract.mediaRecordPath(media.mediaKey), record)
            }
            val episodeRef = writeJson(
                MediaIndexContract.episodeRecordPath("al-1"),
                episodeList("al-1", listOf(episode(1, "Asteroid Blues"), episode(2, "Stray Dog Strut"))),
            )

            val mediaBuckets = mediaRefs.groupBy { MediaIndexContract.bucketFor(it.path.substringAfterLast('/').removeSuffix(".json")) }
            val mediaManifestRefs = mediaBuckets.map { (bucket, refs) ->
                writeJson("manifests/media/$bucket.json", bucketManifest(bucket, refs))
            }
            val episodeBuckets = listOf(episodeRef).groupBy {
                MediaIndexContract.bucketFor(it.path.substringAfterLast('/').removeSuffix(".json"))
            }
            val episodeManifestRefs = episodeBuckets.map { (bucket, refs) ->
                writeJson("manifests/episodes/$bucket.json", bucketManifest(bucket, refs))
            }

            val anilistIds = writeJson("ids/anilist/anime/000.json", idShard("anilist", 0, mapOf(
                1L to "al-1", 2L to "al-2", 3L to "al-3", 4L to "al-4",
            )))
            val malIds = writeJson("ids/mal/anime/000.json", idShard("mal", 0, mapOf(
                1L to "al-1", 2L to "al-2", 3L to "al-3", 4L to "al-4",
            )))
            val malFar = writeJson("ids/mal/anime/001.json", idShard("mal", 1, mapOf(1500L to "al-5")))
            val ledger = writeJson("identity/ledger.json", buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("contract", MediaIndexContract.CONTRACT)
                put("entries", buildJsonArray {
                    rows.forEach { media ->
                        add(buildJsonObject {
                            put("mediaKey", media.mediaKey)
                            put("kind", "ANIME")
                            put("ids", buildJsonObject {
                                put("anilist", media.anilistId)
                                put("mal", media.anilistId)
                            })
                        })
                    }
                })
            })

            val backdrops = writeJson("backdrops.json", buildJsonObject {
                put("v", 1)
                put("titles", buildJsonObject {
                    put("1", "https://example.com/backdrop-1.jpg")
                    put("4", "https://example.com/backdrop-4.jpg")
                })
            })
            val airing = writeJson("airing.json", buildJsonArray {
                add(buildJsonObject {
                    put("id", 1)
                    put("title", "Cowboy Bebop")
                    put("next_episode", 3)
                    put("next_airing_at", "2026-12-04T12:00:00Z")
                })
            })
            val schedule = writeJson("schedule/2026-12.json", buildJsonArray {
                listOf(1L, 3L, 999L).forEachIndexed { index, id ->
                    add(buildJsonObject {
                        put("id", id)
                        put("episode", index + 1)
                        put("airingAt", 1_796_500_000L + index)
                        put("english", "Title $id")
                        put("romaji", "Title $id")
                        put("cover", "https://example.com/cover-$id.jpg")
                        put("format", "TV")
                        put("year", 2026)
                    })
                }
            })

            val counts = MediaIndexCounts(
                media = rows.size,
                episodeLists = 1,
                episodes = 2,
                relations = 1,
                adult = 1,
                auxFiles = 3,
            )
            val releaseManifest = buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("contract", MediaIndexContract.CONTRACT)
                put("releaseId", RELEASE_ID)
                put("generatedAt", GENERATED_AT)
                put("contentHash", CONTENT_HASH)
                put("counts", countsJson(counts))
                put("sources", buildJsonArray {
                    add(buildJsonObject {
                        put("name", "anilist")
                        put("status", "verified")
                        put("permitted", true)
                        put("permissionReference", JsonNull)
                        put("lastUpdated", JsonNull)
                    })
                })
                put("catalog", filesJson(listOf(catalogRef)))
                put("home", fileJson(homeRef))
                put("browse", fileJson(browseRef))
                put("search", filesJson(searchRefs))
                put("ids", filesJson(listOf(anilistIds, malIds, malFar)))
                put("aux", filesJson(listOf(backdrops, airing, schedule)))
                put("identity", buildJsonObject { put("ledger", fileJson(ledger)) })
                put("manifests", buildJsonObject {
                    put("media", filesJson(mediaManifestRefs))
                    put("episodes", filesJson(episodeManifestRefs))
                })
            }
            val manifestRef = writeJson("manifest.json", releaseManifest)
            val manifestBytes = Files.readAllBytes(releaseRoot.resolve("manifest.json"))
            val pointer = buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("contract", MediaIndexContract.CONTRACT)
                put("releaseId", RELEASE_ID)
                put("releaseManifest", "releases/$RELEASE_ID/manifest.json")
                put("contentHash", CONTENT_HASH)
                put("manifestSha256", MediaIndexContract.sha256Hex(manifestBytes))
                put("generatedAt", GENERATED_AT)
                put("publishedAt", GENERATED_AT)
                put("counts", countsJson(counts))
            }.toString().toByteArray(Charsets.UTF_8)
            Files.write(root.resolve("manifest.json"), pointer)
            check(manifestRef.path == "manifest.json")
            return MediaIndexFixture(root, RELEASE_ID, pointer, rows)
        }

        private fun row(
            key: String,
            id: Long,
            english: String?,
            romaji: String?,
            native: String?,
            synonyms: List<String>,
            genres: List<String>,
            visibility: String,
            isAdult: Boolean?,
            year: Int?,
            format: String?,
            episodes: Int?,
            episodesAvailable: Boolean,
            score: Int?,
            popularity: Int?,
        ): MediaIndexRow = MediaIndexRow(
            mediaKey = key,
            anilistId = id,
            titles = MediaIndexTitles(
                english = english,
                romaji = romaji,
                native = native,
                display = english ?: romaji ?: native,
                synonyms = synonyms,
            ),
            poster = MediaIndexPoster("https://example.com/cover-$id.jpg", "anilist", "#112233"),
            year = year,
            format = format,
            status = "FINISHED",
            episodes = episodes,
            episodesAvailable = episodesAvailable,
            score = score,
            popularity = popularity,
            genres = genres,
            isAdult = isAdult,
            visibility = when (visibility) {
                "adult" -> MediaIndexVisibility.ADULT
                "unknown-conservative" -> MediaIndexVisibility.UNKNOWN_CONSERVATIVE
                else -> MediaIndexVisibility.GENERAL
            },
        )

        private fun compactRow(row: MediaIndexRow): JsonObject = buildJsonObject {
            put("mediaKey", row.mediaKey)
            put("anilistId", row.anilistId)
            put("titles", buildJsonObject {
                put("english", row.titles.english)
                put("romaji", row.titles.romaji)
                put("native", row.titles.native)
                put("display", row.titles.display)
            })
            put("poster", row.poster?.let { poster ->
                buildJsonObject {
                    put("url", poster.url)
                    put("source", poster.source)
                    put("color", poster.color)
                }
            } ?: JsonNull)
            put("year", row.year)
            put("format", row.format)
            put("status", row.status)
            put("episodes", row.episodes)
            put("episodesAvailable", row.episodesAvailable)
            put("score", row.score)
            put("popularity", row.popularity)
            put("genres", buildJsonArray { row.genres.forEach { add(JsonPrimitive(it)) } })
            put("isAdult", row.isAdult)
            put("visibility", visibilityName(row.visibility))
        }

        private fun mediaRecord(
            row: MediaIndexRow,
            relations: List<JsonObject>,
            recommendations: List<JsonObject>,
        ): JsonObject = buildJsonObject {
            put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
            put("mediaKey", row.mediaKey)
            put("kind", "ANIME")
            put("ids", buildJsonObject {
                put("anilist", row.anilistId)
                put("mal", row.anilistId)
            })
            put("titles", buildJsonObject {
                put("english", row.titles.english)
                put("romaji", row.titles.romaji)
                put("native", row.titles.native)
                put("display", row.titles.display)
                put("synonyms", buildJsonArray {
                    row.titles.synonyms.forEach { add(buildJsonObject {
                        put("value", it)
                        put("language", JsonNull)
                        put("source", "anilist")
                    }) }
                })
            })
            put("synopsis", buildJsonObject {
                put("text", "Synopsis for ${row.titles.english ?: row.mediaKey}.")
                put("language", "en")
                put("source", "anilist")
                put("spoiler", false)
            })
            put("format", row.format)
            put("status", row.status)
            put("season", "SPRING")
            put("seasonYear", row.year)
            put("episodes", buildJsonObject {
                put("declared", row.episodes)
                put("available", row.episodesAvailable)
                put("numbering", "position")
            })
            put("durationMinutes", 24)
            put("genres", buildJsonArray { row.genres.forEach { add(JsonPrimitive(it)) } })
            put("tags", buildJsonArray {
                add(buildJsonObject {
                    put("name", "Space")
                    put("rank", 94)
                    put("spoiler", false)
                })
            })
            put("score", buildJsonObject {
                put("value", row.score ?: 0)
                put("scale", 100)
                put("source", "anilist")
            })
            put("popularity", row.popularity)
            put("isAdult", row.isAdult)
            put("visibility", visibilityName(row.visibility))
            put("countryOfOrigin", "JP")
            put("startDate", buildJsonObject {
                put("year", row.year)
                put("month", 4)
                put("day", 3)
            })
            put("endDate", JsonNull)
            put("studios", buildJsonArray {
                add(buildJsonObject {
                    put("id", 14)
                    put("name", "Sunrise")
                    put("animation", true)
                })
            })
            put("images", buildJsonObject {
                put("poster", buildJsonObject {
                    put("url", row.poster!!.url)
                    put("source", "anilist")
                    put("kind", "poster")
                    put("color", row.poster.color)
                    put("permission", "reference-only")
                })
                put("banner", buildJsonObject {
                    put("url", "https://example.com/banner-${row.anilistId}.jpg")
                    put("source", "anilist")
                    put("kind", "banner")
                    put("permission", "reference-only")
                })
                put("logo", buildJsonObject {
                    put("url", "https://example.com/logo-${row.anilistId}.png")
                    put("source", "tmdb")
                    put("kind", "logo")
                    put("permission", "reference-only")
                })
            })
            put("relations", JsonArray(relations))
            put("recommendations", JsonArray(recommendations))
            put("series", buildJsonArray { add(JsonPrimitive(row.mediaKey)) })
            put("seriesIds", buildJsonArray { add(JsonPrimitive(row.anilistId)) })
            put("trailer", buildJsonObject {
                put("site", "youtube")
                put("id", "trailer-${row.anilistId}")
            })
            put("nextAiringEpisode", if (row.anilistId == 1L) buildJsonObject {
                put("episode", 3)
                put("airingAt", 1_796_000_000L)
            } else JsonNull)
            put("meanScore", row.score)
            put("favourites", 100)
            put("provenance", buildJsonObject { put("source", "anilist+tmdb") })
        }

        private fun relation(key: String, id: Long, type: String): JsonObject = buildJsonObject {
            put("relationType", type)
            put("kind", "ANIME")
            put("ids", buildJsonObject {
                put("anilist", id)
                put("mal", id)
            })
            put("mediaKey", key)
            put("resolved", true)
            put("name", "Related $id")
            put("node", buildJsonObject {
                put("id", id)
                put("idMal", id)
                put("title", buildJsonObject {
                    put("english", "Related $id")
                    put("romaji", "Related $id")
                    put("native", "Related $id")
                    put("userPreferred", "Related $id")
                })
                put("poster", "https://example.com/related-$id.jpg")
                put("episodes", 1)
                put("format", "MOVIE")
                put("isAdult", false)
            })
        }

        private fun recommendation(key: String, id: Long): JsonObject = buildJsonObject {
            put("ids", buildJsonObject { put("anilist", id) })
            put("mediaKey", key)
            put("resolved", true)
            put("card", buildJsonObject {
                put("id", id)
                put("idMal", id)
                put("title", buildJsonObject {
                    put("english", "Recommendation $id")
                    put("romaji", "Recommendation $id")
                    put("native", "Recommendation $id")
                    put("userPreferred", "Recommendation $id")
                })
                put("coverImage", buildJsonObject {
                    put("large", "https://example.com/rec-$id.jpg")
                    put("extraLarge", "https://example.com/rec-$id.jpg")
                    put("color", "#445566")
                })
                put("bannerImage", "https://example.com/rec-banner-$id.jpg")
                put("averageScore", 80)
                put("isAdult", false)
                put("format", "TV")
                put("status", "FINISHED")
                put("episodes", 12)
                put("season", "SPRING")
                put("seasonYear", 2020)
                put("genres", buildJsonArray { add(JsonPrimitive("Action")) })
            })
        }

        private fun episodeList(key: String, episodes: List<JsonObject>): JsonObject = buildJsonObject {
            put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
            put("mediaKey", key)
            put("kind", "ANIME")
            put("availability", "AVAILABLE")
            put("numbering", "position")
            put("episodes", JsonArray(episodes))
            put("provenance", buildJsonObject {
                put("source", "tmdb+anizip")
                put("match", "HIGH")
            })
        }

        private fun episode(number: Int, title: String): JsonObject = buildJsonObject {
            put("number", number)
            put("title", title)
            put("synopsis", "Episode $number synopsis.")
            put("airDate", "1998-04-0$number")
            put("runtimeMinutes", 24)
            put("rating", 8.0)
            put("still", buildJsonObject {
                put("url", "https://example.com/still-$number.jpg")
                put("source", "tmdb")
            })
            put("source", "tmdb")
        }

        private fun bucketManifest(bucket: String, refs: List<MediaIndexFileRef>): JsonObject = buildJsonObject {
            put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
            put("bucket", bucket)
            put("files", buildJsonArray {
                refs.forEach { ref ->
                    val key = ref.path.substringAfterLast('/').removeSuffix(".json")
                    add(buildJsonObject {
                        put("key", key)
                        put("path", ref.path)
                        put("bytes", ref.bytes)
                        put("sha256", ref.sha256)
                    })
                }
            })
        }

        private fun searchShard(bucket: String, keys: List<String>, rows: List<MediaIndexRow>): JsonObject =
            buildJsonObject {
                put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
                put("bucket", bucket)
                put("rows", buildJsonArray {
                    keys.forEach { key ->
                        val row = rows.first { it.mediaKey == key }
                        val names = when (key) {
                            "al-1" -> listOf("cowboy bebop")
                            "al-2" -> listOf("cowboy bebop the movie", "cowboy bebop: tengoku no tobira")
                            "al-3" -> listOf("adult test")
                            "al-4" -> listOf("かなてすと", "kana test")
                            else -> listOf(key)
                        }
                        add(buildJsonObject {
                            put("mediaKey", key)
                            put("names", buildJsonArray { names.forEach { add(JsonPrimitive(it)) } })
                            put("visibility", visibilityName(row.visibility))
                        })
                    }
                })
            }

        private fun idShard(provider: String, shard: Int, ids: Map<Long, String>): JsonObject = buildJsonObject {
            put("schemaVersion", MediaIndexContract.SCHEMA_VERSION)
            put("provider", provider)
            put("kind", "ANIME")
            put("shard", shard)
            put("ids", buildJsonObject { ids.forEach { (id, key) -> put(id.toString(), key) } })
        }

        private fun countsJson(counts: MediaIndexCounts): JsonObject = buildJsonObject {
            put("media", counts.media)
            put("episodeLists", counts.episodeLists)
            put("episodes", counts.episodes)
            put("relations", counts.relations)
            put("adult", counts.adult)
            put("auxFiles", counts.auxFiles)
        }

        private fun fileJson(ref: MediaIndexFileRef): JsonObject = buildJsonObject {
            put("path", ref.path)
            put("bytes", ref.bytes)
            put("sha256", ref.sha256)
        }

        private fun filesJson(refs: List<MediaIndexFileRef>): JsonObject = buildJsonObject {
            put("files", buildJsonArray { refs.forEach { add(fileJson(it)) } })
        }

        private fun visibilityName(visibility: MediaIndexVisibility): String = when (visibility) {
            MediaIndexVisibility.GENERAL -> "general"
            MediaIndexVisibility.ADULT -> "adult"
            MediaIndexVisibility.UNKNOWN_CONSERVATIVE -> "unknown-conservative"
        }
    }
}