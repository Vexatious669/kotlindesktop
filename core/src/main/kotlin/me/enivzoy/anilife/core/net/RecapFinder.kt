package me.enivzoy.anilife.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.enivzoy.anilife.core.model.RecapVideo
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class RecapStream(val videoUrl: String, val audioUrl: String? = null)

object RecapFinder {
    private const val TIMEOUT_SECONDS = 30L
    private const val MIN_DURATION_SECONDS = 1_200L
    private const val MAX_DURATION_SECONDS = 14_400L
    private val rejectedTitleParts = listOf("part 1", "part 2", "episode 1", "vol 1", "reaction", "react")

    suspend fun find(animeTitle: String): List<RecapVideo> = withContext(Dispatchers.IO) {
        val executable = ytDlpPath()
        if (!File(executable).isFile) throw IOException("yt-dlp is not installed.")
        val safeTitle = animeTitle.replace('"', ' ').trim()
        val query = "\"$safeTitle\" (AniCap OR AniRoll OR Anime Recaps) full season recap"
        val command = listOf(
            executable,
            "ytsearch15:$query",
            "--flat-playlist",
            "--no-warnings",
            "--socket-timeout", "15",
            "--retries", "1",
            "--print", "%(id)s|||%(title)s|||%(channel)s|||%(duration)s|||%(thumbnail)s",
        )
        val output = run(command) ?: throw IOException("yt-dlp search failed.")
        parseRecapOutput(output)
    }

    suspend fun resolveStream(videoId: String): RecapStream? = withContext(Dispatchers.IO) {
        val executable = ytDlpPath()
        if (!File(executable).isFile) return@withContext null
        val command = listOf(
            executable,
            "-g",
            "-f", "bestvideo[height<=1080]+bestaudio/best",
            "--no-warnings",
            "--socket-timeout", "15",
            "--retries", "1",
            "https://www.youtube.com/watch?v=$videoId",
        )
        parseStreamUrls(run(command).orEmpty())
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
    }.distinctBy { it.id }.take(15).toList()

    internal fun isRecapCandidate(title: String, durationSeconds: Long): Boolean {
        if (durationSeconds !in MIN_DURATION_SECONDS..MAX_DURATION_SECONDS) return false
        val normalized = title.lowercase()
        return rejectedTitleParts.none(normalized::contains)
    }

    internal fun ytDlpPath(): String {
        val appData = System.getenv("APPDATA")?.takeIf(String::isNotBlank)
        val root = if (appData != null) File(appData, "AniLife") else File(System.getProperty("user.home"), ".local/share/AniLife")
        val executable = if (System.getProperty("os.name").startsWith("Windows", true)) "yt-dlp.exe" else "yt-dlp"
        return File(root, "bin/$executable").absolutePath
    }

    private fun run(command: List<String>): List<String>? {
        val process = try {
            ProcessBuilder(command).redirectErrorStream(true).start()
        } catch (_: IOException) {
            return null
        }
        val output = Collections.synchronizedList(mutableListOf<String>())
        val reader = thread(name = "recap-yt-dlp", isDaemon = true) {
            process.inputStream.bufferedReader().useLines { lines -> lines.forEach(output::add) }
        }
        return try {
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
                null
            } else {
                reader.join(1_000)
                if (process.exitValue() == 0) output.toList() else null
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}