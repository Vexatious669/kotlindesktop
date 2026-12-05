package me.enivzoy.anilife.app.player

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import me.enivzoy.anilife.core.net.RecapFinder
import me.enivzoy.anilife.mpv.Event
import me.enivzoy.anilife.mpv.Mpv
import org.junit.jupiter.api.Assumptions.assumeTrue

class RecapPlaybackIntegrationTest {
	@Test
	fun youtubeSearchResultResolvesAndLoadsWithExternalAudio(): Unit = runBlocking {
		val library = System.getenv("ANILIFE_TEST_MPV_LIBRARY")
		val downloader = System.getenv("ANILIFE_TEST_DISCO_YTDLP")
		assumeTrue(!library.isNullOrBlank() && !downloader.isNullOrBlank(), "Opt-in YouTube and mpv test")
		val executable = File(downloader!!)
		val results = RecapFinder.find("Horimiya", executable)
		assertTrue(results.isNotEmpty(), "No search results")
		val stream = assertNotNull(RecapFinder.resolveStream(results.first().id, executable))
		val mpv = Mpv(libraryPath = library, initialOptions = listOf("vo" to "null", "ao" to "null", "pause" to "yes"))
		try {
			val loaded = CompletableDeferred<Unit>()
			mpv.startEvents { event -> if (event is Event.FileLoaded) loaded.complete(Unit) }
			mpv.loadfile(stream.videoUrl)
			withTimeout(30_000) { loaded.await() }
			stream.audioUrl?.let { audio ->
				mpv.addExternalAudio(audio)
				var aid: String? = null
				repeat(100) {
					aid = mpv.getStringProperty("aid")
					if (aid != null && aid != "no") return@repeat
					delay(100)
				}
				assertTrue(aid != null && aid != "no", "External audio was not attached")
			}
		} finally {
			mpv.shutdown()
		}
	}
}
