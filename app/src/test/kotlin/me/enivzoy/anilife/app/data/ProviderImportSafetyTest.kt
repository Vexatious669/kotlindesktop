package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProviderImportSafetyTest {
	@BeforeTest
	fun enableProviders() {
		ExtensionIndexer.setProviderSystemEnabledForTests(true)
	}

	@Test
	fun providersAreCopiedOnlyWhenExplicitlyAdded() = runBlocking {
		val root = Files.createTempDirectory("separate-provider-lists")
		try {
			val source = root.resolve("source.wasm")
			javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { Files.copy(it, source) }
			val normal = ProviderCatalog(WasmProviderFileStore(root.resolve("normal")))
			val cave = ProviderCatalog(WasmProviderFileStore(root.resolve("cave")))
			val imported = normal.import(source)
			assertTrue(cave.imported().isEmpty())
			val copied = cave.import(imported.path)
			assertEquals(imported.sha256, copied.sha256)
			cave.remove(copied)
			assertEquals(listOf(imported.sha256), normal.imported().map { it.sha256 })
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	private fun oversizedWasm(): ByteArray = ByteArray((MAX_PROVIDER_MODULE_BYTES + 1).toInt()).apply {
		byteArrayOf(0, 0x61, 0x73, 0x6d, 0x0d, 0, 1, 0).copyInto(this)
	}

	@Test
	fun oversizedWasmIsRejectedBeforeImport() = runBlocking {
		val root = Files.createTempDirectory("provider-size")
		val source = root.resolve("large.wasm")
		try {
			Files.write(source, oversizedWasm())
			val error = assertFailsWith<IllegalArgumentException> {
				ProviderCatalog(WasmProviderFileStore(root.resolve("providers"))).import(source)
			}
			assertTrue(error.message!!.contains("4 MiB"), error.message)
			assertTrue(Files.notExists(root.resolve("providers").resolve("large.wasm")))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun oversizedExistingProviderIsInvalidWithoutInstantiating() = runBlocking {
		val root = Files.createTempDirectory("provider-existing-size")
		val path = root.resolve("large.wasm")
		try {
			Files.write(path, oversizedWasm())
			val loader = WasmAnimeProviders(WasmProviderFileStore(root))
			val validation = loader.validateImported(path)
			assertEquals(ImportedProviderState.Invalid, validation.state)
			assertTrue(validation.reason!!.contains("4 MiB"), validation.reason)
			assertEquals(0, loader.activeInstanceCount())
			val status = ProviderCatalog(WasmProviderFileStore(root)).importedWithStatus().single()
			assertEquals(ImportedProviderState.Invalid, status.state)
		} finally {
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun oversizedJsonPayloadIsRejectedBeforeBase64Decode() = runBlocking {
		val root = Files.createTempDirectory("provider-json-size")
		val source = root.resolve("large.json")
		try {
			Files.writeString(source, """{"data":"${"A".repeat(6_000_000)}"}""")
			val error = assertFailsWith<IllegalArgumentException> {
				ProviderCatalog(WasmProviderFileStore(root.resolve("providers"))).import(source)
			}
			assertTrue(error.message!!.contains("4 MiB"), error.message)
			assertTrue(Files.notExists(root.resolve("providers").resolve("large.wasm")))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun fixtureProviderStillValidatesWithoutInstantiating() {
		val root = Files.createTempDirectory("provider-safe")
		val path = root.resolve("provider-fixture.wasm")
		try {
			javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { Files.copy(it, path) }
			val loader = WasmAnimeProviders(WasmProviderFileStore(root))
			assertEquals(ImportedProviderState.Ready, loader.validateImported(path).state)
			assertTrue(loader.importedProviderStatus(path))
			assertEquals(0, loader.activeInstanceCount())
		} finally {
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun validJsonWrapperImportsBecauseItDecodesUnderTheCap() = runBlocking {
		val root = Files.createTempDirectory("provider-json-valid")
		val providers = root.resolve("providers")
		val source = root.resolve("provider-fixture.json")
		try {
			val bytes = javaClass.getResourceAsStream("/providers/provider-fixture.wasm")!!.use { it.readBytes() }
			val encoded = java.util.Base64.getEncoder().encodeToString(bytes)
			Files.writeString(
				source,
				"""{"format":"anilife-provider","version":1,"fileName":"provider-fixture.wasm","data":"$encoded"}""",
			)
			val imported = ProviderCatalog(WasmProviderFileStore(providers)).import(source)
			assertEquals("provider-fixture.wasm", imported.name)
			assertTrue(Files.isRegularFile(providers.resolve("provider-fixture.wasm")))
		} finally {
			root.toFile().deleteRecursively()
		}
	}

	@Test
	fun realComponentizeJsBundleIsRejectedWithoutOutOfMemory() {
		val source = System.getenv("ANILIFE_TEST_JS_PROVIDER")
		assumeTrue(source != null, "Set ANILIFE_TEST_JS_PROVIDER to a componentize-js bundle")
		val root = Files.createTempDirectory("provider-js-bundle")
		val path = root.resolve("unknown-provider.wasm")
		val before = usedHeapBytes()
		try {
			Files.copy(Path.of(source), path)
			val loader = WasmAnimeProviders(WasmProviderFileStore(root))
			val validation = loader.validateImported(path)
			assertEquals(ImportedProviderState.Invalid, validation.state)
			assertTrue(validation.reason!!.contains("4 MiB"), validation.reason)
			assertEquals(0, loader.activeInstanceCount())
			val after = usedHeapBytes()
			assertTrue(after < before + 512L * 1024 * 1024, "Rejection allocated too much memory: before=$before after=$after")
		} finally {
			Files.deleteIfExists(path)
			Files.deleteIfExists(root)
		}
	}

	private fun usedHeapBytes(): Long {
		val runtime = Runtime.getRuntime()
		return runtime.totalMemory() - runtime.freeMemory()
	}

	@Test
	fun missingFileIsReportedAsInvalidRatherThanCrashing() {
		val root = Files.createTempDirectory("provider-missing")
		try {
			val validation = WasmAnimeProviders(WasmProviderFileStore(root))
				.validateImported(root.resolve(Path.of("missing.wasm")))
			assertEquals(ImportedProviderState.Invalid, validation.state)
			assertTrue(validation.reason!!.contains("missing"), validation.reason)
		} finally {
			Files.deleteIfExists(root)
		}
	}
}