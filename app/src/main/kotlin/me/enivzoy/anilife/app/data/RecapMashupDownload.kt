package me.enivzoy.anilife.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.enivzoy.anilife.core.model.AnimeDetail
import java.nio.file.Files
import java.util.Comparator

internal suspend fun createEpisodeMashup(
	detail: AnimeDetail,
	providers: AnimeVideoProviders,
	audio: String,
	language: String?,
	serverPriority: List<ServerPreference>,
	onProgress: (String) -> Unit,
): java.nio.file.Path {
	val count = detail.episodes?.takeIf { it > 0 }
		?: error("The episode count is unknown. A complete season cannot be downloaded.")
	RecapMashup.preflight()
	val workspace = withContext(Dispatchers.IO) { Files.createTempDirectory("anilife-recap-download-") }
	try {
		val paths = mutableListOf<java.nio.file.Path>()
		val titles = listOfNotNull(detail.title, detail.titleRomaji, detail.titleNative) + detail.synonyms
		val target = DownloadTarget(resolution = 1080, server = "Auto")
		for (number in 1..count) {
			onProgress("Preparing episode $number of $count")
			val sources = providers.sources(
				detail.id, detail.malId, titles, number.toDouble(), audio.equals("dub", ignoreCase = true),
				adult = adultProviderLookup(detail.isAdult, detail.genres),
				mode = ProviderSelectionMode.DOWNLOAD,
				language = SeriesAudioPreferenceStoreInstance.get(detail.id) ?: language,
				fallbackLanguage = language,
			)
			val source = pickDownloadSource(sources, target, serverPriority = serverPriority)
				?: error("No enabled downloadable source for episode $number.")
			onProgress("Downloading episode $number of $count")
			val downloaded = DirectMediaDownloader.download(
				url = source.url, animeTitle = detail.title, episode = number.toDouble(), audio = audio,
				downloadRoot = workspace, headers = source.headers, maxHeight = target.resolution,
			)
			paths.add(downloaded.path)
		}
		return RecapMashup.render(paths, onProgress)
	} finally {
		withContext(NonCancellable + Dispatchers.IO) {
			Files.walk(workspace).use { paths ->
				paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
			}
		}
	}
}
