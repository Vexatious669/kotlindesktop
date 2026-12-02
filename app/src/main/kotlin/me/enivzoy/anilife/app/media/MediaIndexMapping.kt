package me.enivzoy.anilife.app.media

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import me.enivzoy.anilife.core.model.AnimeCard
import me.enivzoy.anilife.core.model.AnimeDetail
import me.enivzoy.anilife.core.model.NextAiring

internal fun MediaIndexVisibility.allowedFor(showAdult: Boolean): Boolean =
    if (showAdult) this == MediaIndexVisibility.ADULT else this == MediaIndexVisibility.GENERAL

internal fun strictAllows(genres: List<String>, strict: Boolean): Boolean =
    !strict || genres.none { it.equals("Ecchi", ignoreCase = true) }

internal fun MediaIndexRow.allowedFor(showAdult: Boolean, strict: Boolean): Boolean =
    visibility.allowedFor(showAdult) &&
        (showAdult || isAdult != true) &&
        strictAllows(genres, strict)

internal fun MediaIndexMedia.allowedFor(showAdult: Boolean, strict: Boolean): Boolean =
    visibility.allowedFor(showAdult) &&
        (showAdult || isAdult != true) &&
        strictAllows(genres, strict)

internal fun AnimeCard.visible(showAdult: Boolean, strict: Boolean): Boolean =
    if (showAdult) isAdult else !isAdult && strictAllows(genres, strict)

internal fun MediaIndexRow.toAnimeCard(
    titleLanguage: String,
    banner: String? = null,
    nextAiring: NextAiring? = null,
): AnimeCard = AnimeCard(
    id = anilistId,
    title = titles.pick(titleLanguage),
    titleRomaji = titles.romaji,
    titleEnglish = titles.english,
    titleNative = titles.native,
    malId = null,
    cover = poster?.url,
    color = poster?.color,
    banner = banner,
    format = format,
    status = status,
    episodes = episodes,
    score = score?.toDouble(),
    year = year,
    season = null,
    genres = genres,
    nextAiring = nextAiring,
    isAdult = visibility.potentiallyAdult || isAdult == true,
    aliases = buildList {
        titles.native?.takeIf(String::isNotBlank)?.let(::add)
    },
)

internal fun MediaIndexMedia.toAnimeCard(
    titleLanguage: String,
    backdrop: String? = null,
    nextAiring: NextAiring? = null,
): AnimeCard {
    val recordNextAiring = nextAiring ?: nextAiringEpisode?.let { episode ->
        nextAiringAt?.let { airingAt -> NextAiring(episode, airingAt) }
    }
    return AnimeCard(
        id = ids.anilist,
        title = titles.pick(titleLanguage),
        titleRomaji = titles.romaji,
        titleEnglish = titles.english,
        titleNative = titles.native,
        malId = ids.mal,
        cover = images["poster"]?.url,
        color = images["poster"]?.color,
        banner = images["banner"]?.url ?: backdrop,
        format = format,
        status = status,
        episodes = declaredEpisodes,
        score = score?.normalisedScore() ?: meanScore?.toDouble(),
        year = seasonYear ?: startDate?.year,
        season = season,
        genres = genres,
        nextAiring = recordNextAiring,
        isAdult = visibility.potentiallyAdult || isAdult == true,
        aliases = buildList {
            titles.native?.takeIf(String::isNotBlank)?.let(::add)
            titles.synonyms.forEach { synonym -> if (synonym.isNotBlank()) add(synonym) }
        }.distinct(),
    )
}

