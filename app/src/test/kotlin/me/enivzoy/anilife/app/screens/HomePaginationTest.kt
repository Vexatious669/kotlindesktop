package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.core.model.AnimeCard
import kotlin.test.Test
import kotlin.test.assertEquals

class HomePaginationTest {
	@Test
	fun numberedPagesContainTwentyOneItemsAndStopAtThree() {
		val items = (1..80).toList()
		assertEquals((1..21).toList(), homePage(items, 1))
		assertEquals((22..42).toList(), homePage(items, 2))
		assertEquals((43..63).toList(), homePage(items, 3))
		assertEquals(3, homePageCount(items.size))
		assertEquals(1, homePageCount(20))
		assertEquals(2, homePageCount(22))
		assertEquals(listOf(43), homePage((1..43).toList(), 3))
	}

	@Test
	fun overlappingPagesKeepUniqueCardsInOrder() {
		fun card(id: Long) = AnimeCard(id = id, title = "Anime $id")
		assertEquals(listOf(1L, 2L, 3L), mergeHomeCards(listOf(card(1), card(2)), listOf(card(2), card(3))).map { it.id })
	}
}
