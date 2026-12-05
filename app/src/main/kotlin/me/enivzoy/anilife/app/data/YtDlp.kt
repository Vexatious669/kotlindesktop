package me.enivzoy.anilife.app.data

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val ytDlpLogger = KotlinLogging.logger {}

/**
 * Resolves and refreshes the yt-dlp binary used by recaps. Existing installs are reused from the
 * old roaming/local application-data locations, so upgrading does not force another download.
 */
internal object YtDlp {
    private const val RELEASE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val CHECK_INTERVAL_MS = 24 * 60 * 60_000L
    private const val MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024
    private const val MAX_SUMS_BYTES = 1L * 1024 * 1024

    private val lock = Mutex()
    private val http by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

    @Volatile private var lastCheckedAt = 0L
    @Volatile private var validatedPath: String? = null
    @Volatile private var validatedSize = -1L
    @Volatile private var validatedModified = -1L

    suspend fun executable(forceRefresh: Boolean = false): File = lock.withLock {
        val existing = candidates().firstOrNull { it.isFile && it.length() > 0L }
        if (!forceRefresh && existing != null && isValid(existing)) {
            if (System.currentTimeMillis() - lastCheckedAt < CHECK_INTERVAL_MS) return@withLock existing
            val latest = runCatching { latestRelease() }.getOrElse { failure ->
                ytDlpLogger.warn(failure) { "yt-dlp update check failed; using the installed binary." }
                lastCheckedAt = System.currentTimeMillis()
                return@withLock existing
            }
            if (version(existing) == latest.version) {
                lastCheckedAt = System.currentTimeMillis()
                return@withLock existing
            }
            download(latest, targetFor(existing))
            lastCheckedAt = System.currentTimeMillis()
            return@withLock targetFor(existing)
        }
        val latest = latestRelease()
        val target = targetFor(existing)
        download(latest, target)
        lastCheckedAt = System.currentTimeMillis()
        target
    }

    suspend fun update(): File = executable(forceRefresh = true)

    suspend fun installedVersion(): String? = lock.withLock {
        candidates().firstOrNull { it.isFile && it.length() > 0L }?.let { version(it) }
    }

    /** Existing paths are checked before the primary location so old installs keep working. */
    internal fun candidates(): List<File> {
        val name = if (isWindows()) "yt-dlp.exe" else "yt-dlp"
        val roots = buildList {
            runCatching { portableUserDataDirectory() }.getOrNull()?.let(::add)
            System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let { add(File(it, "AniLife")) }
            System.getenv("APPDATA")?.takeIf(String::isNotBlank)?.let { add(File(it, "AniLife")) }
            add(File(System.getProperty("user.home"), ".anilife"))
            add(File(System.getProperty("user.home"), "AniLife"))
        }
        return roots.distinctBy { it.absoluteFile.normalize().path.lowercase() }
            .map { File(File(it, "bin"), name) }
    }

    private fun targetFor(existing: File?): File =
        existing?.takeIf { it.parentFile?.canWrite() != false }
            ?: candidates().firstOrNull { it.parentFile?.canWrite() != false }
            ?: candidates().first()

    private suspend fun isValid(file: File): Boolean {
        val path = file.absolutePath
        val size = file.length()
        val modified = file.lastModified()
        if (validatedPath == path && validatedSize == size && validatedModified == modified) return true
        val version = version(file)
        if (version == null) return false
        validatedPath = path
        validatedSize = size
        validatedModified = modified
        return true
    }

