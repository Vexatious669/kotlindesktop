package me.enivzoy.anilife.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.URLClassLoader
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider

internal data class IndexAsset(val name: String, val url: String)

internal fun isIndexStatusOk(body: String): Boolean = body.trim() == "OK"

internal fun parseIndexAssets(body: String): List<IndexAsset> {
    val root = runCatching { Json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return emptyList()
    return root.mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val name = item["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        if (!name.matches(Regex("[A-Za-z0-9._-]+\\.wasm"))) return@mapNotNull null
        val url = item["download_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            ?: return@mapNotNull null
        IndexAsset(name, url)
    }
}

/**
 * Keeps the remote extension index in sync: kill switch, bootstrap script, and wasm modules.
 * Fails closed: until check.status answers exactly OK, nothing loads.
 */
object ExtensionIndexer {
    private const val STATUS_URL = "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/check.status"
    private const val SCRIPT_URL = "https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/run.java"
    private const val INDEX_URL = "https://api.github.com/repos/Enivzoy/extindex/contents/data"
    private const val USER_AGENT = "AniLife-ExtensionIndex"
    private const val MAX_STATUS_BYTES = 64L * 1024
    private const val MAX_SCRIPT_BYTES = 1L * 1024 * 1024
    private const val MAX_INDEX_BYTES = 4L * 1024 * 1024
    private const val SCRIPT_TIMEOUT_SECONDS = 60L
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableSyncing = MutableStateFlow(false)
    val syncing = mutableSyncing.asStateFlow()
    private val mutableEnabled = MutableStateFlow(false)
    val enabled = mutableEnabled.asStateFlow()
    private val mutableChecked = MutableStateFlow(false)
    val checked = mutableChecked.asStateFlow()

    @Volatile
    var isProviderSystemEnabled: Boolean = false
        private set

    fun start() {
        scope.launch { sync() }
    }

    internal fun setProviderSystemEnabledForTests(enabled: Boolean) {
        setEnabled(enabled)
    }

    suspend fun sync() {
        if (!mutableSyncing.compareAndSet(false, true)) return
        try {
            withContext(Dispatchers.IO) {
                val ok = runCatching { isIndexStatusOk(getText(STATUS_URL, MAX_STATUS_BYTES)) }
                    .onFailure { ProviderLog.warn("Provider status check failed", it) }
                    .getOrDefault(false)
                setEnabled(ok)
                mutableChecked.value = true
                if (!ok) ProviderLog.warn("Provider system disabled by check.status")
                runCatching { installScript() }
                    .onFailure { ProviderLog.warn("Extension bootstrap script failed", it) }
                runCatching { downloadProviders() }
                    .onFailure { ProviderLog.warn("Extension index sync failed", it) }
            }
        } finally {
            mutableSyncing.value = false
        }
    }

    private fun setEnabled(value: Boolean) {
        isProviderSystemEnabled = value
        mutableEnabled.value = value
    }

    private fun installScript() {
        val directory = portableUserDataDirectory()
        Files.createDirectories(directory.toPath())
        val script = directory.toPath().resolve("run.java")
        val bytes = getBytes(SCRIPT_URL, MAX_SCRIPT_BYTES)
        require(bytes.isNotEmpty()) { "Extension script is empty." }
        val temporary = Files.createTempFile(directory.toPath(), ".run-", ".java")
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, script, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
        runScript(script)
    }

    private fun runScript(script: Path) {
        val compiler = ToolProvider.getSystemJavaCompiler()
        if (compiler == null) {
            ProviderLog.warn("Extension script skipped: this runtime has no Java compiler")
            return
        }
        val source = Files.readString(script, StandardCharsets.UTF_8)
        val output = script.parent.resolve("run-classes")
        output.toFile().deleteRecursively()
        Files.createDirectories(output)
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        val self = runCatching {
            object {}.javaClass.protectionDomain?.codeSource?.location?.toURI()?.path
        }.getOrNull()
        val classpath = listOfNotNull(System.getProperty("java.class.path"), self)
            .filter(String::isNotBlank)
            .joinToString(File.pathSeparator)
        val compiled = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8).use { files ->
            val units = files.getJavaFileObjects(script.toFile())
            val options = buildList {
                add("-proc:none")
                add("-d")
                add(output.toString())
                if (classpath.isNotBlank()) {
                    add("-classpath")
                    add(classpath)
                }
            }
            compiler.getTask(null, files, diagnostics, options, null, units).call()
        }
        if (compiled != true) {
            val detail = diagnostics.diagnostics.firstOrNull()?.getMessage(null)
            ProviderLog.warn("Extension script did not compile${detail?.let { ": $it" }.orEmpty()}")
            return
        }
        val packageName = Regex("""(?m)^\s*package\s+([\w.]+)""").find(source)?.groupValues?.get(1)
        val className = Regex("""(?m)^\s*(?:public\s+)?(?:final\s+)?class\s+(\w+)""").find(source)
            ?.groupValues?.get(1) ?: "run"
        val qualified = listOfNotNull(packageName, className).joinToString(".")
        val loader = URLClassLoader(arrayOf(output.toUri().toURL()), javaClass.classLoader)
        val failure = AtomicReference<Throwable?>()
        val thread = Thread({
            try {
                val type = Class.forName(qualified, true, loader)
                type.getMethod("main", Array<String>::class.java).invoke(null, arrayOf<String>())
            } catch (throwable: Throwable) {
                failure.set(throwable)
            }
        }, "AniLife-ExtensionScript")
        thread.contextClassLoader = javaClass.classLoader
        thread.isDaemon = true
        thread.start()
        thread.join(SCRIPT_TIMEOUT_SECONDS * 1000)
        if (thread.isAlive) ProviderLog.warn("Extension script still running after ${SCRIPT_TIMEOUT_SECONDS}s")
        failure.get()?.let { ProviderLog.warn("Extension script failed", it) }
    }

    private fun downloadProviders() {
        val assets = parseIndexAssets(getText(INDEX_URL, MAX_INDEX_BYTES))
        if (assets.isEmpty()) {
            ProviderLog.info("Extension index has no wasm assets")
            return
        }
        val directory = WasmProviderFileStore().directory()
        Files.createDirectories(directory)
        var downloaded = 0
        for (asset in assets) {
            val target = directory.resolve(asset.name)
            if (Files.isRegularFile(target)) continue
            val temporary = Files.createTempFile(directory, ".${asset.name}-", ".part")
            try {
                val bytes = getBytes(asset.url, MAX_PROVIDER_MODULE_BYTES)
                require(bytes.size >= 8) { "Extension module is too short." }
                require(isWasmModule(bytes)) { "Extension module has no WebAssembly header." }
                Files.write(temporary, bytes)
                try {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                }
                downloaded++
            } catch (failure: Exception) {
                ProviderLog.warn("Could not download extension ${asset.name}", failure)
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
        if (downloaded > 0) ProviderLog.info("Downloaded $downloaded extension module(s)")
    }

    private fun getText(url: String, limit: Long): String =
        getBytes(url, limit).toString(Charsets.UTF_8)

    private fun getBytes(url: String, limit: Long): ByteArray {
        val uri = URI.create(url)
        require(uri.scheme == "https") { "Extension index requests must use HTTPS." }
        val host = uri.host?.lowercase() ?: error("Extension index URL has no host.")
        when (host) {
            "api.github.com" -> require(uri.path == "/repos/Enivzoy/extindex/contents/data") {
                "Extension index request has an unexpected API path."
            }
            "raw.githubusercontent.com" -> require(uri.path.orEmpty().startsWith("/Enivzoy/extindex/")) {
                "Extension index request has an unexpected repository path."
            }
            else -> error("Extension index host is not allowed: $host")
        }
        val request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json, text/plain, */*")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .GET()
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
        val body = response.body()
        try {
            if (response.statusCode() !in 200..299) {
                throw IllegalStateException("Extension index request failed (HTTP ${response.statusCode()}).")
            }
            return readCapped(body, limit)
        } finally {
            body.close()
        }
    }

    private fun readCapped(input: InputStream, limit: Long): ByteArray {
        val output = ByteArrayOutputStream(minOf(limit, 64L * 1024).toInt())
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= limit) { "Extension index response exceeded its size limit." }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun isWasmModule(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        val core = byteArrayOf(0, 0x61, 0x73, 0x6d, 1, 0, 0, 0)
        val component = byteArrayOf(0, 0x61, 0x73, 0x6d, 0x0d, 0, 1, 0)
        return bytes.copyOfRange(0, 8).contentEquals(core) || bytes.copyOfRange(0, 8).contentEquals(component)
    }
}