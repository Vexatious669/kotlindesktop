package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.data.LocalEpisode
import me.enivzoy.anilife.app.data.PortableImportResult
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.core.model.AnimeCard
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadFeedbackLanguageTest {
	@Test
	fun feedbackKeepsPluralisationAndDeletionDistinction() {
		assertEquals("Added 1 local episode across 2 matched anime.", DownloadFeedback.Added(1, 2).render(UiLanguage.ENGLISH))
		assertEquals("Added 0 local episodes across 2 matched anime.", DownloadFeedback.Added(0, 2).render(UiLanguage.ENGLISH))
		assertEquals("已为 2 部匹配的动画添加 1 个本地剧集。", DownloadFeedback.Added(1, 2).render(UiLanguage.SIMPLIFIED_CHINESE))
		assertEquals("Removed 1 episode from the library.", DownloadFeedback.RemovedSeries(1).render(UiLanguage.ENGLISH))
		assertEquals("Removed 2 episodes from the library.", DownloadFeedback.RemovedSeries(2).render(UiLanguage.ENGLISH))
		assertEquals("已删除第 1.5 集。", DownloadFeedback.RemovedEpisode("1.5", true).render(UiLanguage.SIMPLIFIED_CHINESE))
		assertTrue(DownloadFeedback.RemovedEpisode("1.5", false).render(UiLanguage.SIMPLIFIED_CHINESE).contains("原始文件已保留"))
	}

	@Test
	fun importFeedbackPreservesPathsAndLimitsMissingFileList() {
		val anime = AnimeCard(1, "Example")
		val episode = LocalEpisode(anime, 1.0, "sub", Path.of("example.mp4"), 100)
		val missing = (1..10).map { "C:\\100%\\episode$it.mkv" }
		val feedback = DownloadFeedback.Imported(PortableImportResult(listOf(anime), listOf(episode), missing))
		val english = feedback.render(UiLanguage.ENGLISH)
		val chinese = feedback.render(UiLanguage.SIMPLIFIED_CHINESE)
		assertTrue(english.startsWith("Imported 1 anime and 1 local episodes.\n\n10 listed episode file(s) were not found and were skipped:"))
		assertTrue(chinese.startsWith("已导入 1 部动画和 1 个本地剧集。"))
		missing.take(8).forEach { assertTrue(it in english && it in chinese) }
		assertFalse(missing[8] in english || missing[8] in chinese)
		assertTrue(english.endsWith("… and 2 more"))
		assertTrue(chinese.endsWith("……以及另外 2 项"))
		val none = DownloadFeedback.Imported(PortableImportResult(emptyList(), emptyList(), emptyList()))
		assertEquals("Imported 0 anime and 0 local episodes.", none.render(UiLanguage.ENGLISH))
	}
}
