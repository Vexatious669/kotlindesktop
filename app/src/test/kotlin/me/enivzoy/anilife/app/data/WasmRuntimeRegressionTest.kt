package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WasmRuntimeRegressionTest {
	@BeforeTest
	fun enableProviders() {
		ExtensionIndexer.setProviderSystemEnabledForTests(true)
	}

	@Test
	fun fixtureInitializesWhenImported() = runBlocking {
		val root = Files.createTempDirectory("valid-imported-provider")
		try {
			javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { Files.copy(it, root.resolve("provider-fixture.wasm")) }
			assertTrue(ProviderCatalog(WasmProviderFileStore(root)).importedWithStatus().single().initialized)
		} finally {
			Files.deleteIfExists(root.resolve("provider-fixture.wasm"))
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun importedProviderRunsServersWithoutNetwork() {
		val root = Files.createTempDirectory("provider-servers")
		val path = root.resolve("provider-fixture.wasm")
		val logger = LoggerFactory.getLogger("AniLife.providers") as Logger
		val events = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(events)
		try {
			javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { Files.copy(it, path) }
			val loader = WasmAnimeProviders(WasmProviderFileStore(root))
			assertTrue(loader.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false).isEmpty())
			assertEquals(1, events.list.count { it.formattedMessage.contains("resolved episode=1.0") })
		} finally {
			logger.detachAppender(events)
			events.stop()
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun adultModulesAreSkippedForNonAdultTitles() {
		val root = Files.createTempDirectory("provider-adult-filter")
		val path = root.resolve("hentai-fixture.wasm")
		val logger = LoggerFactory.getLogger("AniLife.providers") as Logger
		val events = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(events)
		try {
			javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { Files.copy(it, path) }
			WasmAnimeProviders(WasmProviderFileStore(root))
				.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false, adult = false)
			assertFalse(events.list.any { it.formattedMessage.contains("Initialized imported provider hentai-fixture.wasm") })

			events.list.clear()
			WasmAnimeProviders(WasmProviderFileStore(root))
				.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false, adult = true)
			assertTrue(events.list.any { it.formattedMessage.contains("Initialized imported provider hentai-fixture.wasm") })
		} finally {
			logger.detachAppender(events)
			events.stop()
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun serverQueryPreservesTypedOptionalIdsAndTitles() {
		val query = wasmServerQuery(WasmAnimeTitle(42, 123, listOf("First", "First", "Second")), 1.5, true).toJava()
		assertEquals(42, query["anilist-id"])
		assertEquals(123, (query["mal-id"] as java.util.Optional<*>).get())
		assertEquals(listOf("First", "Second"), query["titles"])
		assertEquals(1.5, query["episode"])
		assertEquals(true, query["dub"])
		val withoutMal = wasmServerQuery(WasmAnimeTitle(0, null, emptyList()), 1.0, false).toJava()
		assertFalse((withoutMal["mal-id"] as java.util.Optional<*>).isPresent)
		assertEquals(emptyList<String>(), withoutMal["titles"])
	}

	@Test
	fun infiniteGuestExhaustsFuel() = verifyRejected(
		"""(component
		  (core module ${'$'}m (func (export "info") (result i32) (loop ${'$'}forever br ${'$'}forever) i32.const 0))
		  (core instance ${'$'}i (instantiate ${'$'}m))
		  (func (export "info") (result bool) (canon lift (core func ${'$'}i "info")))
		)""", "fuel"
	)

	@Test
	fun infiniteGuestHitsEpochDeadline() = verifyRejected(
		"""(component
		  (core module ${'$'}m (func (export "info") (result i32) (loop ${'$'}forever br ${'$'}forever) i32.const 0))
		  (core instance ${'$'}i (instantiate ${'$'}m))
		  (func (export "info") (result bool) (canon lift (core func ${'$'}i "info")))
		)""", "interrupt", WasmProviderLimits(fuel = Long.MAX_VALUE, timeoutMillis = 100)
	)

	@Test
	fun guestMemoryAtLimitCanInstantiate() = verifyRejected(
		"""(component
		  (core module ${'$'}m (memory 1024) (func (export "info") (result i32) i32.const 0))
		  (core instance ${'$'}i (instantiate ${'$'}m))
		  (func (export "info") (result bool) (canon lift (core func ${'$'}i "info")))
		)""", "Provider info was not a record"
	)

	@Test
	fun oversizedGuestMemoryIsRejected() = verifyRejected(
		"""(component
		  (core module ${'$'}m (memory 1025) (func (export "info") (result i32) i32.const 0))
		  (core instance ${'$'}i (instantiate ${'$'}m))
		  (func (export "info") (result bool) (canon lift (core func ${'$'}i "info")))
		)""", "memory"
	)

	@Test
	fun statusValidationDoesNotInstantiateGuest() {
		val root = Files.createTempDirectory("provider-status-no-instance")
		val path = root.resolve("probe.wasm")
		try {
			Files.writeString(
				path,
				"""(component
				  (core module ${'$'}m (func (export "info") (result i32) (loop ${'$'}forever br ${'$'}forever) i32.const 0))
				  (core instance ${'$'}i (instantiate ${'$'}m))
				  (func (export "info") (result bool) (canon lift (core func ${'$'}i "info")))
				)""",
			)
			val loader = WasmAnimeProviders(WasmProviderFileStore(root), WasmProviderLimits(timeoutMillis = 100))
			assertTrue(loader.importedProviderStatus(path))
			assertEquals(0, loader.activeInstanceCount())
			assertTrue(loader.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false).isEmpty())
			assertEquals(0, loader.activeInstanceCount())
		} finally {
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	private fun verifyRejected(wat: String, expected: String, limits: WasmProviderLimits = WasmProviderLimits()) {
		val root = Files.createTempDirectory("provider-limits")
		val path = root.resolve("probe.wasm")
		val logger = LoggerFactory.getLogger("AniLife.providers") as Logger
		val events = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(events)
		try {
			Files.writeString(path, wat)
			val loader = WasmAnimeProviders(WasmProviderFileStore(root), limits)
			assertTrue(loader.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false).isEmpty())
			assertTrue(events.list.any { it.formattedMessage.contains(expected, ignoreCase = true) }, events.list.joinToString { it.formattedMessage })
		} finally {
			logger.detachAppender(events)
			events.stop()
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}
}
