package me.enivzoy.anilife.app.ui

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.enivzoy.anilife.app.data.AppearanceEffect

private const val themeIndexRoot = "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/themes"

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
        val candidates = entries.mapNotNull { item ->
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
            val file = stringField("file")
            require(Regex("[a-z0-9]+(?:-[a-z0-9]+)*\\.json").matches(file) && file.length <= 80) { "Invalid theme filename" }
            val year = entry["year"]?.jsonPrimitive?.let {
                require(!it.isString && Regex("[0-9]{4}").matches(it.content)) { "Invalid year" }
                it.content.toInt().also { value -> require(value in 1..9999) { "Invalid year" } }
            }
            require(year == null || start <= end) { "Year-specific ranges cannot cross New Year" }
            val inRange = if (start <= end) today >= start && today <= end else today >= start || today <= end
            if (inRange && (year == null || date.year == year)) {
                require(file != "chinese-new-year.json" || year != null) { "Chinese New Year requires a year-specific schedule" }
                val startYear = if (start > end && today <= end) date.year - 1 else date.year
                val endYear = if (start > end && today >= start) date.year + 1 else date.year
                ScheduledHoliday(file, start.atYear(startYear), end.atYear(endYear))
            } else null
        }
        return candidates.firstOrNull()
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
    val holiday = if (source == RemoteThemeSource.HOLIDAY) scheduledHoliday(fetchThemeText(source.url), LocalDate.now()) else null
    if (source == RemoteThemeSource.HOLIDAY && holiday == null) return@withContext null
    val url = if (holiday != null) "$themeIndexRoot/holidays/${holiday.file}" else source.url
    parseRemoteTheme(fetchThemeText(url)).copy(holiday = holiday)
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