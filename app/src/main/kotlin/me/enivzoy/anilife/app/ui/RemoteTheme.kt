package me.enivzoy.anilife.app.ui

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.enivzoy.anilife.app.data.AppearanceEffect

private const val themeIndexRoot = "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/themes"
private const val holidayDirectoryApi = "https://api.github.com/repos/Enivzoy/extindex/contents/themes/holidays"
private val themeFilename = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.json")

internal fun isThemeFilename(file: String): Boolean =
    themeFilename.matches(file) && !file.contains("..")

internal fun holidayFileCandidates(file: String): List<String> {
    val candidates = linkedSetOf<String>()
    fun add(value: String) {
        if (isThemeFilename(value)) candidates.add(value)
    }
    add(file)
    add(file.replace('-', '_'))
    add(file.replace('_', '-'))
    add(file.lowercase(Locale.ROOT))
    add(file.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() })
    return candidates.toList()
}

internal fun normalizeThemeFilename(file: String): String = file
    .filterNot { Character.getType(it) == Character.FORMAT.toInt() }
    .lowercase(Locale.ROOT)
    .replace('_', '-')

internal fun matchHolidayFile(file: String, names: List<String>): String? {
    val wanted = normalizeThemeFilename(file)
    return names.firstOrNull { normalizeThemeFilename(it) == wanted }
}

internal enum class RemoteThemeSource(val label: String, val url: String) {
    HOLIDAY("Holiday", "$themeIndexRoot/holidays/schedule.json"),
    COMMUNITY("Community", "$themeIndexRoot/community/recommended.json"),
}

internal data class ScheduledHoliday(val file: String, val startDate: LocalDate, val endDate: LocalDate)

internal data class RemoteTheme(
    val preset: ThemeCss.ColorPreset,
    val effect: AppearanceEffect,
    val holiday: ScheduledHoliday? = null,
) {
    fun stylesheet(): String = ThemeCss.stylesheetWithEffect(preset, effect)
    val chineseNewYear: ScheduledHoliday? get() = holiday?.takeIf { it.file == "chinese-new-year.json" }
}

internal fun parseRemoteTheme(text: String): RemoteTheme {
    try {
        val root = Json.parseToJsonElement(text).jsonObject
        fun stringField(key: String): String {
            val value = root.getValue(key).jsonPrimitive
            require(value.isString) { "$key must be a string" }
            return value.content.trim()
        }
        val name = stringField("name")
        val description = stringField("description")
        require(name.isNotEmpty() && name.length <= 80 && description.length <= 200 &&
            (name + description).none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) { "Invalid theme name or description" }
        val entries = root.getValue("colors").jsonObject
        require(entries.isNotEmpty()) { "Invalid number of colors" }
        val knownTokens = ThemeCss.tokens.map { it.name }.toSet()
        // Unknown tokens are ignored so a newer index can add colours without breaking older clients.
        val colors = entries.mapNotNull { (key, value) ->
            if (key !in knownTokens) return@mapNotNull null
            val raw = value.jsonPrimitive.content
            require(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(raw)) { "Invalid color for $key" }
            key to requireNotNull(ThemeCss.colorOf(raw)) { "Invalid color for $key" }
        }.toMap()
        require(colors.isNotEmpty()) { "No known theme colours" }
        val effectName = root.getValue("effect").jsonPrimitive.content
        val effect = AppearanceEffect.entries.firstOrNull { it.name.equals(effectName, ignoreCase = true) && it != AppearanceEffect.AUTO }
        requireNotNull(effect) { "Unknown effect: $effectName" }
        return RemoteTheme(ThemeCss.ColorPreset(name, description, colors), effect)
    } catch (failure: SerializationException) {
        throw IllegalArgumentException("Invalid theme JSON", failure)
    } catch (failure: NoSuchElementException) {
        throw IllegalArgumentException("Missing required theme field", failure)
    }
}

/** Null means the schedule is valid but no holiday is active today. */
internal fun scheduledHolidayFile(text: String, date: LocalDate): String? = scheduledHoliday(text, date)?.file

