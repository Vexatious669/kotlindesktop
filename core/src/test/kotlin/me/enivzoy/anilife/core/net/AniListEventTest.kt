package me.enivzoy.anilife.core.net

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.http.HttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AniListEventTest {
	@Test fun `event requests are bounded and reject unsafe metadata`() = runBlocking {
		val requests = mutableListOf<String>()
		val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
		server.createContext("/") { exchange ->
			requests += exchange.requestBody.bufferedReader().readText()
			val body = """{"data":{"Page":{"media":[
				{"id":1,"isAdult":false,"genres":["Action"],"title":{"english":"Safe"}},
				{"id":2,"isAdult":true,"genres":[],"title":{"english":"Adult"}},
				{"id":3,"genres":[],"title":{"english":"Unknown adult"}},
				{"id":4,"isAdult":false,"title":{"english":"Unknown genres"}}
			]}}}""".toByteArray()
			exchange.sendResponseHeaders(200, body.size.toLong())
			exchange.responseBody.use { it.write(body) }
		}
		server.start()
		try {
			val client = AniListClient(http = HttpClient.newHttpClient(), endpoint = "http://127.0.0.1:${server.address.port}")
			assertEquals(listOf(1L), client.eventCountryCards("CN", 21).map { it.id })
			assertEquals(listOf(1L), client.eventCardsByIds(listOf(1, 2, 3, 4)).map { it.id })
			assertTrue(requests[0].contains("countryOfOrigin"))
			assertTrue(requests[0].contains("POPULARITY_DESC"))
			assertTrue(requests[1].contains("id_in"))
			assertFailsWith<IllegalArgumentException> { client.eventCountryCards("cn", 1) }
			assertFailsWith<IllegalArgumentException> { client.eventCardsByIds(List(51) { 1 }) }
		} finally { server.stop(0) }
		Unit
	}
}
