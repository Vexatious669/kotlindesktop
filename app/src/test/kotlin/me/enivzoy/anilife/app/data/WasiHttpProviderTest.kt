package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WasiHttpProviderTest {
	@BeforeTest
	fun enableProviders() {
		ExtensionIndexer.setProviderSystemEnabledForTests(true)
	}

	@Test
	fun wasiHttpImportIsRejectedBeforeInstantiation() = runBlocking {
		val root = Files.createTempDirectory("wasi-http-provider")
		val path = root.resolve("http.wasm")
		try {
			javaClass.getResourceAsStream("/wasi-http-fixture.wasm")!!.use { Files.copy(it, path) }
			val loader = WasmAnimeProviders(WasmProviderFileStore(root))
			val validation = loader.validateImported(path)
			assertEquals(ImportedProviderState.Unsupported, validation.state)
			assertTrue(validation.reason!!.contains("wasi:http/types@0.2.10"), validation.reason)
			assertFalse(loader.importedProviderStatus(path))
			assertEquals(0, loader.activeInstanceCount())

			val status = ProviderCatalog(WasmProviderFileStore(root)).importedWithStatus().single()
			assertFalse(status.initialized)
			assertEquals(ImportedProviderState.Unsupported, status.state)
			assertTrue(status.reason!!.contains("wasi:http/"), status.reason)

			assertTrue(loader.sources(WasmAnimeTitle(0, null, emptyList()), 1.0, false).isEmpty())
			assertEquals(0, loader.activeInstanceCount())
		} finally {
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}
}