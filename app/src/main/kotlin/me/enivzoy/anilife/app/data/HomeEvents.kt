package me.enivzoy.anilife.app.data

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import me.enivzoy.anilife.core.model.AnimeCard
import me.enivzoy.anilife.core.net.AniListClient
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Flow
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val EVENT_INDEX_URL = "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/home/events.json"
internal const val CHINESE_TITLES_URL = "https://raw.githubusercontent.com/soruly/anilist-chinese/master/anilist-chinese.json"
internal const val MAX_EVENTS = 50
internal const val MAX_EVENT_CARDS = 50
internal const val MAX_EVENT_TITLE = 120
private val eventLogger = KotlinLogging.logger {}

internal data class HomeEvent(
    val id: String, val title: String, val start: LocalDate, val end: LocalDate,
    val country: String?, val limit: Int?, val ids: List<Long>?, val chineseTitles: Boolean,
) {
    fun active(today: LocalDate): Boolean = today >= start && today <= end
}

private fun JsonObject.stringField(name: String): String {
    val value = this[name] as? JsonPrimitive ?: error("Missing $name")
    require(value.isString) { "Invalid $name" }
    return value.content
}
private fun JsonObject.booleanField(name: String, default: Boolean): Boolean {
    val value = this[name] ?: return default
    return (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: error("Invalid $name")
}
private fun safeText(value: String, max: Int): Boolean =
    value.isNotBlank() && value.length <= max && value == value.trim() && value.none { it.isISOControl() }
private fun parseDate(value: String): LocalDate {
    require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) { "Invalid date" }
    return LocalDate.parse(value)
}

