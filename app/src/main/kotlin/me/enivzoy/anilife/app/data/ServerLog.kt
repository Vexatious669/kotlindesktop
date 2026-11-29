package me.enivzoy.anilife.app.data

import org.slf4j.LoggerFactory

internal object ServerLog {
	private val logger = LoggerFactory.getLogger("AniLife.servers")
	fun info(message: String) = logger.info(ProviderLog.sanitize(message))
	fun warn(message: String) = logger.warn(ProviderLog.sanitize(message))
	fun label(source: AnimeVideoSource): String = "provider=${source.provider} server=${source.server}"
}
