package me.enivzoy.anilife.core.net

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.enivzoy.anilife.core.model.HomeCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeCategoryTest {
	@Test
	fun categoryRequestsUsePagesCutoffAndDeduplicateAirings() = runBlocking {
		val requests = mutableListOf<String>()
		val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
		server.createContext("/") { exchange ->
			val request = exchange.requestBody.bufferedReader().readText()
			requests.add(request)
			val query = Json.parseToJsonElement(request).jsonObject["query"]!!.jsonPrimitive.content
			val body = if (query.contains("airingSchedules")) {
				"""{"data":{"Page":{"pageInfo":{"hasNextPage":true},"airingSchedules":[{"media":{"id":1,"isAdult":false}},{"media":{"id":1,"isAdult":false}},{"media":{"id":2,"isAdult":true}}]}}}"""
			} else {
				"""{"data":{"Page":{"pageInfo":{"hasNextPage":false},"media":[{"id":3,"isAdult":false}]}}}"""
			}.toByteArray()
			exchange.sendResponseHeaders(200, body.size.toLong())
			exchange.responseBody.use { it.write(body) }
		}
		server.start()
		try {
			val client = AniListClient(endpoint = "http://127.0.0.1:${server.address.port}/")
			val newest = client.homeCategory(HomeCategory.NEWEST, 2, 12345)
			assertEquals(listOf(1L), newest.cards.map { it.id })
			assertTrue(newest.hasMore)
			val request = Json.parseToJsonElement(requests.single()).jsonObject
			assertEquals("2", request["variables"]!!.jsonObject["page"]!!.jsonPrimitive.content)
			assertEquals("12345", request["variables"]!!.jsonObject["airedBefore"]!!.jsonPrimitive.content)
			assertTrue(request["query"]!!.jsonPrimitive.content.contains("perPage: 50"))
			val seasonal = client.homeCategory(HomeCategory.SEASONAL, 3, 12345, season = "WINTER", year = 2026)
			assertEquals(listOf(3L), seasonal.cards.map { it.id })
			assertFalse(seasonal.hasMore)
			val variables = Json.parseToJsonElement(requests.last()).jsonObject["variables"]!!.jsonObject
			assertEquals("WINTER", variables["season"]!!.jsonPrimitive.content)
			assertEquals("2026", variables["year"]!!.jsonPrimitive.content)
		} finally {
			server.stop(0)
		}
	}

	@Test
	fun recommendationsFilterMediaTypeAndAdultContent() = runBlocking {
		val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
		server.createContext("/") { exchange ->
			val body = """{"data":{"Media":{"recommendations":{"pageInfo":{"hasNextPage":true},"nodes":[{"mediaRecommendation":{"id":1,"type":"ANIME","isAdult":false}},{"mediaRecommendation":{"id":2,"type":"MANGA","isAdult":false}},{"mediaRecommendation":{"id":3,"type":"ANIME","isAdult":true}}]}}}}""".toByteArray()
			exchange.sendResponseHeaders(200, body.size.toLong())
			exchange.responseBody.use { it.write(body) }
		}
		server.start()
		try {
			val client = AniListClient(endpoint = "http://127.0.0.1:${server.address.port}/")
			val result = client.homeCategory(HomeCategory.RECOMMENDED, 1, 0, seedId = 42)
			assertEquals(listOf(1L), result.cards.map { it.id })
			assertTrue(result.hasMore)
		} finally {
			server.stop(0)
		}
	}
}
