package me.enivzoy.anilife.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.enivzoy.anilife.core.diagnostics.ResourceTracker
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.UUID

internal object DownloadCoverStore {
	private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
	private val client by lazy {
		HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(15))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build()
	}

	fun seriesDirectory(downloadRoot: Path, title: String): Path = downloadRoot.resolve(
		title.replace(Regex("[<>:\"/\\\\|?*\\p{Cntrl}]"), "_")
			.trim()
			.trimEnd('.', ' ')
			.take(100)
			.ifBlank { "Anime" },
	)

	fun coverDirectory(seriesDirectory: Path): Path = seriesDirectory.resolve("Resources").resolve("Covers")

	fun coverDirectoryForEpisode(episodePath: Path): Path =
		coverDirectory(requireNotNull(episodePath.parent) { "Episode file has no parent directory." })

	fun listCovers(seriesDirectory: Path): List<Path> {
		val directory = coverDirectory(seriesDirectory)
		if (!Files.isDirectory(directory)) return emptyList()
		return Files.list(directory).use { paths ->
			paths.filter { Files.isRegularFile(it) && it.extension().lowercase() in imageExtensions }
				.sorted()
				.toList()
		}
	}

	fun selectedCover(seriesDirectory: Path): Path? {
		val directory = coverDirectory(seriesDirectory).toAbsolutePath().normalize()
		val selectionFile = directory.resolve("selected-cover.txt")
		if (!Files.isRegularFile(selectionFile)) return null
		val fileName = Files.readString(selectionFile).trim()
		if (fileName.isBlank()) return null
		val selected = directory.resolve(fileName).normalize()
		return selected.takeIf { it.parent == directory && Files.isRegularFile(it) && it.extension().lowercase() in imageExtensions }
	}

	fun selectCover(seriesDirectory: Path, coverPath: Path): Path {
		val directory = coverDirectory(seriesDirectory).toAbsolutePath().normalize()
		val selected = coverPath.toAbsolutePath().normalize()
		require(selected.parent == directory && Files.isRegularFile(selected)) {
			"Choose a cover image from this series' Covers folder."
		}
		require(selected.extension().lowercase() in imageExtensions) { "Choose a supported image file." }
		Files.createDirectories(directory)
		Files.writeString(directory.resolve("selected-cover.txt"), selected.fileName.toString())
		return selected
	}

	fun importCover(seriesDirectory: Path, source: Path): Path {
		require(Files.isRegularFile(source)) { "The selected cover image could not be found." }
		val extension = source.extension().lowercase()
		require(extension in imageExtensions) { "Choose a JPG, PNG, WebP, GIF, or BMP image." }
		require(Files.size(source) in 1..MAX_COVER_BYTES.toLong()) { "The cover image must be 10 MB or smaller." }
		val directory = coverDirectory(seriesDirectory)
		Files.createDirectories(directory)
		val stem = source.fileName.toString().substringBeforeLast('.', "cover")
			.replace(Regex("[^A-Za-z0-9._ -]"), "_")
			.trim()
			.take(80)
			.ifBlank { "cover" }
		val target = directory.resolve("$stem-${UUID.randomUUID()}.$extension")
		Files.copy(source, target)
		return selectCover(seriesDirectory, target)
	}

	suspend fun downloadDefaultCover(seriesDirectory: Path, coverUrl: String?): Path? = withContext(Dispatchers.IO) {
		val url = coverUrl?.takeIf(String::isNotBlank) ?: return@withContext null
		val uri = URI.create(url)
		require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) {
			"The series cover URL must use HTTP or HTTPS."
		}
		val directory = coverDirectory(seriesDirectory)
		Files.createDirectories(directory)
		val existing = listCovers(seriesDirectory).firstOrNull { it.fileName.toString().startsWith("anilist-cover.") }
		if (existing != null) return@withContext existing

		val request = HttpRequest.newBuilder(uri)
			.timeout(Duration.ofSeconds(30))
			.header("User-Agent", "AniLife/1.0")
			.header("Accept", "image/*")
			.GET()
			.build()
		val response = ResourceTracker.networkOpened(uri.host).use {
			client.send(request, HttpResponse.BodyHandlers.ofByteArray())
		}
		if (response.statusCode() !in 200..299) {
			throw IOException("Couldn't download the series cover (HTTP ${response.statusCode()}).")
		}
		val contentType = response.headers().firstValue("Content-Type").orElse("")
		if (!contentType.startsWith("image/", ignoreCase = true)) {
			throw IOException("The AniList cover URL did not return an image.")
		}
		val bytes = response.body()
		if (bytes.isEmpty() || bytes.size > MAX_COVER_BYTES) {
			throw IOException("The downloaded series cover is empty or larger than 10 MB.")
		}
		val extension = uri.path.substringAfterLast('.', "").lowercase()
			.takeIf { it in imageExtensions }
			?: when (contentType.substringAfter('/', "").substringBefore(';').lowercase()) {
				"jpeg", "jpg" -> "jpg"
				"png" -> "png"
				"webp" -> "webp"
				"gif" -> "gif"
				"bmp" -> "bmp"
				else -> throw IOException("The downloaded series cover has an unsupported image format.")
			}
		val target = directory.resolve("anilist-cover.$extension")
		val temporary = directory.resolve("anilist-cover.$extension.tmp")
		try {
			Files.write(temporary, bytes)
			try {
				Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
			} catch (_: AtomicMoveNotSupportedException) {
				Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
			}
		} finally {
			Files.deleteIfExists(temporary)
		}
		target
	}

	private fun Path.extension(): String = fileName.toString().substringAfterLast('.', "")

	private const val MAX_COVER_BYTES = 10 * 1024 * 1024
}
