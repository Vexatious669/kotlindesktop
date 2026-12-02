package me.enivzoy.anilife.app.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.enivzoy.anilife.core.diagnostics.ResourceTracker
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.zip.GZIPInputStream

/** A byte source for the Media Index tree. The path is relative to the repository root. */
interface MediaIndexTransport {
    suspend fun fetch(path: String, noCache: Boolean = false, maxBytes: Long = DEFAULT_MAX_BYTES): ByteArray

    companion object {
        const val DEFAULT_MAX_BYTES = 16L * 1024 * 1024
    }
}

class MediaIndexHttpException(val status: Int, path: String) :
    MediaIndexException("Media Index request for $path failed with HTTP $status.")

/**
 * jsDelivr transport. The pointer is fetched with cache bypass headers; immutable release files use
 * the normal CDN cache and are also verified against the release manifests before use.
 */
class HttpMediaIndexTransport(
    private val baseUrl: String = MediaIndexContract.CDN_BASE,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(12))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
    private val userAgent: String = "AniLife-Desktop/1.1 (media-index-v1)",
) : MediaIndexTransport {
    private val root = baseUrl.trimEnd('/')

    override suspend fun fetch(path: String, noCache: Boolean, maxBytes: Long): ByteArray {
        MediaIndexContract.requireSafeRelativePath(path, "request")
        val uri = URI.create("$root/$path")
        var attempt = 0
        while (true) {
            try {
                return request(uri, path, noCache, maxBytes)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: MediaIndexHttpException) {
                if (failure.status !in RETRYABLE_STATUS || attempt >= MAX_RETRIES) throw failure
            } catch (failure: IOException) {
                if (attempt >= MAX_RETRIES) {
                    throw MediaIndexException("Could not reach the Media Index for $path.", failure)
                }
            }
            delay(RETRY_DELAY_MILLIS * (1L shl attempt))
            attempt++
        }
    }

    private suspend fun request(uri: URI, path: String, noCache: Boolean, maxBytes: Long): ByteArray {
        val builder = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(25))
            .header("Accept", "application/json")
            .header("Accept-Encoding", "gzip")
            .header("User-Agent", userAgent)
            .GET()
        if (noCache) {
            builder.header("Cache-Control", "no-cache, no-store")
            builder.header("Pragma", "no-cache")
        }
        val request = builder.build()
        val response = withContext(Dispatchers.IO) {
            ResourceTracker.networkOpened(uri.host).use {
                http.send(request, HttpResponse.BodyHandlers.ofInputStream())
            }
        }
        response.body().use { body ->
            if (response.statusCode() !in 200..299) {
                throw MediaIndexHttpException(response.statusCode(), path)
            }
            val encoding = response.headers().firstValue("Content-Encoding").orElse("").lowercase()
            val gzip = encoding.split(',').map(String::trim).contains("gzip")
            val stream = if (gzip) GZIPInputStream(body) else body
            stream.use { input -> return readLimited(input, maxBytes, path) }
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Long, path: String): ByteArray {
        val expected = input.available().toLong()
        if (expected > maxBytes) {
            throw MediaIndexException("The Media Index response for $path is larger than expected.")
        }
        val buffer = ByteArray(16 * 1024)
        val initialSize = expected
            .coerceAtMost(maxBytes)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
            .coerceAtLeast(1024)
        val output = java.io.ByteArrayOutputStream(initialSize)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw MediaIndexException("The Media Index response for $path is larger than expected.")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object {
        val RETRYABLE_STATUS = setOf(408, 425, 429, 500, 502, 503, 504)
        const val MAX_RETRIES = 2
        const val RETRY_DELAY_MILLIS = 300L
    }
}

/** Reads a release tree from a directory. Used by tests and by an explicit local checkout. */
class FileMediaIndexTransport(private val root: Path) : MediaIndexTransport {
    override suspend fun fetch(path: String, noCache: Boolean, maxBytes: Long): ByteArray {
        val file = MediaIndexContract.resolveWithin(root, path)
        if (!Files.isRegularFile(file)) throw MediaIndexHttpException(404, path)
        val size = Files.size(file)
        if (size > maxBytes) {
            throw MediaIndexException("The local Media Index file $path is larger than expected.")
        }
        return Files.readAllBytes(file)
    }
}