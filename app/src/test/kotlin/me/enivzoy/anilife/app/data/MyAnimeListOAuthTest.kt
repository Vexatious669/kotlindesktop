package me.enivzoy.anilife.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MyAnimeListOAuthTest {
    @Test
    fun authorizationUrlUsesPlainPkceAndEncodesEveryValue() {
        val url = malAuthorizationUrl("client 123", "http://localhost:8765", "state value", "verifier-value")
        assertTrue(url.startsWith(MyAnimeListSync.AUTHORIZE + "?"))
        val query = url.substringAfter('?').split('&').associate { part ->
            val key = URLDecoder.decode(part.substringBefore('='), StandardCharsets.UTF_8)
            val value = URLDecoder.decode(part.substringAfter('='), StandardCharsets.UTF_8)
            key to value
        }
        assertEquals("code", query["response_type"])
        assertEquals("client 123", query["client_id"])
        assertEquals("state value", query["state"])
        assertEquals("http://localhost:8765", query["redirect_uri"])
        assertEquals("verifier-value", query["code_challenge"])
        assertEquals("plain", query["code_challenge_method"])
    }

    @Test
    fun callbackSeparatesAuthorizationCodeFromDenial() {
        val ok = parseMalCallback("code=abc%2Fdef&state=xyz")
        assertEquals("abc/def", ok.code)
        assertEquals("xyz", ok.state)
        assertNull(ok.error)

        val denied = parseMalCallback("error=access_denied&error_description=User+denied+access&state=s")
        assertNull(denied.code)
        assertEquals("access_denied", denied.error)
        assertEquals("User denied access", denied.errorDescription)

        assertNull(parseMalCallback(null).code)
        assertNull(parseMalCallback("").error)
    }

    @Test
    fun malIsConfiguredOutOfTheBoxWithTheBuiltInApp() {
        MyAnimeListSync.configure()
        assertTrue(MyAnimeListSync.isConfigured())
        assertEquals("http://localhost:8765", MyAnimeListSync.redirectUri())
    }

    @Test
    fun redirectTargetOnlyAcceptsLoopbackHttpWithAPort() {
        assertEquals(8765, malRedirectTarget("http://localhost:8765")?.port)
        assertEquals(9000, malRedirectTarget("http://127.0.0.1:9000/callback")?.port)
        assertNull(malRedirectTarget("https://localhost:8765"))
        assertNull(malRedirectTarget("http://example.com:8765"))
        assertNull(malRedirectTarget("http://localhost"))
        assertNull(malRedirectTarget("not a uri"))
    }

    @Test
    fun callbackOutcomeRequiresTheSameStateBeforeExchangingTheCode() {
        val code = MalCallback("abc", "state-1", null, null)
        assertEquals(MalCallbackOutcome.Code("abc"), malCallbackOutcome(code, "state-1"))
        assertTrue(malCallbackOutcome(code, "state-2") is MalCallbackOutcome.Failure)

        val denied = MalCallback(null, "state-1", "access_denied", "User denied")
        val failure = malCallbackOutcome(denied, "state-1") as MalCallbackOutcome.Failure
        assertTrue(failure.denied)

        assertEquals(
            MalCallbackOutcome.Waiting,
            malCallbackOutcome(MalCallback(null, null, null, null), "state-1"),
        )
    }

    @Test
    fun listRequestAsksForCoverArtEpisodeCountAndListFields() {
        val decoded = URLDecoder.decode(MalListPages.firstUrl(MyAnimeListSync.API), StandardCharsets.UTF_8)
        assertTrue(decoded.contains("main_picture"))
        assertTrue(decoded.contains("num_episodes"))
        assertTrue(decoded.contains("media_type"))
        assertTrue(decoded.contains("num_episodes_watched"))
        assertTrue(decoded.contains("is_rewatching"))
        assertTrue(decoded.contains("updated_at"))
        assertTrue(decoded.contains("limit=1000"))
    }

    @Test
    fun listResponseReadsTheResponseSideFieldSpellings() {
        val body = """
            {
              "data": [{
                "node": {
                  "id": 21,
                  "title": "One Piece",
                  "num_episodes": 1184,
                  "media_type": "tv",
                  "main_picture": {"medium": "https://cdn/mal-21.jpg", "large": "https://cdn/mal-21-large.jpg"}
                },
                "list_status": {
                  "status": "watching",
                  "score": 9,
                  "num_episodes_watched": 1050,
                  "is_rewatching": false,
                  "updated_at": "2026-11-30T10:00:00+00:00",
                  "tags": ["pirate"]
                }
              }]
            }
        """.trimIndent()
        val entry = MalListPages.parse(Json.parseToJsonElement(body).jsonObject).single()
        assertEquals(21L, entry.id)
        assertEquals("One Piece", entry.title)
        assertEquals(1050, entry.watched)
        assertEquals(9, entry.score)
        assertEquals(1184, entry.episodes)
        assertEquals("tv", entry.mediaType)
        assertEquals("https://cdn/mal-21.jpg", entry.picture)
        assertEquals(listOf("pirate"), entry.tags)
        assertEquals(1_796_032_800L, entry.updatedAt)
    }

    @Test
    fun statisticsUseTheLiveMyAnimeListFieldNames() {
        val body = """
            {
              "num_items_watching": 3,
              "num_items_completed": 20,
              "num_items_on_hold": 5,
              "num_items_dropped": 4,
              "num_items_plan_to_watch": 10,
              "num_items": 42,
              "num_days_watched": 12.5,
              "num_episodes": 680,
              "mean_score": 7.8
            }
        """.trimIndent()
        val stats = parseMalStatistics(Json.parseToJsonElement(body).jsonObject)!!
        assertEquals(3, stats.watching)
        assertEquals(20, stats.completed)
        assertEquals(5, stats.onHold)
        assertEquals(4, stats.dropped)
        assertEquals(10, stats.planToWatch)
        assertEquals(42, stats.items)
        assertEquals(12.5, stats.daysWatched)
        assertEquals(680, stats.episodes)
        assertEquals(7.8, stats.meanScore)
        assertNull(parseMalStatistics(null))
    }
}