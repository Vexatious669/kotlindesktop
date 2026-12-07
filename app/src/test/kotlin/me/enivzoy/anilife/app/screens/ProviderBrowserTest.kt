package me.enivzoy.anilife.app.screens

import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import me.enivzoy.anilife.app.data.ImportedProviderState
import me.enivzoy.anilife.app.data.ImportedProviderStatus
import me.enivzoy.anilife.app.data.ImportedWasmProvider

class ProviderBrowserTest {
	private val providers = listOf(
		provider("Alpha.wasm", ImportedProviderState.Ready),
		provider("Beta.wasm", ImportedProviderState.Unsupported),
		provider("Bad.wasm", ImportedProviderState.Invalid),
	)

	private fun provider(name: String, state: ImportedProviderState) =
		ImportedProviderStatus(ImportedWasmProvider(name, Paths.get(name), 1024, "hash"), state)

	@Test
	fun filtersByTrimmedNameAndActualValidationState() {
		assertEquals(providers, filterProviders(providers, " ", null))
		assertEquals(listOf(providers[0]), filterProviders(providers, " ALPHA ", ImportedProviderState.Ready))
		assertEquals(listOf(providers[1]), filterProviders(providers, "", ImportedProviderState.Unsupported))
		assertEquals(listOf(providers[2]), filterProviders(providers, "bad", ImportedProviderState.Invalid))
		assertEquals(emptyList(), filterProviders(providers, "alpha", ImportedProviderState.Invalid))
	}

	@Test
	fun columnsFitWindowAndPagesClampAfterFilteringOrResize() {
		assertEquals(1, browserGridColumns(5, 100f, 180f))
		assertEquals(2, browserGridColumns(5, 366f, 180f))
		assertEquals(5, browserGridColumns(5, 924f, 180f))
		assertEquals(1, browserGridColumns(1, 2000f, 180f))
		val pageSize = browserGridColumns(5, 366f, 180f) * 4
		assertEquals(8, pageSize)
		assertEquals(3, serverPageCount(20, pageSize))
		assertEquals(2, serverPageIndex(9, 20, pageSize))
		assertEquals(0, serverPageIndex(2, 1, pageSize))
		assertEquals(0, serverPageIndex(1, 0, pageSize))
	}
}
