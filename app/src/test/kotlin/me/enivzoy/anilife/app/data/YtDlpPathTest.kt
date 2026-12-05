package me.enivzoy.anilife.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YtDlpPathTest {
    @Test
    fun candidatesAreUniqueAndUseThePlatformBinaryName() {
        val candidates = YtDlp.candidates()
        assertTrue(candidates.isNotEmpty())
        assertEquals(candidates.size, candidates.map { it.absolutePath.lowercase() }.distinct().size)
        val expected = if (System.getProperty("os.name").startsWith("Windows", true)) "yt-dlp.exe" else "yt-dlp"
        assertTrue(candidates.all { it.name == expected })
        assertTrue(candidates.all { it.parentFile?.name == "bin" })
    }
}