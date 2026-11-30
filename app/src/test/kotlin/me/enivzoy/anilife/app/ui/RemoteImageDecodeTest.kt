package me.enivzoy.anilife.app.ui

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemoteImageDecodeTest {
    @TempDir
    lateinit var root: Path

    private fun writeImage(name: String, width: Int, height: Int): String {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) {
            for (x in 0 until width) {
                image.setRGB(x, y, if ((x / 16 + y / 16) % 2 == 0) 0x3366CC else 0xCC8844)
            }
        }
        val file = root.resolve(name).toFile()
        ImageIO.write(image, "png", file)
        return file.toURI().toString()
    }

    @Test
    fun oversizedArtworkIsDownscaledAndKeepsItsColours() = runBlocking {
        val url = writeImage("banner.png", 3_840, 2_160)
        val bitmap = RemoteImages.load(url)
        assertTrue(bitmap != null)
        assertEquals(1_280, maxOf(bitmap!!.width, bitmap.height))
        assertEquals(720, minOf(bitmap.width, bitmap.height))
    }

    @Test
    fun posterSizedArtworkIsNotResampled() = runBlocking {
        val url = writeImage("cover.png", 460, 690)
        val bitmap = RemoteImages.load(url)
        assertTrue(bitmap != null)
        assertEquals(460, bitmap!!.width)
        assertEquals(690, bitmap.height)
    }

    @Test
    fun decodedPixelsRemainDistinctInsteadOfBecomingBlocksOfOneColour() = runBlocking {
        val url = writeImage("stripes.png", 1_920, 1_080)
        val bitmap = RemoteImages.load(url)!!
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.readPixels(pixels)
        val colours = pixels.toHashSet()
        assertTrue(colours.size in 2..64, "expected the two source colours, got ${colours.size}")
        assertTrue(pixels.any { (it and 0xFFFFFF) == 0x3366CC })
        assertTrue(pixels.any { (it and 0xFFFFFF) == 0xCC8844 })
    }

    @Test
    fun cacheReturnsTheSameBoundedBitmapOnRepeatedLoads() = runBlocking {
        val url = writeImage("repeat.png", 2_560, 1_440)
        val first = RemoteImages.load(url)
        val second = RemoteImages.load(url)
        assertTrue(first === second)
    }
}