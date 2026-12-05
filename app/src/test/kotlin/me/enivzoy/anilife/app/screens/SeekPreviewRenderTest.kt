package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.thumbnails.ThumbnailEntry
import me.enivzoy.anilife.app.thumbnails.ThumbnailIndex
import me.enivzoy.anilife.app.thumbnails.ThumbnailSheetInfo
import me.enivzoy.anilife.app.thumbnails.ThumbnailTimeline
import org.jetbrains.skia.Image as SkiaImage

@OptIn(ExperimentalComposeUiApi::class)
class SeekPreviewRenderTest {
    @Test
    fun cachedSpriteCellIsDrawnInsideTheHoverPopup() {
        val image = BufferedImage(812, 462, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = java.awt.Color(255, 0, 255)
            fillRect(0, 0, image.width, image.height)
            dispose()
        }
        val output = ByteArrayOutputStream()
        ImageIO.write(image, "png", output)
        val bitmap = SkiaImage.makeFromEncoded(output.toByteArray()).toComposeImageBitmap()
        val entry = ThumbnailEntry(60_000, 0, 2, 2, 160, 90)
        val timeline = ThumbnailTimeline(
            ThumbnailIndex(
                fingerprint = "b".repeat(64),
                durationMs = 120_000,
                generatedAt = 1,
                complete = false,
                sheets = listOf(ThumbnailSheetInfo(0, "sheet-000.jpg", 812, 462)),
                entries = listOf(entry),
            ),
            Path.of("."),
        )
        val scene = ImageComposeScene(400, 200, Density(1f)) {
            Box(Modifier.fillMaxSize()) {
                PlayerSeekBar(
                    positionSeconds = 30.0,
                    durationSeconds = 120.0,
                    onSeek = {},
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    thumbnailTimeline = timeline,
                    thumbnailImage = { bitmap },
                )
            }
        }
        scene.render(0)
        scene.sendPointerEvent(PointerEventType.Move, Offset(200f, 180f))
        scene.render(16_000_000)
        val frame = scene.render(32_000_000)
        val encoded = frame.encodeToData() ?: error("no rendered frame")
        encoded.use {
            val rendered = assertNotNull(ImageIO.read(ByteArrayInputStream(it.bytes)))
            var magenta = 0
            for (y in 0 until rendered.height step 2) {
                for (x in 0 until rendered.width step 2) {
                    val rgb = rendered.getRGB(x, y)
                    val red = (rgb shr 16) and 0xFF
                    val green = (rgb shr 8) and 0xFF
                    val blue = rgb and 0xFF
                    if (red > 180 && green < 90 && blue > 180) magenta++
                }
            }
            assertTrue(magenta > 500, "expected the magenta sprite cell in the popup, found $magenta samples")
        }
        scene.sendPointerEvent(PointerEventType.Exit, Offset(200f, 180f))
        val hidden = scene.render(48_000_000).encodeToData() ?: error("no rendered frame")
        hidden.use {
            val rendered = assertNotNull(ImageIO.read(ByteArrayInputStream(it.bytes)))
            var magenta = 0
            for (y in 0 until rendered.height step 2) {
                for (x in 0 until rendered.width step 2) {
                    val rgb = rendered.getRGB(x, y)
                    val red = (rgb shr 16) and 0xFF
                    val green = (rgb shr 8) and 0xFF
                    val blue = rgb and 0xFF
                    if (red > 180 && green < 90 && blue > 180) magenta++
                }
            }
            assertTrue(magenta == 0, "preview should hide after the pointer leaves, found $magenta samples")
        }
    }
}