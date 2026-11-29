package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class WasiHttpProviderTest {
	@Test
	fun httpResourceImportInitializes() {
		val root = Files.createTempDirectory("wasi-http-provider")
		val path = root.resolve("http.wasm")
		val logger = LoggerFactory.getLogger("AniLife.providers") as Logger
		val events = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(events)
		try {
			javaClass.getResourceAsStream("/wasi-http-fixture.wasm")!!.use { Files.copy(it, path) }
			assertTrue(WasmAnimeProviders(WasmProviderFileStore(root), emptyList()).importedProviderStatus(path))
			val messages = events.list.joinToString("\n") { it.formattedMessage }
			assertTrue(messages.contains("requires WASI HTTP"), messages)
			assertTrue(messages.contains("Initialized imported provider http.wasm as fixture"), messages)
		} finally {
			logger.detachAppender(events)
			events.stop()
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}
}
