package me.enivzoy.anilife.app.screens

import java.nio.file.Files
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import me.enivzoy.anilife.app.data.AppSettingsStore
import me.enivzoy.anilife.app.data.HomeSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeReorderTest {
	@Test
	fun onlyRegisteredHandlesStartADrag() {
		val state = HomeDragState(LazyListState())
		state.handle(HomeSection.MOVIES, Rect(10f, 20f, 38f, 48f))
		assertEquals(HomeSection.MOVIES, state.handleAt(Offset(20f, 30f)))
		assertNull(state.handleAt(Offset(40f, 30f)))
		state.removeHandle(HomeSection.MOVIES)
		assertNull(state.handleAt(Offset(20f, 30f)))
	}

	@Test
	fun movesUpAndDownWithoutLosingHiddenSections() {
		val order = listOf(HomeSection.NEW_EPISODES, HomeSection.MOVIES, HomeSection.TOP_RATED, HomeSection.MY_LIBRARY)
		assertEquals(listOf(HomeSection.MOVIES, HomeSection.TOP_RATED, HomeSection.NEW_EPISODES, HomeSection.MY_LIBRARY),
			moveHomeSection(order, HomeSection.NEW_EPISODES, HomeSection.TOP_RATED))
		assertEquals(listOf(HomeSection.MY_LIBRARY, HomeSection.NEW_EPISODES, HomeSection.MOVIES, HomeSection.TOP_RATED),
			moveHomeSection(order, HomeSection.MY_LIBRARY, HomeSection.NEW_EPISODES))
		assertEquals(order, moveHomeSection(order, HomeSection.MOVIES, HomeSection.MOVIES))
		assertEquals(order, moveHomeSection(order, HomeSection.TRENDING_NOW, HomeSection.MOVIES))
	}

	@Test
	fun droppedOrderAndVisibilitySurviveRestart() {
		val root = Files.createTempDirectory("home-reorder")
		try {
			val file = root.resolve("settings.properties").toFile()
			val store = AppSettingsStore(file)
			val hidden = setOf(HomeSection.MOVIES)
			val expected = moveHomeSection(HomeSection.defaultOrder, HomeSection.TOP_RATED, HomeSection.NEW_EPISODES)
			store.update { it.copy(homeSectionOrder = expected, hiddenHomeSections = hidden) }
			val restored = AppSettingsStore(file).settings.value
			assertEquals(expected, restored.homeSectionOrder)
			assertEquals(hidden, restored.hiddenHomeSections)
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
