package me.enivzoy.anilife.app.screens

import kotlinx.coroutines.CancellationException
import me.enivzoy.anilife.app.data.ProviderCatalog
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

internal fun providerFileChooser(): JFileChooser = JFileChooser().apply {
	dialogTitle = "Choose provider modules"
	fileSelectionMode = JFileChooser.FILES_ONLY
	isMultiSelectionEnabled = true
	fileFilter = FileNameExtensionFilter("Provider files (.wasm, .json)", "wasm", "json")
}

internal fun chooseProviderFiles(): List<File> {
	val chooser = providerFileChooser()
	return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFiles.toList() else emptyList()
}

internal suspend fun importProviderFiles(files: List<File>, catalog: ProviderCatalog): List<String> =
	importProviderFiles(files) { catalog.import(it.toPath()) }

internal suspend fun importProviderFiles(files: List<File>, import: suspend (File) -> Unit): List<String> {
	val failures = mutableListOf<String>()
	for (file in files) {
		try {
			import(file)
		} catch (cancelled: CancellationException) {
			throw cancelled
		} catch (failure: Exception) {
			failures += "${file.name}: ${failure.message?.takeIf(String::isNotBlank) ?: "Couldn't import provider."}"
		}
	}
	return failures
}
