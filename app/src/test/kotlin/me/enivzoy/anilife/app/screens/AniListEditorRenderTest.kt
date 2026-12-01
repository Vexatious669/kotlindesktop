package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import me.enivzoy.anilife.app.data.AniListListEntry
import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.data.AniListScoreFormat
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.AniLifeTheme
import me.enivzoy.anilife.core.model.AnimeCard
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class AniListEditorRenderTest {
    @Test
    fun theEditorRendersForLongTitlesAndEveryScoreFormat() {
        val entry = AniListListEntry(
            entryId = 1L,
            anime = AnimeCard(id = 21, title = "One Piece: A Very Long Title That Should Wrap Or Truncate", episodes = 1184),
            status = AniListListStatus.CURRENT,
            progress = 1180,
            score = 9.0,
            updatedAt = 0L,
        )
        val output = System.getenv("ANILIFE_EDITOR_PREVIEW_DIR")?.let(Path::of)
            ?: Files.createTempDirectory("anilist-editor")
        Files.createDirectories(output)
        for (format in AniListScoreFormat.entries) {
            val path = output.resolve("editor-${format.name}.png")
            val scene = ImageComposeScene(900, 720, Density(1f)) {
                AniLifeTheme(AppSettings()) {
                    Box(
                        Modifier.fillMaxSize().background(AniLifeColors.Background).padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EntryEditorSurface(
                            entry = entry,
                            scoreFormat = format,
                            busy = false,
                            status = entry.status,
                            onStatusChange = {},
                            progressText = entry.progress.toString(),
                            onProgressChange = {},
                            progressValid = true,
                            total = entry.anime.episodes,
                            score = entry.score,
                            onScoreChange = {},
                            dirty = true,
                            onClose = {},
                            onDeleteRequest = {},
                            onSave = {},
                        )
                    }
                }
            }
            try {
                var bytes = ByteArray(0)
                for (frame in 0..8) {
                    val image = scene.render(frame * 40_000_000L)
                    bytes = image.encodeToData()!!.use { it.bytes }
                }
                Files.write(path, bytes)
            } finally {
                scene.close()
            }
        }
        assertTrue(Files.size(output.resolve("editor-POINT_10.png")) > 2_000)
    }
}