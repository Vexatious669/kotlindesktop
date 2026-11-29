package me.enivzoy.anilife.app.data

import org.slf4j.LoggerFactory

internal object ProviderLog {
	private val logger = LoggerFactory.getLogger("AniLife.providers")

	fun info(message: String) = logger.info(sanitize(message))
	fun warn(message: String, failure: Throwable? = null) {
		val detail = if (failure == null) "" else ": ${failure.javaClass.simpleName}: ${sanitize(failure.message.orEmpty())}"
		logger.warn(sanitize(message) + detail)
		failure?.stackTrace?.take(12)?.forEach { frame ->
			logger.warn("  at {}.{}({}:{})", frame.className, frame.methodName, frame.fileName, frame.lineNumber)
		}
	}

	internal fun sanitize(value: String): String = value
		.replace(Regex("(?i)https?://[^\\s\\\"'<>]+"), "[URL redacted]")
		.replace(Regex("(?i)bearer\\s+[^\\s,;\\\"]+"), "Bearer [redacted]")
		.replace(Regex("(?i)(authorization|cookie|token|password|secret|api[-_]?key)[\\\"']?\\s*[:=]\\s*[\\\"']?[^\\s,;\\\"']+"), "$1=[redacted]")
		.replace(Regex("[\\r\\n\\t]+"), " ")
		.take(1200)
}
