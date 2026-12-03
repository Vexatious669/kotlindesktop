package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportedProviderStatusTest {
	@BeforeTest
	fun enableProviders() {
		ExtensionIndexer.setProviderSystemEnabledForTests(true)
	}

	@Test
	fun invalidImportedModuleReportsInitializationFailure() = runBlocking {
		val root = Files.createTempDirectory("imported-provider-status")
		try {
			Files.write(root.resolve("broken.wasm"), byteArrayOf(0, 97, 115, 109, 13, 0, 1, 0, 1))
			val result = ProviderCatalog(WasmProviderFileStore(root)).importedWithStatus()
			assertEquals(1, result.size)
			assertEquals("broken.wasm", result.single().module.name)
			assertFalse(result.single().initialized)
			assertEquals(ImportedProviderState.Invalid, result.single().state)
			assertTrue(result.single().reason!!.isNotBlank())
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
