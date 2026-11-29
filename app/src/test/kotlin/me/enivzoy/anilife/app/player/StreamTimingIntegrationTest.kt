package me.enivzoy.anilife.app.player

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertTrue

class StreamTimingIntegrationTest {
	@Test
	fun httpHlsPlaybackAdvancesWithoutLargeUnrequestedJumps() {
		val directory = System.getenv("ANILIFE_TEST_HLS_DIR")?.let(::File)
		if (directory == null || !File(directory, "stream.m3u8").isFile) {
			println("Set ANILIFE_TEST_HLS_DIR to a local HLS fixture to run the stream timing test")
			return
		}
		val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
		val executor = Executors.newCachedThreadPool()
		server.executor = executor
		server.createContext("/") { exchange ->
			val name = exchange.requestURI.path.substringAfterLast('/')
			val file = File(directory, name)
			if (!file.isFile) {
				exchange.sendResponseHeaders(404, -1)
			} else {
				exchange.responseHeaders.add("Content-Type", if (name.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t")
				exchange.sendResponseHeaders(200, file.length())
				exchange.responseBody.use { output -> file.inputStream().use { it.copyTo(output) } }
			}
			exchange.close()
		}
		server.start()
		val engine = MpvPlaybackEngine(url = "http://127.0.0.1:${server.address.port}/stream.m3u8")
		engine.start()
		try {
			val loadDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
			while (engine.videoFrame == null && engine.error == null && System.nanoTime() < loadDeadline) Thread.sleep(25)
			assertTrue(engine.videoFrame != null, "stream did not produce video: ${engine.error}")
			val start = System.nanoTime()
			val initial = engine.positionSeconds
			var previous = initial
			while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(12)) {
				Thread.sleep(100)
				val position = engine.positionSeconds
				assertTrue(position >= previous - 1.0 && position <= previous + 3.0, "unexpected jump $previous -> $position")
				previous = position
			}
			val advance = previous - initial
			assertTrue(advance in 8.0..16.0, "12 seconds of playback advanced $advance seconds")
		} finally {
			engine.close()
			server.stop(0)
			executor.shutdownNow()
		}
	}
}
