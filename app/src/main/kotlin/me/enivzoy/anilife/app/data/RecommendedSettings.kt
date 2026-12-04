package me.enivzoy.anilife.app.data

internal enum class RecommendedSetting {
	SMART_DOWNLOADS,
	HIGH_REFRESH_RATE_UI,
	RESUME_PLAYBACK,
	CHECK_UPDATES,
	DEBOUNCED_SEARCH;

	fun isEnabled(settings: AppSettings): Boolean = when (this) {
		SMART_DOWNLOADS -> settings.expSmartDownloads
		HIGH_REFRESH_RATE_UI -> settings.highRefreshRateUi
		RESUME_PLAYBACK -> settings.resumePlayback
		CHECK_UPDATES -> settings.checkUpdatesOnLaunch
		DEBOUNCED_SEARCH -> settings.expDebouncedSearch
	}

	fun setEnabled(settings: AppSettings, enabled: Boolean): AppSettings = when (this) {
		SMART_DOWNLOADS -> settings.copy(expSmartDownloads = enabled)
		HIGH_REFRESH_RATE_UI -> settings.copy(highRefreshRateUi = enabled)
		RESUME_PLAYBACK -> settings.copy(resumePlayback = enabled)
		CHECK_UPDATES -> settings.copy(checkUpdatesOnLaunch = enabled)
		DEBOUNCED_SEARCH -> settings.copy(expDebouncedSearch = enabled)
	}
}

internal fun applyRecommendedSettings(settings: AppSettings): AppSettings =
	RecommendedSetting.entries.fold(settings) { current, recommendation ->
		recommendation.setEnabled(current, true)
	}
