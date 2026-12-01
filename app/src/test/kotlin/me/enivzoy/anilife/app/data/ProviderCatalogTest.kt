package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class ProviderCatalogTest {
    @Test
    fun noProvidersAreBundledAndAnEmptyDirectoryIsSafe() = runBlocking {
        val root = Files.createTempDirectory("empty-providers")
        try {
            val catalog = ProviderCatalog(WasmProviderFileStore(root))
            assertTrue(catalog.all().isEmpty())
            assertTrue(catalog.imported().isEmpty())
            assertTrue(catalog.importedWithStatus().isEmpty())
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}