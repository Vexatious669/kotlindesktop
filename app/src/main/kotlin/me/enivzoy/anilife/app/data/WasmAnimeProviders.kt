package me.enivzoy.anilife.app.data

import ai.tegmentum.wasmtime4j.WasmRuntime
import ai.tegmentum.wasmtime4j.component.Component
import ai.tegmentum.wasmtime4j.component.ComponentEngine
import ai.tegmentum.wasmtime4j.component.ComponentHostFunction
import ai.tegmentum.wasmtime4j.component.ComponentInstance
import ai.tegmentum.wasmtime4j.component.ComponentLinker
import ai.tegmentum.wasmtime4j.component.ComponentVal
import ai.tegmentum.wasmtime4j.factory.WasmRuntimeFactory
import kotlinx.coroutines.CancellationException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPInputStream
import me.enivzoy.anilife.core.diagnostics.ResourceTracker

internal data class WasmAnimeTitle(
    val anilistId: Long,
    val malId: Long?,
    val titles: List<String>,
)

internal class WasmAnimeProviders(
    private val files: WasmProviderFileStore = WasmProviderFileStore(),
) {
    private val runtime: WasmRuntime by lazy { WasmRuntimeFactory.create() }
    private val engine: ComponentEngine by lazy { runtime.createComponentEngine() }
    private val bundled: List<BundledModule> by lazy { loadProviders() }
    private val compiled: List<LoadedProvider> get() = bundled.mapNotNull { it.provider }

    fun sources(title: WasmAnimeTitle, episode: Double, dub: Boolean, refresh: Boolean = false): List<AnimeVideoSource> {
        val owner = title.titles.firstOrNull() ?: "video provider"
        // wasm provider stores are browser sandboxes; close them after each lookup
        ResourceTracker.webViewCreated(owner)
        return try {
            val providers = try {
                compiled + importedProviders()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ProviderLog.warn("Could not load imported video providers", failure)
                compiled
            }
            providers.flatMap { provider ->
                try {
                    provider.sources(title, episode, dub, refresh)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ProviderLog.warn("Provider ${provider.name} failed resolving episode=$episode dub=$dub", failure)
                    emptyList()
                }
            }
        } finally {
            ResourceTracker.webViewDestroyed()
        }
    }

    fun bundledProviderInfo(): List<ProviderInfo> = bundled.map { module ->
        ProviderInfo(
            name = module.provider?.name ?: module.file.removeSuffix(".wasm"),
            source = if (module.provider != null) "Bundled · ${module.file}" else "Bundled · ${module.file} · Failed to initialize; see logs",
        )
    }

    private inner class BundledModule(val file: String, val provider: LoadedProvider?)

    private fun loadProviders(): List<BundledModule> = PROVIDER_FILES.map { file ->
        val provider = runCatching {
            val bytes = javaClass.getResourceAsStream("/providers/$file")?.use { it.readBytes() }
                ?: error("Bundled provider $file is missing.")
            loadModule(file, bytes)
        }.onFailure { failure -> ProviderLog.warn("Could not initialize bundled provider $file", failure) }.getOrNull()
        if (provider != null) ProviderLog.info("Initialized bundled provider $file as ${provider.name}")
        BundledModule(file, provider)
    }

    private fun loadModule(label: String, bytes: ByteArray): LoadedProvider {
        val component = engine.compileComponent(bytes, label)
        val info = invokeInfo(component)
        return LoadedProvider(component, info.first, info.second)
    }

    private val importedCache = ConcurrentHashMap<String, Pair<Long, LoadedProvider?>>()

    internal fun importedProviderStatus(path: Path): Boolean = loadImported(path) != null

    private fun loadImported(path: Path): LoadedProvider? {
        val key = path.toString()
        val stamp = Files.getLastModifiedTime(path).toMillis() * 31 + Files.size(path)
        val cached = importedCache[key]
        if (cached != null && cached.first == stamp) return cached.second
        val loaded = runCatching { loadModule(path.fileName.toString(), Files.readAllBytes(path)) }
            .onFailure { ProviderLog.warn("Could not initialize imported provider ${path.fileName}", it) }
            .getOrNull()
        if (loaded != null) ProviderLog.info("Initialized imported provider ${path.fileName} as ${loaded.name}")
        importedCache[key] = stamp to loaded
        return loaded
    }

    private fun importedProviders(): List<LoadedProvider> {
        val directory = files.directory()
        if (!Files.isDirectory(directory)) return emptyList()
        val modules: List<Path> = Files.list(directory).use { paths ->
            paths.filter { path ->
                val name = path.fileName.toString()
                Files.isRegularFile(path) && name.endsWith(".wasm", ignoreCase = true) && !name.startsWith(".")
            }.sorted(compareBy(String.CASE_INSENSITIVE_ORDER) { it.fileName.toString() }).toList()
        }
        importedCache.keys.retainAll(modules.map { it.toString() }.toSet())
        return modules.mapNotNull(::loadImported)
    }

    private fun invokeInfo(component: Component): Pair<String, Set<String>> {
        val linker = linker(emptySet(), ConcurrentHashMap())
        val store = runtime.createStore(engine.engine, FUEL_LIMIT, MEMORY_LIMIT_BYTES, CALL_TIMEOUT_SECONDS)
        return try {
            val instance = linker.instantiate(store, component)
            try {
                val info = instance.invoke("info") as? Map<*, *> ?: error("Provider info was not a record.")
                val name = info["name"] as? String ?: info["id"] as? String ?: "Video provider"
                val hosts = (info["hosts"] as? List<*>)?.mapNotNull { it as? String }?.toSet().orEmpty()
                name to hosts
            } finally {
                instance.close()
            }
        } finally {
            store.close()
            linker.close()
        }
    }

    private inner class LoadedProvider(
        private val component: Component,
        val name: String,
        private val hosts: Set<String>,
    ) {
        private val cache = ConcurrentHashMap<String, CacheValue>()

        fun sources(title: WasmAnimeTitle, episode: Double, dub: Boolean, refresh: Boolean): List<AnimeVideoSource> {
            if (refresh) cache.clear()
            val linker = linker(hosts, cache)
            val store = runtime.createStore(engine.engine, FUEL_LIMIT, MEMORY_LIMIT_BYTES, CALL_TIMEOUT_SECONDS)
            try {
                val instance = linker.instantiate(store, component)
                try {
                    val malId: Optional<Long> = title.malId
                        ?.coerceIn(0, UINT32_MAX)
                        ?.let { Optional.of<Long>(it) }
                        ?: Optional.empty<Long>()
                    val query = mapOf<String, Any>(
                        "anilist-id" to title.anilistId.coerceIn(0, UINT32_MAX),
                        "mal-id" to malId,
                        "titles" to title.titles.distinct(),
                        "episode" to episode,
                        "dub" to dub,
                    )
                    val result = instance.invoke("servers", query) as? Map<*, *>
                        ?: error("Provider servers response was not a result record.")
                    if (result["isOk"] != true) {
                        ProviderLog.warn("Provider $name returned an error for episode=$episode dub=$dub: ${result["err"]}")
                        return emptyList()
                    }
                    val servers = result["ok"] as? List<*> ?: error("Provider servers response did not contain a server list.")
                    val sources = servers.flatMap { value -> ProviderServerParser.parse(value, name, dub) }
                    ProviderLog.info("Provider $name resolved episode=$episode dub=$dub servers=${servers.size} streams=${sources.size}")
                    return sources
                } finally {
                    instance.close()
                }
            } finally {
                store.close()
                linker.close()
            }
        }
    }

    private data class CacheValue(val value: String, val expiresAt: Long)

    private fun linker(hosts: Set<String>, cache: ConcurrentHashMap<String, CacheValue>): ComponentLinker<Any> {
        val linker: ComponentLinker<Any> = runtime.createComponentLinker<Any>(engine.engine)
        linker.enableWasiPreview2()
        for (hostName in WIT_HOSTS) {
            linker.defineFunction("$hostName#http", ComponentHostFunction.create { args ->
                val request = args[0].asRecord()
                val response = providerRequest(request, hosts)
                listOf(response.fold(
                    onSuccess = { ComponentVal.ok(responseValue(it)) },
                    onFailure = { ComponentVal.err(ComponentVal.string(it.message ?: "HTTP request failed")) },
                ))
            })
            linker.defineFunction("$hostName#browser-fetch", ComponentHostFunction.create { args ->
                val origin = args[0].asString()
                listOf(providerRequest(args[1].asRecord(), hosts, origin).fold(
                    onSuccess = { ComponentVal.ok(responseValue(it)) },
                    onFailure = { ComponentVal.err(ComponentVal.string("HTTP fallback for browser fetch failed: ${it.message}")) },
                ))
            })
            linker.defineFunction("$hostName#log", ComponentHostFunction.create { args ->
                ProviderLog.info("Module: ${args.firstOrNull()?.asString().orEmpty()}")
                emptyList()
            })
            linker.defineFunction("$hostName#cache-get", ComponentHostFunction.create { args ->
                val cached = cache[args[0].asString()]?.takeIf { it.expiresAt > System.currentTimeMillis() }
                listOf(if (cached == null) ComponentVal.none() else ComponentVal.some(ComponentVal.string(cached.value)))
            })
            linker.defineFunction("$hostName#cache-set", ComponentHostFunction.create { args ->
                val ttl = args[2].asU32().coerceAtMost(MAX_CACHE_TTL_SECONDS)
                val key = args[0].asString()
                val value = args[1].asString()
                require(key.length <= MAX_CACHE_KEY_CHARS && value.length <= MAX_CACHE_VALUE_CHARS) { "Provider cache entry exceeds its size limit." }
                if (cache.containsKey(key) || cache.size < MAX_CACHE_ENTRIES) {
                    cache[key] = CacheValue(value, System.currentTimeMillis() + ttl * 1000L)
                }
                emptyList()
            })
        }
        return linker
    }

    private fun providerRequest(
        request: Map<String, ComponentVal>,
        hosts: Set<String>,
        browserOrigin: String? = null,
    ): Result<ProviderHttpResponse> = runCatching {
        val method = request.getValue("method").asString().uppercase()
        var uri = URI(request.getValue("url").asString())
        val headers = request.getValue("headers").asList().mapNotNull { tuple ->
            tuple.asTuple().takeIf { it.size == 2 }?.let { it[0].asString() to it[1].asString() }
        }.toMutableList().apply {
            browserOrigin?.let { origin ->
                val originHost = URI(origin).host?.lowercase() ?: error("Browser origin has no host.")
                require(hosts.any { allowed -> originHost == allowed.lowercase() || originHost.endsWith(".${allowed.lowercase()}") }) {
                    "Provider is not allowed to use browser origin $originHost."
                }
                if (none { it.first.equals("referer", true) }) add("Referer" to origin.trimEnd('/') + "/")
            }
        }
        val body = request.getValue("body").asSome().orElse(null)?.asByteArray()
        for (hop in 0..MAX_REDIRECTS) {
            require(uri.scheme == "https" || uri.scheme == "http") { "Provider requests must use HTTP or HTTPS." }
            val host = uri.host?.lowercase() ?: error("The provider URL has no host.")
            require(hosts.any { allowed -> host == allowed.lowercase() || host.endsWith(".${allowed.lowercase()}") }) {
                "Provider is not allowed to access $host."
            }
            val builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20))
                .header("User-Agent", DEFAULT_USER_AGENT)
            headers.forEach { (key, value) ->
                if (!key.equals("host", true) && !key.equals("content-length", true) && !key.equals("user-agent", true)) builder.header(key, value)
            }
            val publisher = body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody()
            val httpRequest = builder.method(method, publisher).build()
            val lease = ResourceTracker.networkOpened("provider ${uri.host}")
            val response = try {
                http.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream())
            } catch (failure: Throwable) {
                lease.close()
                throw failure
            }
            val streamBody = lease.track(response.body())
            if (response.statusCode() in 300..399) {
                streamBody.close()
                val location = response.headers().firstValue("location").orElse(null)
                    ?: error("Provider redirect response omitted its location.")
                require(hop < MAX_REDIRECTS) { "Provider request exceeded the redirect limit." }
                uri = uri.resolve(location)
            } else {
                if (response.statusCode() !in 200..299) ProviderLog.warn("Provider HTTP request returned status=${response.statusCode()}")
                val responseBytes = streamBody.use { input -> input.readNBytes(MAX_HTTP_BODY_BYTES + 1) }
                require(responseBytes.size <= MAX_HTTP_BODY_BYTES) { "Provider response exceeded the size limit." }
                val responseBody = responseBytes.let { bytes ->
                    if (response.headers().firstValue("content-encoding").orElse("").equals("gzip", true)) {
                        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
                    } else bytes
                }
                require(responseBody.size <= MAX_HTTP_BODY_BYTES) { "Decompressed provider response exceeded the size limit." }
                return@runCatching ProviderHttpResponse(
                    response.statusCode(),
                    response.headers().map().flatMap { (key, values) -> values.map { key to it } },
                    responseBody,
                )
            }
        }
        error("Provider request exceeded the redirect limit.")
    }.onFailure { ProviderLog.warn("Provider HTTP request failed", it) }

    private fun responseValue(response: ProviderHttpResponse): ComponentVal = ComponentVal.record(
        mapOf(
            "status" to ComponentVal.u16(response.status),
            "headers" to ComponentVal.list(response.headers.map { (key, value) -> ComponentVal.tuple(ComponentVal.string(key), ComponentVal.string(value)) }),
            "body" to ComponentVal.listU8(response.body),
        ),
    )

    private data class ProviderHttpResponse(val status: Int, val headers: List<Pair<String, String>>, val body: ByteArray)

    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build()

    private companion object {
        val PROVIDER_FILES = listOf("zoko.wasm", "megaplay.wasm", "animeonsen.wasm", "rift.wasm", "uniquestream.wasm", "anipm.wasm", "animeheaven.wasm", "animepahe.wasm", "anizone.wasm")
        val WIT_HOSTS = listOf("anilili:provider/host@1.0.0", "AniLife:provider/host@1.0.0")
        const val FUEL_LIMIT = 100_000_000L
        const val MEMORY_LIMIT_BYTES = 64L * 1024 * 1024
        const val CALL_TIMEOUT_SECONDS = 45L
        const val UINT32_MAX = 4_294_967_295L
        const val MAX_CACHE_TTL_SECONDS = 2_592_000L
        const val MAX_CACHE_ENTRIES = 4096
        const val MAX_CACHE_KEY_CHARS = 512
        const val MAX_CACHE_VALUE_CHARS = 262_144
        const val MAX_REDIRECTS = 6
        const val MAX_HTTP_BODY_BYTES = 16 * 1024 * 1024
        const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
