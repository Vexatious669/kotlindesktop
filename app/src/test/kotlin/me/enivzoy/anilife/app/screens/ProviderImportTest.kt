package me.enivzoy.anilife.app.screens

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ProviderImportTest {
	@Test
	fun importsEverySelectedFileAndReportsEachFailure() = runBlocking {
		val files = listOf(File("one.wasm"), File("bad.json"), File("two.wasm"), File("bad.wasm"))
		val attempted = mutableListOf<String>()
		val failures = importProviderFiles(files) { file ->
			attempted += file.name
			if (file.name.startsWith("bad")) error("Invalid provider")
		}
		assertEquals(files.map { it.name }, attempted)
		assertEquals(listOf("bad.json: Invalid provider", "bad.wasm: Invalid provider"), failures)
	}

	@Test
	fun cancellationStopsTheImport() = runBlocking {
		val attempted = mutableListOf<String>()
		assertFailsWith<CancellationException> {
			importProviderFiles(listOf(File("first.wasm"), File("second.wasm"))) { file ->
				attempted += file.name
				throw CancellationException("Cancelled")
			}
		}
		assertEquals(listOf("first.wasm"), attempted)
	}
}
