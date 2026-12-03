package me.enivzoy.anilife.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path

/** The video providers the viewer imported. AniLife ships without any. */
class ProviderCatalog(
    private val files: WasmProviderFileStore = WasmProviderFileStore(),
) {
    private val loader by lazy { WasmAnimeProviders(files) }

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
        if (!ExtensionIndexer.isProviderSystemEnabled) return@withContext emptyList()
        val modules = imported()
        val validations = loader.validateImportedProviders(modules.map { it.path })
        modules.zip(validations) { module, validation ->
            ImportedProviderStatus(module, validation.state, validation.reason)
        }
    }

    /** Where imported provider modules are kept. */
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

    /** Every provider module the app will load. */
    suspend fun all(): List<ProviderInfo> = imported().map {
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