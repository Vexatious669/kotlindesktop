package me.enivzoy.anilife.app.data

import ai.tegmentum.wasmtime4j.wit.WitOption
import ai.tegmentum.wasmtime4j.wit.WitString
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProviderAudioAbiTest {
    private fun source(provider: String, language: String, audio: String = "Dub") = AnimeVideoSource(
        provider = provider,
        server = provider,
        audio = audio,
        format = "hls",
        quality = "1080p",
        url = "https://cdn.example/$provider.m3u8",
        headers = emptyMap(),
        language = language,
    )

    @Test
    fun languagePrioritizationMatchesPrimarySubtagThenFallbackThenOriginal() {
        val sources = listOf(
            source("english", "en", "Sub"),
            source("original", "ja", "Sub"),
            source("tamil", "ta-IN"),
        )

        assertEquals(
            listOf("tamil", "english", "original"),
            prioritizeAudioLanguage(sources, requested = "ta", fallback = "en").map(AnimeVideoSource::provider),
        )
    }

    @Test
    fun missingPreferredLanguageKeepsTheOriginalOrder() {
        val sources = listOf(source("a", "en"), source("b", "ta"))
        assertEquals(sources, prioritizeAudioLanguage(sources, requested = null, fallback = "en"))
    }

    @Test
    fun audioPreferencePersistsAndNormalizesTheLanguage() {
        val root = Files.createTempDirectory("AniLife-audio-preference")
        try {
            val file = root.resolve("audio-preferences.properties").toFile()
            val store = SeriesAudioPreferenceStore(file)
            store.remember(42, "ta-IN")
            store.remember(43, "not-a-language")

            val reopened = SeriesAudioPreferenceStore(file)
            assertEquals("ta", reopened.get(42))
            assertEquals(null, reopened.get(43))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun preferredAudioLanguageSurvivesSettingsRestart() {
        val root = Files.createTempDirectory("AniLife-audio-settings")
        try {
            val file = root.resolve("settings.properties").toFile()
            val store = AppSettingsStore(file)
            store.update { it.copy(preferredAudioLanguage = "ta-IN") }
            assertEquals("ta", AppSettingsStore(file).settings.value.preferredAudioLanguage)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun v2QueryCarriesLanguageAndFallbackAndOldQueryDoesNot() {
        val title = WasmAnimeTitle(1, 2, listOf("Example"))
        val v2 = wasmServerQueryV2(title, 1.0, false, "ta-IN", "en")
        assertTrue(v2.hasField("language"))
        assertTrue(v2.hasField("fallback-language"))
        val language = v2.getField("language") as WitOption
        val fallback = v2.getField("fallback-language") as WitOption
        assertEquals("ta-in", (language.get() as WitString).value)
        assertEquals("en", (fallback.get() as WitString).value)

        val old = wasmServerQuery(title, 1.0, false)
        assertFalse(old.hasField("language"))
        assertFalse(old.hasField("fallback-language"))
    }

    @Test
    fun unspecifiedQueryLanguagesAreOmittedNotGuessed() {
        val record = wasmServerQueryV2(WasmAnimeTitle(1, null, emptyList()), 1.0, false, null, null)
        assertTrue(record.hasField("language"))
        assertTrue((record.getField("language") as WitOption).isNone)
        assertNotNull(record.getField("dub"))
    }
}