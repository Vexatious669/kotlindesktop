package me.enivzoy.anilife.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path

/**
 * The video providers the app ships with, plus any the viewer drops in.
 *
 * A provider is a WebAssembly module that answers for one streaming site. The bundled ones live in
 * the app's resources; extra ones can be imported from disk and are read from the provider
 * directory next to the rest of AniLife's data.
 */
class ProviderCatalog(
    private val files: WasmProviderFileStore = WasmProviderFileStore(),
) {
    private val loader by lazy { WasmAnimeProviders(files) }

    /** The built-in catalog integration and bundled modules, including initialization failures. */
    suspend fun bundled(): List<ProviderInfo> = withContext(Dispatchers.IO) {
        try {
            listOf(ProviderInfo(name = "Miruro", source = "Built-in · Kotlin catalog integration")) +
                loader.bundledProviderInfo()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ProviderLog.warn("Could not read bundled provider inventory", failure)
            throw failure
        }
    }

    /** The providers the viewer added from disk. */
    suspend fun imported(): List<ImportedWasmProvider> = try {
        files.list()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        ProviderLog.warn("Could not read imported provider inventory", failure)
        throw failure
    }

    suspend fun importedWithStatus(): List<ImportedProviderStatus> = withContext(Dispatchers.IO) {
        val modules = imported()
        val validations = loader.validateImportedProviders(modules.map { it.path })
        modules.zip(validations) { module, validation ->
            ImportedProviderStatus(module, validation.state, validation.reason)
        }
    }

    /** Where extra provider modules are kept. */
    fun directory(): Path = files.directory()

    suspend fun import(source: Path): ImportedWasmProvider = try {
        files.import(source).also { ProviderLog.info("Imported provider ${it.name}") }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        ProviderLog.warn("Provider import failed", failure)
        throw failure
    }

    suspend fun remove(module: ImportedWasmProvider) = try {
        files.remove(module).also { ProviderLog.info("Removed provider ${module.name}") }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        ProviderLog.warn("Provider removal failed", failure)
        throw failure
    }

    /** Every provider module the app will load, bundled first. */
    suspend fun all(): List<ProviderInfo> = bundled() + imported().map {
        ProviderInfo(
            name = it.name.removeSuffix(".wasm"),
            source = "Imported",
            sizeBytes = it.sizeBytes,
        )
    }
}

data class ImportedProviderStatus(
    val module: ImportedWasmProvider,
    val state: ImportedProviderState,
    val reason: String? = null,
) {
    val initialized: Boolean get() = state == ImportedProviderState.Ready
}

enum class ImportedProviderState { Ready, Unsupported, Invalid }

/** One provider, as the providers page lists it. */
data class ProviderInfo(
    val name: String,
    val source: String,
    val sizeBytes: Long = 0,
)
