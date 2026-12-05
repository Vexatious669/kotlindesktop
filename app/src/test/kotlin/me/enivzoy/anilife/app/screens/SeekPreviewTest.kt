package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.thumbnails.ThumbnailIndex
import me.enivzoy.anilife.app.thumbnails.ThumbnailTimeline

@OptIn(ExperimentalComposeUiApi::class)
class SeekPreviewTest {
    @Test
    fun pointerMappingAndLabelsUseTheVisibleTrack() {
        assertEquals(0.0, seekSecondsAt(6f, 400f, 6f, 120.0))
        assertEquals(60.0, seekSecondsAt(200f, 400f, 6f, 120.0))
        assertEquals(120.0, seekSecondsAt(394f, 400f, 6f, 120.0))
        assertEquals("00:59", formatPlayerTime(59.9))
        assertEquals("01:00", formatPlayerTime(60.0))
    }

    @Test
    fun hoveringUpdatesThePreviewWithoutSeekingThePlayer() {
        var seekCalls = 0
        var seekedTo = -1.0
        var hoverMs: Long? = null
        val timeline = ThumbnailTimeline(
            ThumbnailIndex(
                fingerprint = "a".repeat(64),
                durationMs = 120_000,
                generatedAt = 0,
                complete = false,
                sheets = emptyList(),
                entries = emptyList(),
            ),
            Path.of("."),
        )
        val scene = ImageComposeScene(400, 120, Density(1f)) {
            Box(Modifier.fillMaxSize()) {
                PlayerSeekBar(
                    positionSeconds = 30.0,
                    durationSeconds = 120.0,
                    onSeek = { seekCalls++; seekedTo = it },
                    modifier = Modifier.fillMaxWidth(),
                    thumbnailTimeline = timeline,
                    onThumbnailMissing = { hoverMs = it },
                )
            }
        }
        scene.render(0)
        scene.sendPointerEvent(PointerEventType.Move, Offset(200f, 20f))
        scene.render(16_000_000)
        scene.render(32_000_000)
        assertEquals(0, seekCalls)
        assertTrue(hoverMs != null)
        assertEquals(60_000L, hoverMs)

        scene.sendPointerEvent(PointerEventType.Press, Offset(200f, 20f))
        scene.sendPointerEvent(PointerEventType.Release, Offset(200f, 20f))
        scene.render(48_000_000)
        assertEquals(1, seekCalls)
        assertEquals(60.0, seekedTo, 0.75)
    }
}