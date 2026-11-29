package me.enivzoy.anilife.app.player

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import me.enivzoy.anilife.app.data.AnimeVideoSource
import org.slf4j.LoggerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackContextTest {
	private val source = AnimeVideoSource(
		provider = "Provider A",
		server = "Server 1",
		audio = "Sub",
		format = "hls",
		quality = "1080p",
		url = "https://example.test/stream?token=secret",
		headers = mapOf("Authorization" to "secret-header"),
	)

	@Test
	fun contextUsesOnlyTheMatchingSource() {
		assertEquals(PlaybackContext("Anime", 2.5, "Provider A", "Server 1"), playbackContext("Anime", 2.5, source.url, listOf(source)))
		assertEquals(PlaybackContext("Anime", 2.5), playbackContext("Anime", 2.5, "file:///video.mkv", listOf(source)))
		assertEquals(PlaybackContext("Anime", 2.5), playbackContext("Anime", 2.5, null, listOf(source)))
	}

	@Test
	fun contextFieldsAreSingleLineAndDoNotIncludeUrls() {
		val fields = PlaybackContext("A\n\"title\"", Double.NaN, "https://example.test/?token=secret", "Server\\1").diagnosticFields()
		assertEquals("anime=\"A \\\"title\\\"\" episode=unknown provider=unknown server=\"Server\\\\1\"", fields)
		assertFalse(fields.contains("secret"))
		assertFalse(fields.contains('\n'))
	}

	@Test
	fun sessionLogsInitialUpdatesAndSourceSwitchWithoutUrlsOrHeaders() {
		val logger = LoggerFactory.getLogger("AniLife.playback") as Logger
		val appender = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(appender)
		val firstUrl = "file:///diagnostic-test-not-a-video"
		val engine = MpvPlaybackEngine(firstUrl, playbackContext = PlaybackContext("Anime", 3.0))
		try {
			engine.start()
			engine.updatePlaybackContext("wrong-url", PlaybackContext("Wrong", 3.0))
			engine.updatePlaybackContext(firstUrl, PlaybackContext("Anime", 3.0, "Provider A", "Server 1"))
			engine.switchSource(source.url, source.headers, emptyList(), null, context = playbackContext("Anime", 3.0, source.url, listOf(source)))
		} finally {
			engine.close()
			logger.detachAppender(appender)
			appender.stop()
		}
		val messages = appender.list.map { it.formattedMessage }
		assertTrue(messages.any { it.contains("start source=local") && it.contains("anime=\"Anime\" episode=3.0 provider=unknown server=unknown") })
		assertTrue(messages.any { it.contains("context anime=\"Anime\" episode=3.0 provider=\"Provider A\" server=\"Server 1\"") })
		assertTrue(messages.any { it.contains("switch-source") && it.contains("provider=\"Provider A\" server=\"Server 1\"") })
		assertFalse(messages.any { it.contains("Wrong") || it.contains(firstUrl) || it.contains(source.url) || it.contains("secret") })
	}
}
