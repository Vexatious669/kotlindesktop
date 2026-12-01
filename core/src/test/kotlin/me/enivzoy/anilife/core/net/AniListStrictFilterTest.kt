package me.enivzoy.anilife.core.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.http.HttpClient
import kotlin.test.Test
import kotlin.test.assertEquals

class AniListStrictFilterTest {
    @Test
    fun strictFilterDropsEcchiUnlessDiscoForcesAdult() = runBlocking {
        val body = """
            {"data":{"Page":{"media":[
              {"id":1,"isAdult":false,"genres":["Action"],"title":{"english":"Normal"}},
              {"id":2,"isAdult":false,"genres":["Comedy","Ecchi"],"title":{"english":"Ecchi"}},
              {"id":3,"isAdult":true,"genres":["Ecchi"],"title":{"english":"Adult Ecchi"}}
            ],"pageInfo":{"hasNextPage":false}}}}
        """.trimIndent()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        server.start()
        try {
            val client = AniListClient(
                http = HttpClient.newHttpClient(),
                endpoint = "http://127.0.0.1:${server.address.port}",
            )
            assertEquals(listOf("Normal", "Ecchi"), client.search("x", showAdult = false).results.map { it.title })

            client.strictFilter = true
            assertEquals(listOf("Normal"), client.search("x", showAdult = false).results.map { it.title })
            assertEquals(listOf("Adult Ecchi"), client.search("x", showAdult = true).results.map { it.title })
        } finally {
            server.stop(0)
        }
    }
}