package me.enivzoy.anilife.app.ui

import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.renderComposeScene
import me.enivzoy.anilife.app.data.AppSettings
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class HomeCarouselLayerTest {
    @Test
    fun theCarouselOnlyCapturesAPreviewWhenItIsTheDragSource() {
        var captures = 0
        renderComposeScene(640, 240) {
            AniLifeTheme(AppSettings()) {
                HomeCarousel(
                    title = "Trending",
                    items = listOf(1, 2, 3),
                    itemKey = { it },
                    state = androidx.compose.foundation.lazy.rememberLazyListState(),
                    infinite = true,
                    page = 1,
                    availablePages = 1,
                    onPage = {},
                    dragSource = false,
                    onPreview = { captures++ },
                ) { number -> Text(number.toString()) }
            }
        }.use { }
        assertEquals(0, captures)
    }
}