/** Unknown fields are ignored so newer indexes remain readable by older clients. */
internal fun parseHomeEvents(text: String): List<HomeEvent> {
    val root = Json.parseToJsonElement(text) as? JsonObject ?: error("Invalid event index")
    val enabled = root.booleanField("enabled", true)
    val events = root["events"] as? JsonArray ?: error("Missing events")
    require(events.size <= MAX_EVENTS) { "Too many events" }
    val seen = mutableSetOf<String>()
    val parsed = events.map { item ->
        val obj = item as? JsonObject ?: error("Invalid event")
        val id = obj.stringField("id")
        require(id.matches(Regex("[a-z0-9]+(?:-[a-z0-9]+)*")) && id.length <= 64 && seen.add(id)) { "Invalid or duplicate event id" }
        val title = obj.stringField("title")
        require(safeText(title, MAX_EVENT_TITLE)) { "Invalid event title" }
        val start = parseDate(obj.stringField("start"))
        val end = parseDate(obj.stringField("end"))
        require(start <= end) { "Invalid event date range" }
        val chinese = obj.booleanField("chineseTitles", false)
        val eventEnabled = obj.booleanField("enabled", true)
        val event = when (obj.stringField("mode")) {
            "country" -> {
                val country = obj.stringField("country")
                require(country.matches(Regex("[A-Z]{2}"))) { "Invalid country" }
                val value = obj["limit"] as? JsonPrimitive ?: error("Missing limit")
                val limit = value.takeUnless { it.isString }?.intOrNull ?: error("Invalid limit")
                require(limit in 1..MAX_EVENT_CARDS) { "Invalid limit" }
                HomeEvent(id, title, start, end, country, limit, null, chinese)
            }
            "ids" -> {
                val values = obj["ids"] as? JsonArray ?: error("Missing ids")
                require(values.size <= MAX_EVENT_CARDS) { "Too many ids" }
                val ids = values.map { value ->
                    val number = (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: error("Invalid id")
                    require(number in 1..Int.MAX_VALUE.toLong()) { "Invalid id" }
                    number
                }
                require(ids.distinct().size == ids.size) { "Duplicate ids" }
                HomeEvent(id, title, start, end, null, null, ids, chinese)
            }
            else -> error("Invalid event mode")
        }
        event.takeIf { eventEnabled }
    }
    return if (enabled) parsed.filterNotNull() else emptyList()
}

internal data class EventRow(val event: HomeEvent, val cards: List<AnimeCard>)

private val eventClient by lazy { AniListClient() }

internal class HomeEventService(
    private val fetch: suspend (String, Int) -> String = ::fetchEventJson,
    private val countryCards: suspend (String, Int) -> List<AnimeCard> = { country, limit -> eventClient.eventCountryCards(country, limit) },
    private val idCards: suspend (List<Long>) -> List<AnimeCard> = { ids -> eventClient.eventCardsByIds(ids) },
) {
    private var indexText: String? = null
    private var indexValue: List<HomeEvent>? = null
    private var chineseTitlesText: String? = null
    private var chineseTitlesValue: Map<Long, String> = emptyMap()

    suspend fun index(): List<HomeEvent> {
        val text = fetch(EVENT_INDEX_URL, 64 * 1024)
        if (text != indexText) {
            val parsed = parseHomeEvents(text)
            indexText = text
            indexValue = parsed
        }
        return indexValue.orEmpty()
    }

    suspend fun row(event: HomeEvent, strict: Boolean): EventRow? {
        val cards = if (event.ids != null) {
            if (event.ids.isEmpty()) return null
            val byId = idCards(event.ids).associateBy { it.id }
            event.ids.mapNotNull(byId::get)
        } else countryCards(event.country!!, event.limit!!).take(event.limit)
        val filtered = cards.filter { !it.isAdult && (!strict || it.genres.none { genre -> genre.equals("Ecchi", true) }) }.distinctBy { it.id }
        if (filtered.isEmpty()) return null
        val titles = if (event.chineseTitles) try {
            val wanted = filtered.mapTo(mutableSetOf()) { it.id }
            val text = fetch(CHINESE_TITLES_URL, 4 * 1024 * 1024)
            if (text != chineseTitlesText) {
                val parsed = parseChineseTitles(text)
                chineseTitlesText = text
                chineseTitlesValue = parsed
            }
            chineseTitlesValue.filterKeys { it in wanted }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            eventLogger.warn(failure) { "Event Chinese title lookup failed; using default titles" }
            emptyMap()
        } else emptyMap()
        return EventRow(event, filtered.map { card -> titles[card.id]?.let { card.copy(title = it) } ?: card })
    }
}

internal fun parseChineseTitles(text: String): Map<Long, String> {
    val entries = Json.parseToJsonElement(text) as? JsonArray ?: error("Invalid Chinese titles")
    return entries.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val id = (obj["id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
        val title = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
        if (safeText(title, MAX_EVENT_TITLE)) id to title else null
    }.toMap()
}

internal fun parseChineseTitles(text: String, wanted: Set<Long>): Map<Long, String> =
    parseChineseTitles(text).filterKeys { it in wanted }

private class LimitedBody(private val maxBytes: Int) : HttpResponse.BodySubscriber<ByteArray> {
    private val result = CompletableFuture<ByteArray>()
    private val bytes = ByteArrayOutputStream()
    private lateinit var subscription: Flow.Subscription
    override fun getBody(): CompletionStage<ByteArray> = result
    override fun onSubscribe(value: Flow.Subscription) { subscription = value; value.request(1) }
    override fun onNext(items: List<ByteBuffer>) {
        try {
            for (item in items) {
                if (item.remaining() > maxBytes - bytes.size()) error("Response exceeds size limit")
                val data = ByteArray(item.remaining()); item.get(data); bytes.write(data)
            }
            subscription.request(1)
        } catch (failure: Exception) { subscription.cancel(); result.completeExceptionally(failure) }
    }
    override fun onError(error: Throwable) { result.completeExceptionally(error) }
    override fun onComplete() { result.complete(bytes.toByteArray()) }
}

private data class CachedEventBody(val body: String, val etag: String?, val lastModified: String?, val fetchedAt: Long)

private const val CHINESE_TITLES_FRESH_MS = 6 * 60 * 60_000L
private val eventHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
private val eventBodies = ConcurrentHashMap<String, CachedEventBody>()

private suspend fun fetchEventJson(url: String, maxBytes: Int): String {
    require(url == EVENT_INDEX_URL || url == CHINESE_TITLES_URL)
    val cached = eventBodies[url]
    if (url == CHINESE_TITLES_URL && cached != null &&
        System.currentTimeMillis() - cached.fetchedAt < CHINESE_TITLES_FRESH_MS) {
        return cached.body
    }
    val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
        .header("Accept", "application/json").header("User-Agent", "AniLife/1.0")
        .apply {
            cached?.etag?.let { header("If-None-Match", it) }
            cached?.lastModified?.let { header("If-Modified-Since", it) }
        }
        .GET().build()
    val response = withTimeoutOrNull(25_000) {
        suspendCancellableCoroutine<HttpResponse<ByteArray>> { continuation ->
            val future = eventHttp.sendAsync(request) { LimitedBody(maxBytes) }
            continuation.invokeOnCancellation { future.cancel(true) }
            future.whenComplete { value, error ->
                if (error != null) continuation.resumeWithException(error) else continuation.resume(value)
            }
        }
    } ?: error("Event source request timed out")
    if (response.statusCode() == 304 && cached != null) {
        eventBodies[url] = cached.copy(fetchedAt = System.currentTimeMillis())
        return cached.body
    }
    check(response.statusCode() == 200) { "HTTP ${response.statusCode()} from event source" }
    val body = response.body().toString(Charsets.UTF_8)
    eventBodies[url] = CachedEventBody(
        body = body,
        etag = response.headers().firstValue("ETag").orElse(null),
        lastModified = response.headers().firstValue("Last-Modified").orElse(null),
        fetchedAt = System.currentTimeMillis(),
    )
    return body
}