    private suspend fun version(file: File): String? = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder(file.absolutePath, "--version").redirectErrorStream(true).start()
        } catch (failure: Exception) {
            ytDlpLogger.warn(failure) { "Could not run yt-dlp --version." }
            return@withContext null
        }
        try {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                ensureActive()
                if (System.nanoTime() > deadline) {
                    process.destroyForcibly()
                    return@withContext null
                }
            }
            val text = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
            text.lineSequence().firstOrNull()?.trim()?.takeIf { process.exitValue() == 0 && it.isNotBlank() }
        } finally {
            if (process.isAlive) {
                process.destroyForcibly()
                process.waitFor()
            }
        }
    }

    private data class LatestRelease(val url: URI, val sha256: String, val version: String, val assetName: String)

    private suspend fun latestRelease(): LatestRelease {
        val request = HttpRequest.newBuilder(URI.create(RELEASE_API))
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", "AniLife")
            .header("Accept", "application/vnd.github+json")
            .GET()
            .build()
        val response = http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).awaitCancellable()
        check(response.statusCode() == 200) { "yt-dlp release lookup returned HTTP ${response.statusCode()}" }
        val release = Json.parseToJsonElement(response.body()).jsonObject
        val version = release["tag_name"]?.jsonPrimitive?.content ?: error("yt-dlp release has no version")
        val assets = release["assets"]?.jsonArray ?: error("yt-dlp release lookup failed")
        val names = when {
            isWindows() -> listOf("yt-dlp.exe")
            System.getProperty("os.name").startsWith("Mac", true) -> listOf("yt-dlp_macos", "yt-dlp")
            else -> listOf("yt-dlp_linux", "yt-dlp")
        }
        val asset = names.firstNotNullOfOrNull { name ->
            assets.map { it.jsonObject }.firstOrNull { it["name"]?.jsonPrimitive?.content == name }
        } ?: error("yt-dlp binary is missing from the release")
        val assetName = asset["name"]?.jsonPrimitive?.content ?: error("yt-dlp asset name is missing")
        val url = checkedAssetUrl(asset["browser_download_url"]?.jsonPrimitive?.content ?: error("yt-dlp url missing"))
        val expected = asset["digest"]?.jsonPrimitive?.content
            ?.takeIf(String::isNotBlank)
            ?.removePrefix("sha256:")
            ?: sha256FromSums(assets.map { it.jsonObject }.firstOrNull { it["name"]?.jsonPrimitive?.content == "SHA2-256SUMS" }, assetName)
        check(Regex("[0-9a-fA-F]{64}").matches(expected)) { "Invalid yt-dlp checksum" }
        return LatestRelease(url, expected, version, assetName)
    }

    private suspend fun sha256FromSums(sums: Map<String, kotlinx.serialization.json.JsonElement>?, assetName: String): String {
        val url = checkedAssetUrl(sums?.get("browser_download_url")?.jsonPrimitive?.content
            ?: error("yt-dlp checksum unavailable"))
        val request = HttpRequest.newBuilder(url)
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", "AniLife")
            .GET()
            .build()
        val response = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).awaitCancellable()
        check(response.statusCode() == 200) { "yt-dlp checksum download returned HTTP ${response.statusCode()}" }
        val text = response.body().use { input ->
            val bytes = input.readNBytes((MAX_SUMS_BYTES + 1).toInt())
            check(bytes.size <= MAX_SUMS_BYTES) { "yt-dlp checksum file is too large" }
            bytes.toString(Charsets.UTF_8)
        }
        return text.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 2 && it.last() == assetName }
            ?.first()
            ?: error("yt-dlp checksum missing for $assetName")
    }

    private suspend fun download(release: LatestRelease, target: File) = withContext(Dispatchers.IO) {
        val parent = target.parentFile ?: error("yt-dlp has no install directory")
        Files.createDirectories(parent.toPath())
        val temporary = Files.createTempFile(parent.toPath(), "yt-dlp-", ".part")
        try {
            val request = HttpRequest.newBuilder(release.url)
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "AniLife")
                .GET()
                .build()
            val response = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).awaitCancellable()
            check(response.statusCode() == 200) { "yt-dlp download returned HTTP ${response.statusCode()}" }
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            response.body().use { input ->
                Files.newOutputStream(temporary).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        check(total <= MAX_DOWNLOAD_BYTES) { "yt-dlp download is too large" }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(release.sha256, ignoreCase = true)) error("yt-dlp checksum mismatch")
            try {
                Files.move(temporary, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            if (!isWindows()) target.setExecutable(true, false)
            validatedPath = target.absolutePath
            validatedSize = target.length()
            validatedModified = target.lastModified()
            ytDlpLogger.info { "yt-dlp ${release.version} installed at ${target.absolutePath}" }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun checkedAssetUrl(value: String): URI {
        val uri = URI.create(value)
        require(uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null && uri.port == -1 &&
            uri.path.startsWith("/yt-dlp/yt-dlp/releases/download/")) { "Invalid yt-dlp release URL" }
        return uri
    }

    private fun isWindows(): Boolean = System.getProperty("os.name").startsWith("Windows", true)
}

private suspend fun <T> CompletableFuture<T>.awaitCancellable(): T = suspendCancellableCoroutine { continuation ->
    whenComplete { value, error ->
        if (error != null) continuation.resumeWithException(error) else continuation.resume(value)
    }
    continuation.invokeOnCancellation { cancel(true) }
}