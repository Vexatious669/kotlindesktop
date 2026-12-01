package me.enivzoy.anilife.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExtensionIndexerTest {
    @Test
    fun statusMustBeExactlyOkAfterTrimming() {
        assertTrue(isIndexStatusOk("OK"))
        assertTrue(isIndexStatusOk("  OK\n"))
        assertFalse(isIndexStatusOk("ok"))
        assertFalse(isIndexStatusOk("OK!"))
        assertFalse(isIndexStatusOk(""))
    }

    @Test
    fun indexKeepsOnlySafeWasmAssetsWithHttpsDownloads() {
        val body = """
            [
              {"name": ".gitkeep", "download_url": null},
              {"name": "good.wasm", "download_url": "https://raw.githubusercontent.com/Enivzoy/extindex/main/data/good.wasm"},
              {"name": "disallowed.wasm", "download_url": "http://example.test/disallowed.wasm"},
              {"name": "../escape.wasm", "download_url": "https://raw.githubusercontent.com/Enivzoy/extindex/main/data/../escape.wasm"},
              {"name": "missing-url.wasm", "download_url": null}
            ]
        """.trimIndent()
        assertEquals(
            listOf(IndexAsset("good.wasm", "https://raw.githubusercontent.com/Enivzoy/extindex/main/data/good.wasm")),
            parseIndexAssets(body),
        )
        assertTrue(parseIndexAssets("not json").isEmpty())
    }
}