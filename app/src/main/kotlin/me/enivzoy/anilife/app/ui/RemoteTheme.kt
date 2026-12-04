package me.enivzoy.anilife.app.ui

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.enivzoy.anilife.app.data.AppearanceEffect

internal enum class RemoteThemeSource(val label: String, val url: String) {
	HOLIDAY("Holiday", "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/themes/holidays/recommended.json"),
	COMMUNITY("Community", "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/themes/community/recommended.json"),
}

internal data class RemoteTheme(val preset: ThemeCss.ColorPreset, val effect: AppearanceEffect) {
	fun stylesheet(): String = ThemeCss.stylesheetWithEffect(preset, effect)
}

internal fun parseRemoteTheme(text: String): RemoteTheme {
	try {
		val root = Json.parseToJsonElement(text).jsonObject
		require(root.keys.all { it in setOf("name", "description", "colors", "effect") }) { "Unexpected theme field" }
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
		require(entries.isNotEmpty() && entries.size <= ThemeCss.tokens.size) { "Invalid number of colors" }
		val knownTokens = ThemeCss.tokens.map { it.name }.toSet()
		val colors = entries.mapValues { (key, value) ->
			require(key in knownTokens) { "Unknown color token: $key" }
			val raw = value.jsonPrimitive.content
			require(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(raw)) { "Invalid color for $key" }
			requireNotNull(ThemeCss.colorOf(raw)) { "Invalid color for $key" }
		}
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

internal suspend fun fetchRemoteTheme(source: RemoteThemeSource): RemoteTheme = withContext(Dispatchers.IO) {
	val connection = URI(source.url).toURL().openConnection() as HttpURLConnection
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
		val text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
			.onUnmappableCharacter(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
		parseRemoteTheme(text)
	} finally {
		connection.disconnect()
	}
}