internal fun MediaIndexMedia.toAnimeDetail(
    titleLanguage: String,
    backdrop: String? = null,
    visible: (AnimeCard) -> Boolean,
): AnimeDetail {
    val poster = images["poster"]
    val banner = images["banner"]?.url ?: backdrop
    val logo = images["logo"]?.url
    val relations = relations.mapNotNull { relation ->
        if (relation.kind != "ANIME") return@mapNotNull null
        val node = relation.node ?: return@mapNotNull null
        val card = inlineCard(node, titleLanguage, conservativeAdult = true) ?: return@mapNotNull null
        if (card.id != relation.anilistId) return@mapNotNull null
        if (card.id == ids.anilist || !visible(card)) return@mapNotNull null
        AnimeDetail.Relation(kind = relation.relationType, anime = card)
    }.distinctBy { it.anime.id }
    val recommendations = recommendations.mapNotNull { recommendation ->
        val card = recommendation.card?.let { inlineCard(it, titleLanguage, conservativeAdult = true) }
            ?: return@mapNotNull null
        if (card.id != recommendation.anilistId) return@mapNotNull null
        if (card.id == ids.anilist || !visible(card)) return@mapNotNull null
        card
    }.distinctBy { it.id }
    return AnimeDetail(
        id = ids.anilist,
        malId = ids.mal,
        title = titles.pick(titleLanguage),
        titleRomaji = titles.romaji,
        titleEnglish = titles.english,
        titleNative = titles.native,
        synonyms = titles.synonyms,
        description = synopsis,
        duration = durationMinutes,
        source = null,
        studios = studios.filter { it.animation != false }.map(MediaIndexStudio::name)
            .ifEmpty { studios.map(MediaIndexStudio::name) },
        startDate = MediaIndexContract.formatPartialDate(startDate),
        endDate = MediaIndexContract.formatPartialDate(endDate),
        trailer = if (trailerSite != null && trailerId != null) {
            AnimeDetail.Trailer(trailerSite, trailerId)
        } else {
            null
        },
        relations = relations,
        recommendations = recommendations,
        characters = emptyList(),
        tags = tags.map(MediaIndexTag::name),
        logo = logo,
        cover = poster?.url,
        color = poster?.color,
        banner = banner,
        format = format,
        status = status,
        episodes = declaredEpisodes,
        score = score?.normalisedScore() ?: meanScore?.toDouble(),
        year = seasonYear ?: startDate?.year,
        season = season,
        genres = genres,
        nextAiring = nextAiringEpisode?.let { episode ->
            nextAiringAt?.let { airingAt -> NextAiring(episode, airingAt) }
        },
        isAdult = visibility.potentiallyAdult || isAdult == true,
    )
}

/**
 * Relation nodes and recommendation cards are small AniList-shaped objects embedded in a media
 * record. They are not a second catalogue and must never invent an id.
 */
internal fun inlineCard(root: JsonObject, titleLanguage: String, conservativeAdult: Boolean): AnimeCard? {
    val id = root.long("id") ?: return null
    if (id <= 0) return null
    val title = root["title"] as? JsonObject
    val english = title?.string("english")
    val romaji = title?.string("romaji")
    val native = title?.string("native")
    val preferred = title?.string("userPreferred")
    val chosen = when (titleLanguage) {
        "romaji" -> romaji ?: preferred ?: english ?: native
        "native" -> native ?: preferred ?: romaji ?: english
        else -> english ?: preferred ?: romaji ?: native
    } ?: "Untitled"
    val coverImage = root["coverImage"] as? JsonObject
    val cover = coverImage?.string("extraLarge")
        ?: coverImage?.string("large")
        ?: root.string("poster")
    val malId = root.long("idMal")
    val averageScore = root.int("averageScore") ?: root.int("meanScore")
    val year = root.int("seasonYear") ?: root.int("year")
    val isAdult = root.bool("isAdult") ?: conservativeAdult
    return AnimeCard(
        id = id,
        title = chosen,
        titleRomaji = romaji,
        titleEnglish = english,
        titleNative = native,
        malId = malId,
        cover = cover,
        color = coverImage?.string("color"),
        banner = root.string("bannerImage"),
        format = root.string("format"),
        status = root.string("status"),
        episodes = root.int("episodes"),
        score = averageScore?.toDouble(),
        year = year,
        season = root.string("season"),
        genres = root.strings("genres"),
        nextAiring = null,
        isAdult = isAdult,
        aliases = buildList {
            native?.takeIf(String::isNotBlank)?.let(::add)
            root.strings("synonyms").forEach { synonym -> if (synonym.isNotBlank()) add(synonym) }
        }.distinct(),
    )
}

internal fun MediaIndexScore.normalisedScore(): Double = when (scale) {
    100 -> value
    10 -> value * 10.0
    1 -> value * 100.0
    else -> if (scale > 0) value / scale * 100.0 else value
}

internal fun MediaIndexAiring.toNextAiring(): NextAiring = NextAiring(nextEpisode, nextAiringAt)

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.strings(key: String): List<String> =
    (this[key] as? kotlinx.serialization.json.JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

private fun kotlinx.serialization.json.JsonArray?.orEmpty(): kotlinx.serialization.json.JsonArray =
    this ?: kotlinx.serialization.json.JsonArray(emptyList())