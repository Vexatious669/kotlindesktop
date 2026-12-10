package me.enivzoy.anilife.app.data

import org.slf4j.LoggerFactory

enum class DesktopNotificationContent { Generic, Title }

data class DesktopNotificationRequest(
	val content: DesktopNotificationContent = DesktopNotificationContent.Generic,
	val title: String? = null,
	val isPrivate: Boolean = false,
	val count: Int = 1,
)

enum class DesktopNotificationResult { Sent, Disabled, Unsupported, PrivateSuppressed, Failed }

fun interface DesktopNotificationSink {
	fun send(title: String, message: String)
}

internal data class FormattedNotification(val title: String, val message: String)

/**
 * Delivery bridge for tray notifications. Disabled until the app calls [setEnabled] and
 * silent until Main attaches a sink; private items never produce a notification.
 */
object DesktopNotifications {
	private val logger = LoggerFactory.getLogger("AniLife.notifications")
	private const val APP_TITLE = "AniLife"
	private const val GENERIC_MESSAGE = "You have a new notification."
	private const val MAX_TITLE = 80

	@Volatile private var enabled = false
	@Volatile private var sink: DesktopNotificationSink? = null

	fun setEnabled(value: Boolean) {
		enabled = value
	}

	fun isEnabled(): Boolean = enabled

	fun isAvailable(): Boolean = sink != null

	/** Pass null when the tray is unsupported or disposed. */
	fun attach(newSink: DesktopNotificationSink?) {
		sink = newSink
	}

	fun notify(request: DesktopNotificationRequest): DesktopNotificationResult {
		if (!enabled) return DesktopNotificationResult.Disabled
		if (request.isPrivate) {
			logger.info("Notification suppressed: private item.")
			return DesktopNotificationResult.PrivateSuppressed
		}
		val target = sink
		if (target == null) {
			logger.warn("Notification skipped: system tray is unsupported or unavailable.")
			return DesktopNotificationResult.Unsupported
		}
		val formatted = format(request)
		return try {
			target.send(formatted.title, formatted.message)
			DesktopNotificationResult.Sent
		} catch (failure: Exception) {
			logger.warn("Notification delivery failed: {}", failure.javaClass.simpleName)
			DesktopNotificationResult.Failed
		}
	}

	internal fun format(request: DesktopNotificationRequest): FormattedNotification {
		if (request.content == DesktopNotificationContent.Title) {
			val title = request.title.orEmpty().replace(Regex("[\\r\\n\\t]+"), " ").trim()
			if (title.isNotEmpty()) {
				val shown = if (title.length > MAX_TITLE) title.take(MAX_TITLE - 1).trimEnd() + "\u2026" else title
				return FormattedNotification(APP_TITLE, shown)
			}
		}
		val message = if (request.count > 1) "You have ${request.count} new notifications." else GENERIC_MESSAGE
		return FormattedNotification(APP_TITLE, message)
	}
}
