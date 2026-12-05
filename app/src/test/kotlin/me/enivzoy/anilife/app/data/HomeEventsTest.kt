package me.enivzoy.anilife.app.data

import kotlinx.coroutines.runBlocking
import me.enivzoy.anilife.core.model.AnimeCard
import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.test.*

class HomeEventsTest {
	private val country = """{"id":"chinese-new-year","title":"Chinese New Year","start":"2027-01-30","end":"2027-02-13","mode":"country","country":"CN","limit":21,"chineseTitles":true}"""
	private fun index(event: String = country) = """{"events":[$event]}"""

	@Test fun `inclusive dates and first active event`() {
		val first = parseHomeEvents(index()).single()
		assertFalse(first.active(LocalDate.parse("2027-01-29")))
		assertTrue(first.active(LocalDate.parse("2027-01-30")))
		assertTrue(first.active(LocalDate.parse("2027-02-13")))
		assertFalse(first.active(LocalDate.parse("2027-02-14")))
		val second = country.replace("chinese-new-year", "second")
		assertEquals(first, parseHomeEvents(index("$country,$second")).firstOrNull { it.active(first.start) })
		assertTrue(parseHomeEvents("""{"events":[]}""").isEmpty())
		assertTrue(parseHomeEvents("""{"enabled":false,"events":[$country]}""").isEmpty())
		assertTrue(parseHomeEvents(index(country.replace("\"mode\"", "\"enabled\":false,\"mode\""))).isEmpty())
	}

	@Test fun `reject invalid untrusted indexes`() {
		val bad = listOf(
			country.replace("2027-01-30", "2027-1-30"), country.replace("2027-02-13", "2027-02-30"),
			country.replace("2027-02-13", "2027-01-01"), country.replace("chinese-new-year", "bad/id"),
			country.replace("Chinese New Year", "x".repeat(121)), country.replace("\"CN\"", "\"cn\""),
			country.replace("\"limit\":21", "\"limit\":51"), country.replace("\"limit\":21", "\"limit\":0"),
			country.replace("\"limit\":21", "\"limit\":\"21\""), country.replace("true", "\"true\""),
			country.replace("\"mode\":\"country\",\"country\":\"CN\",\"limit\":21", "\"mode\":\"ids\",\"ids\":[1,1]"),
			country.replace("\"mode\":\"country\",\"country\":\"CN\",\"limit\":21", "\"mode\":\"ids\",\"ids\":[0]"),
			country.replace("\"mode\":\"country\",\"country\":\"CN\",\"limit\":21", "\"mode\":\"ids\",\"ids\":[${(1..51).joinToString()}]"),
		)
		bad.forEach { assertFails { parseHomeEvents(index(it)) } }
		assertFails { parseHomeEvents(index(List(51) { country.replace("chinese-new-year", "event-$it") }.joinToString())) }
		assertFails { parseHomeEvents(index("$country,$country")) }
		assertFails { parseHomeEvents("{}") }
	}

	@Test fun `curated retrieval orders filters and translates without changing canonical titles`() = runBlocking {
		val curated = country.replace("\"mode\":\"country\",\"country\":\"CN\",\"limit\":21", "\"mode\":\"ids\",\"ids\":[3,2,1,4]")
		val calls = mutableListOf<String>()
		val service = HomeEventService(
			fetch = { url, _ -> calls += url; if (url == EVENT_INDEX_URL) index(curated) else """[{"id":3,"title":"中文"}]""" },
			idCards = { ids -> assertEquals(listOf(3L, 2L, 1L, 4L), ids); listOf(
				AnimeCard(1, "adult", isAdult = true), AnimeCard(2, "ecchi", genres = listOf("Ecchi")),
				AnimeCard(3, "original", titleRomaji = "original"), AnimeCard(4, "last")) },
		)
		val row = service.row(service.index().single(), true)!!
		assertEquals(listOf(3L, 4L), row.cards.map { it.id })
		assertEquals("中文", row.cards.first().title)
		assertEquals("original", row.cards.first().titleRomaji)
		assertEquals(listOf(EVENT_INDEX_URL, CHINESE_TITLES_URL), calls)
	}

	@Test fun `country retrieval is bounded and translation failure falls back`() = runBlocking {
		val service = HomeEventService(fetch = { _, _ -> error("offline") }, countryCards = { code, limit ->
			assertEquals("CN", code); assertEquals(21, limit)
			listOf(AnimeCard(1, "default"), AnimeCard(2, "adult", isAdult = true))
		})
		assertEquals(listOf("default"), service.row(parseHomeEvents(index()).single(), false)!!.cards.map { it.title })
		assertFails { service.index() }
		Unit
	}
}
