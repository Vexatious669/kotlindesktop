package me.enivzoy.anilife.app.player

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.classic.util.LogbackMDCAdapter
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackLoggingTest {
	@Test
	fun playbackLoggerWritesToDedicatedFileWithoutDuplicatingIntoAppLog() {
		val root = Files.createTempDirectory("AniLife-playback-log")
		val context = LoggerContext()
		try {
			context.setMDCAdapter(LogbackMDCAdapter())
			context.putProperty("user.home", root.toString())
			val config = JoranConfigurator().apply { setContext(context) }
			config.doConfigure(checkNotNull(javaClass.getResource("/logback.xml")))
			context.start()
			context.getLogger("AniLife.playback").info("session=test position=42 jump=true")
			val logs = root.resolve("AppData").resolve("Roaming").resolve("AniLife").resolve("logs")
			assertTrue(Files.readString(logs.resolve("playback.log")).contains("session=test position=42 jump=true"))
			assertFalse(Files.readString(logs.resolve("anilife.log")).contains("session=test"))
		} finally {
			context.stop()
			root.toFile().deleteRecursively()
		}
	}
}
