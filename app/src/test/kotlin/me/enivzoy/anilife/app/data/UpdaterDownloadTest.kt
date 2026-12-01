package me.enivzoy.anilife.app.data

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import me.enivzoy.anilife.core.model.Update
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UpdaterDownloadTest {
    private val payload = ByteArray(12 * 1024 * 1024) { (it * 31 % 251).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(payload)
        .joinToString("") { "%02x".format(it) }

    @Test
    fun parallelRangesReassembleTheInstallerExactly() {
        withServer(::serveRange) { port ->
            val destination = Files.createTempDirectory("updater-ranges").resolve("anilife.msi")
            val progress = mutableListOf<Float>()
            val ok = Updater(HttpClient.newHttpClient()).download(
                Update("1.1.4-RELEASE", "", "http://127.0.0.1:$port/anilife.msi", payload.size.toLong(), hash),
                destination,
            ) { bytes, total -> progress += bytes * 100f / total!! }
            assertTrue(ok)
            assertContentEquals(payload, Files.readAllBytes(destination))
            assertTrue(progress.isNotEmpty())
            assertEquals(progress.sorted(), progress)
            assertEquals(100f, progress.last())
        }
    }

    @Test
    fun serversThatIgnoreRangesStillProduceTheInstaller() {
        withServer(
            handler = { exchange ->
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            },
        ) { port ->
            val destination = Files.createTempDirectory("updater-no-ranges").resolve("anilife.msi")
            val ok = Updater(HttpClient.newHttpClient()).download(
                Update("1.1.4-RELEASE", "", "http://127.0.0.1:$port/anilife.msi", payload.size.toLong(), hash),
                destination,
            )
            assertTrue(ok)
            assertContentEquals(payload, Files.readAllBytes(destination))
        }
    }

    @Test
    fun checksumStillBlocksAParallelDownloadFromBeingInstalled() {
        withServer(::serveRange) { port ->
            val root = Files.createTempDirectory("updater-bad-hash")
            val destination = root.resolve("anilife.msi")
            assertFailsWith<ChecksumException> {
                Updater(HttpClient.newHttpClient()).download(
                    Update("1.1.4-RELEASE", "", "http://127.0.0.1:$port/anilife.msi", payload.size.toLong(), "0000"),
                    destination,
                )
            }
            assertTrue(Files.notExists(destination))
            assertEquals(
                emptyList(),
                Files.list(root).use { stream -> stream.map { it.fileName.toString() }.toList() },
            )
        }
    }

    private fun serveRange(exchange: HttpExchange) {
        val header = exchange.requestHeaders.getFirst("Range")
        if (header == null) {
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
            return
        }
        val (start, end) = header.removePrefix("bytes=").split('-').map(String::toLong)
        val length = (end - start + 1).toInt()
        exchange.responseHeaders.set("Content-Range", "bytes $start-$end/${payload.size}")
        exchange.sendResponseHeaders(206, length.toLong())
        exchange.responseBody.use { it.write(payload, start.toInt(), length) }
    }

    private fun withServer(handler: (HttpExchange) -> Unit, block: suspend (Int) -> Unit) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newFixedThreadPool(8)
        server.createContext("/anilife.msi", handler)
        server.start()
        try {
            block(server.address.port)
        } finally {
            server.stop(0)
        }
    }
}