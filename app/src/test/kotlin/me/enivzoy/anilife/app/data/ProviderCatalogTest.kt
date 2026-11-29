package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProviderCatalogTest {
	@Test
	fun bundledProvidersIncludeBuiltInCatalogAndEveryPackagedModule() = runBlocking {
		val providers = ProviderCatalog().bundled()
		assertEquals("Miruro", providers.first().name)
		assertTrue(providers.first().source.contains("Kotlin"))
		val modules = listOf("zoko", "megaplay", "animeonsen", "rift", "uniquestream", "anipm", "animeheaven", "animepahe", "anizone")
		assertEquals(10, providers.size)
		modules.forEach { module ->
			assertTrue(javaClass.getResource("/providers/$module.wasm") != null, "Missing bundled resource $module")
			assertTrue(providers.any { it.source.contains("$module.wasm") }, "Module $module not listed")
		}
		assertTrue(providers.drop(1).all { it.source.contains(".wasm") })
	}
}
