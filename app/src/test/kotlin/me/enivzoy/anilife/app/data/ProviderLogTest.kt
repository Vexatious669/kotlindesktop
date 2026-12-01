package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProviderLogTest {
	@Test
	fun redactSensitiveProviderDetails() {
		val safe = ProviderLog.sanitize("request https://example.test/video?token=hidden Authorization: Bearer abc123 password=secret123 \"api_key\":\"key123\"")
		listOf("hidden", "abc123", "secret123", "key123", "example.test").forEach { assertFalse(safe.contains(it)) }
		assertTrue(safe.contains("[redacted]"))
	}

	@Test
	fun configuredProviderAppenderWritesDedicatedFile() {
		val directory = Files.createTempDirectory("provider-log-test")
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
			context.getLogger("AniLife.providers").warn("provider diagnostic test")
			val log = directory.resolve("providers.log")
			assertTrue(Files.isRegularFile(log))
			assertTrue(Files.readString(log).contains("provider diagnostic test"))
			assertFalse(Files.readString(directory.resolve("anilife.log")).contains("provider diagnostic test"))
		} finally {
			context.stop()
			DiagnosticLogging.enabled = false
			directory.toFile().deleteRecursively()
		}
	}
}
