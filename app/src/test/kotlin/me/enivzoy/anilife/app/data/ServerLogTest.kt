package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerLogTest {
	@Test
	fun downloadSelectionAndExclusionAreLoggedWithoutUrls() {
		val logger = LoggerFactory.getLogger("AniLife.servers") as Logger
		val capture = ListAppender<ILoggingEvent>()
		capture.start()
		logger.addAppender(capture)
		try {
			val source = AnimeVideoSource("provider", "server", "Sub", "hls", "720p", "https://example.test/a?token=secret", emptyMap())
			pickDownloadSource(listOf(source), DownloadTarget(720, "Auto"))
			pickDownloadSource(listOf(source), DownloadTarget(720, "Auto"), serverPriority = listOf(ServerPreference("provider", "server", false)))
			val text = capture.list.joinToString("\n") { it.formattedMessage }
			assertTrue(text.contains("Download selected provider=provider server=server"))
			assertTrue(text.contains("No eligible download server"))
			assertFalse(text.contains("secret"))
			assertFalse(text.contains("example.test"))
		} finally {
			logger.detachAppender(capture)
			capture.stop()
		}
	}

	@Test
	fun serverAppenderWritesItsOwnFile() {
		val directory = Files.createTempDirectory("server-log-test")
		val context = LoggerContext()
		context.mdcAdapter = org.slf4j.helpers.BasicMDCAdapter()
		context.start()
		DiagnosticLogging.enabled = true
		try {
			val xml = javaClass.getResourceAsStream("/logback.xml")!!.bufferedReader().use { it.readText() }
				.replace("\${LOCALAPPDATA:-\${user.home}/AppData/Roaming}/AniLife/logs", directory.toString().replace('\\', '/'))
			val configurator = JoranConfigurator()
			configurator.context = context
			configurator.doConfigure(xml.byteInputStream())
			context.getLogger("AniLife.servers").warn("server diagnostic test")
			assertTrue(Files.readString(directory.resolve("servers.log")).contains("server diagnostic test"))
			assertFalse(Files.readString(directory.resolve("providers.log")).contains("server diagnostic test"))
		} finally {
			context.stop()
			DiagnosticLogging.enabled = false
			directory.toFile().deleteRecursively()
		}
	}
}
