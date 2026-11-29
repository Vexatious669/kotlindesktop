package me.enivzoy.anilife.app.data

internal fun shouldFastUpscaleSmartDownload(
    settings: AppSettings,
    job: DownloadJob,
    entry: LocalEpisode,
    owned: Boolean,
    localEpisodes: List<LocalEpisode>,
): Boolean = settings.expSmartDownloads && settings.expSmartDownloadsFast4K && owned &&
    job.status == DownloadStatus.Done && job.localEpisode == entry && !entry.isUpscaled() &&
    localEpisodes.none {
        it.anime.id == entry.anime.id && it.episode == entry.episode && it.isUpscaled()
    }
