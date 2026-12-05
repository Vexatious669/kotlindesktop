package me.enivzoy.anilife.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import io.github.oshai.kotlinlogging.KotlinLogging
import me.enivzoy.anilife.core.model.RecapVideo
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class RecapStream(val videoUrl: String, val audioUrl: String? = null)

private val recapLogger = KotlinLogging.logger {}

object RecapFinder {
    private const val TIMEOUT_SECONDS = 30L
    // An 80-result flat search takes noticeably longer than a single-video resolve.
    private const val SEARCH_TIMEOUT_SECONDS = 60L
    private const val MIN_DURATION_SECONDS = 1_200L
    private const val MAX_DURATION_SECONDS = 14_400L
    private val rejectedTitleParts = listOf("part 1", "part 2", "episode 1", "vol 1", "reaction", "react")

    suspend fun find(animeTitle: String, executable: File): List<RecapVideo> = runInterruptible(Dispatchers.IO) {
        if (!executable.isFile) throw IOException("yt-dlp is not installed. Update it from Settings > Downloads.")
        val query = searchQuery(animeTitle)
        val command = listOf(
            executable.absolutePath,
            "--ignore-config",
            "ytsearch25:$query",
            "--flat-playlist",
            "--no-warnings",
            "--encoding", "utf-8",
            "--socket-timeout", "15",
            "--retries", "1",
            "--print", "%(id)s|||%(title)s|||%(channel)s|||%(duration)s|||%(thumbnail)s",
        )
        parseRecapOutput(run(command, "search", SEARCH_TIMEOUT_SECONDS))
    }

    internal fun searchQuery(title: String): String {
        val safeTitle = title.replace('"', ' ').replace(Regex("[\\r\\n]+"), " ").trim().take(200)
        require(safeTitle.isNotBlank()) { "The series has no searchable title." }
        return "\"$safeTitle\" anime full season recap"
    }

    suspend fun resolveStream(videoId: String, executable: File): RecapStream? = runInterruptible(Dispatchers.IO) {
        require(Regex("[A-Za-z0-9_-]{11}").matches(videoId)) { "Invalid YouTube video ID." }
        if (!executable.isFile) throw IOException("yt-dlp is not installed. Update it from Settings > Downloads.")
        val command = listOf(
            executable.absolutePath,
            "--ignore-config",
            "-g",
            "-f", "bestvideo[height<=1080]+bestaudio/best",
            "--no-warnings",
            "--socket-timeout", "15",
            "--retries", "1",
            "https://www.youtube.com/watch?v=$videoId",
        )
        parseStreamUrls(run(command, "playback"))
    }

    internal fun parseStreamUrls(lines: List<String>): RecapStream? {
        val urls = lines.map(String::trim).filter { it.startsWith("https://") || it.startsWith("http://") }
        val video = urls.firstOrNull() ?: return null
        return RecapStream(video, urls.getOrNull(1))
    }

    internal fun parseRecapOutput(lines: List<String>): List<RecapVideo> = lines.asSequence().mapNotNull { line ->
        val parts = line.split("|||", limit = 5)
        if (parts.size != 5) return@mapNotNull null
        val id = parts[0].trim().takeIf { it.isNotBlank() && it != "NA" } ?: return@mapNotNull null
        val title = parts[1].trim().takeIf { it.isNotBlank() && it != "NA" } ?: return@mapNotNull null
        val duration = parts[3].trim().toDoubleOrNull()?.toLong() ?: return@mapNotNull null
        if (!isRecapCandidate(title, duration)) return@mapNotNull null
        val channel = parts[2].trim().takeIf { it.isNotBlank() && it != "NA" } ?: "YouTube"
        val thumbnail = parts[4].trim().takeIf { it.startsWith("http") } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        RecapVideo(id, title, channel, duration, thumbnail)
    }.distinctBy { it.id }.take(20).toList()

    internal fun isRecapCandidate(title: String, durationSeconds: Long): Boolean {
        if (durationSeconds !in MIN_DURATION_SECONDS..MAX_DURATION_SECONDS) return false
        val normalized = title.lowercase()
        return rejectedTitleParts.none(normalized::contains)
    }

    internal fun failureCategory(lines: List<String>): String {
        val text = lines.joinToString("\n").lowercase()
        return when {
            "not a valid url" in text -> "invalid search argument"
            "sign in to confirm" in text || "confirm you're not a bot" in text || "confirm you’re not a bot" in text -> "YouTube sign-in or bot verification"
            "http error 429" in text -> "YouTube rate limit"
            "http error 403" in text -> "access denied"
            "timed out" in text -> "network timeout"
            "unable to download" in text || "connection" in text || "certificate" in text -> "network or YouTube request failed"
            else -> "unclassified error"
        }
    }

    private fun run(command: List<String>, operation: String, timeoutSeconds: Long = TIMEOUT_SECONDS): List<String> {
        val process = try {
            ProcessBuilder(command).start()
        } catch (failure: IOException) {
            recapLogger.warn { "recap $operation: yt-dlp could not start" }
            throw IOException("Could not start yt-dlp.", failure)
        }
        val output = Collections.synchronizedList(mutableListOf<String>())
        val errors = Collections.synchronizedList(mutableListOf<String>())
        val reader = thread(name = "recap-yt-dlp-out", isDaemon = true) {
            process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach(output::add) }
        }
        val errorReader = thread(name = "recap-yt-dlp-err", isDaemon = true) {
            process.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach(errors::add) }
        }
        return try {
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
                reader.join()
                errorReader.join()
                recapLogger.warn { "recap $operation: yt-dlp timed out" }
                throw IOException("Recap $operation timed out. Try again.")
            } else {
                // The process has exited, so both pipes reach EOF. Joining without a short timeout
                // avoids silently dropping the tail of a slow or large output stream.
                reader.join()
                errorReader.join()
                val lines = synchronized(output) { output.toList() } + synchronized(errors) { errors.toList() }
                if (process.exitValue() != 0) {
                    val category = failureCategory(lines)
                    recapLogger.warn { "recap $operation: yt-dlp exit=${process.exitValue()} category=$category" }
                    throw IOException("yt-dlp failed (exit ${process.exitValue()}; $category). Check your connection or update yt-dlp from Settings > Downloads.")
                }
                lines
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}