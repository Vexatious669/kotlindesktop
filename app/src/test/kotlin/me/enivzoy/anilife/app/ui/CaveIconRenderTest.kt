package me.enivzoy.anilife.app.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue
import me.enivzoy.anilife.app.Screen
import me.enivzoy.anilife.app.data.AppSettings

@OptIn(ExperimentalComposeUiApi::class)
class CaveIconRenderTest {
	@Test
	fun sidebarRendersCaveEntryInBothModes() {
		for (inCave in listOf(false, true)) {
			val scene = ImageComposeScene(64, 640, Density(1f)) {
				AniLifeTheme(AppSettings()) {
					AppSidebar(current = Screen.Home, onNavigate = {}, onRandom = {}, sillyMode = inCave)
				}
			}
			try {
				var bytes = ByteArray(0)
				for (frame in 0..8) bytes = scene.render(frame * 40_000_000L).encodeToData()!!.use { it.bytes }
				assertTrue(bytes.size > 2000)
				System.getenv("ANILIFE_SIDEBAR_PREVIEW_DIR")?.let { output ->
					Files.write(Path.of(output, "cave-sidebar-$inCave.png"), bytes)
				}
			} finally {
				scene.close()
			}
		}
	}
}
