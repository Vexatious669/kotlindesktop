package me.enivzoy.anilife.app.data

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID

data class SeriesAudioPreference(
    val seriesId: Long,
    val language: String,
)

class SeriesAudioPreferenceStore(private val file: File = defaultFile()) {
    private val lock = Any()
    private val rows = mutableMapOf<Long, String>()

    init {
        synchronized(lock) { load() }
    }

    fun get(seriesId: Long): String? = synchronized(lock) { rows[seriesId] }

    fun remember(seriesId: Long, language: String?) {
        val code = language?.let { AudioLanguages.parse(it)?.code } ?: return
        synchronized(lock) {
            if (rows[seriesId] == code) return
            rows[seriesId] = code
            runCatching { persist() }
        }
    }

    fun clear(seriesId: Long) = synchronized(lock) {
        if (rows.remove(seriesId) != null) runCatching { persist() }
    }

    private fun load() {
        if (!file.isFile) return
        val properties = Properties()
        try {
            file.inputStream().use(properties::load)
        } catch (_: Exception) {
            return
        }
        val count = properties.getProperty("count")?.toIntOrNull()?.coerceIn(0, 10_000) ?: return
        for (index in 0 until count) {
            val prefix = "row.$index."
            val seriesId = properties.getProperty(prefix + "seriesId")?.toLongOrNull() ?: continue
            val language = properties.getProperty(prefix + "language")
                ?.let { AudioLanguages.parse(it)?.code } ?: continue
            rows[seriesId] = language
        }
    }

    private fun persist() {
        val properties = Properties()
        properties.setProperty("count", rows.size.toString())
        rows.entries.forEachIndexed { index, entry ->
            properties.setProperty("row.$index.seriesId", entry.key.toString())
            properties.setProperty("row.$index.language", entry.value)
        }
        val parent = file.absoluteFile.parentFile ?: return
        Files.createDirectories(parent.toPath())
        val temporary = File(parent, "${file.name}.${UUID.randomUUID()}.tmp")
        try {
            temporary.outputStream().use { properties.store(it, null) }
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
    }

    companion object {
        private fun defaultFile(): File =
            File(portableUserDataDirectory(), "audio-preferences.properties")
    }
}

val SeriesAudioPreferenceStoreInstance: SeriesAudioPreferenceStore by lazy {
    SeriesAudioPreferenceStore()
}