/** Null means the schedule is valid but no holiday is active today. */
internal fun scheduledHoliday(text: String, date: LocalDate): ScheduledHoliday? {
    try {
        val root = Json.parseToJsonElement(text).jsonObject
        val entries = root.getValue("schedule").jsonArray
        require(entries.isNotEmpty() && entries.size <= 100) { "Invalid schedule size" }
        val today = MonthDay.from(date)
        for (item in entries) {
            val entry = item.jsonObject
            fun stringField(key: String): String {
                val value = entry.getValue(key).jsonPrimitive
                require(value.isString) { "$key must be a string" }
                return value.content
            }
            fun monthDay(key: String): MonthDay {
                val value = stringField(key)
                require(Regex("[0-9]{2}-[0-9]{2}").matches(value)) { "Invalid $key date" }
                return MonthDay.parse("--$value")
            }
            val start = monthDay("start")
            val end = monthDay("end")
            val year = entry["year"]?.jsonPrimitive?.let {
                require(!it.isString && Regex("[0-9]{4}").matches(it.content)) { "Invalid year" }
                it.content.toInt().also { value -> require(value in 1..9999) { "Invalid year" } }
            }
            require(year == null || start <= end) { "Year-specific ranges cannot cross New Year" }
            val inRange = if (start <= end) today >= start && today <= end else today >= start || today <= end
            if (!inRange || (year != null && date.year != year)) continue
            val file = stringField("file")
            require(isThemeFilename(file)) { "Invalid theme filename" }
            require(file != "chinese-new-year.json" || year != null) { "Chinese New Year requires a year-specific schedule" }
            val startYear = if (start > end && today <= end) date.year - 1 else date.year
            val endYear = if (start > end && today >= start) date.year + 1 else date.year
            return ScheduledHoliday(file, start.atYear(startYear), end.atYear(endYear))
        }
        return null
    } catch (failure: SerializationException) {
        throw IllegalArgumentException("Invalid schedule JSON", failure)
    } catch (failure: NoSuchElementException) {
        throw IllegalArgumentException("Missing schedule field", failure)
    } catch (failure: DateTimeException) {
        throw IllegalArgumentException("Invalid schedule date", failure)
    }
}

/** Null means no holiday is scheduled today; malformed data still throws. */
internal suspend fun fetchRemoteTheme(source: RemoteThemeSource): RemoteTheme? = withContext(Dispatchers.IO) {
    if (source != RemoteThemeSource.HOLIDAY) return@withContext parseRemoteTheme(fetchThemeText(source.url))
    val holiday = scheduledHoliday(fetchThemeText(source.url), LocalDate.now()) ?: return@withContext null
    fetchHolidayTheme(holiday)
}

private fun fetchHolidayTheme(holiday: ScheduledHoliday): RemoteTheme {
    var lastNotFound: IOException? = null
    for (file in holidayFileCandidates(holiday.file)) {
        try {
            return parseRemoteTheme(fetchThemeText(themeFileUrl(file))).copy(holiday = holiday)
        } catch (failure: IOException) {
            if (!isNotFound(failure)) throw failure
            lastNotFound = failure
        }
    }
    // The index has used both "new-years.json"/"new_years.json" and filenames with an
    // invisible U+200E suffix. If direct candidates fail, match the directory's normalized names.
    val resolved = runCatching {
        matchHolidayFile(holiday.file, fetchHolidayDirectory())
    }.getOrNull()
    if (resolved != null) {
        return parseRemoteTheme(fetchThemeText(themeFileUrl(resolved))).copy(holiday = holiday)
    }
    throw lastNotFound ?: IOException("Holiday theme file not found")
}

private fun themeFileUrl(file: String): String =
    "$themeIndexRoot/holidays/${URLEncoder.encode(file, StandardCharsets.UTF_8).replace("+", "%20")}"

private fun isNotFound(failure: IOException): Boolean =
    failure.message?.contains("HTTP 404") == true

private fun fetchHolidayDirectory(): List<String> {
    val text = fetchThemeText(holidayDirectoryApi)
    return Json.parseToJsonElement(text).jsonArray.mapNotNull { element ->
        val name = element.jsonObject["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
        name.takeIf { it.endsWith(".json", ignoreCase = true) }
    }
}

private fun fetchThemeText(url: String): String {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 10_000
    connection.instanceFollowRedirects = false
    connection.setRequestProperty("User-Agent", "AniLife-ThemeRecommendations")
    try {
        val status = connection.responseCode
        if (status != 200) throw IOException("Theme server returned HTTP $status")
        val maxBytes = 32 * 1024
        if (connection.contentLengthLong > maxBytes) throw IOException("Theme file exceeds 32 KiB")
        val bytes = connection.inputStream.use { it.readNBytes(maxBytes + 1) }
        if (bytes.size > maxBytes) throw IOException("Theme file exceeds 32 KiB")
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } finally {
        connection.disconnect()
    }
}