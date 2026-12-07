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
}
