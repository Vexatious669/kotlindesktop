package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.core.FileAppender
import me.enivzoy.anilife.core.diagnostics.DiagnosticsPaths
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiagnosticLoggingTest {
	@Test
	fun actualLogConfigurationMatchesDiagnosticsPath() {
		val context = org.slf4j.LoggerFactory.getILoggerFactory() as LoggerContext
		val appender = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).getAppender("FILE") as FileAppender<*>
		assertEquals(DiagnosticsPaths.logs.resolve("anilife.log").toAbsolutePath().normalize(), Path.of(appender.file).toAbsolutePath().normalize())
	}

	@Test
	fun preferenceDefaultsOffAndPersistsAcrossRestarts() {
		val root = Files.createTempDirectory("logging-settings")
		val file = root.resolve("settings.properties").toFile()
		try {
			assertFalse(AppSettingsStore(file).settings.value.diagnosticsEnabled)
			file.writeText("audio=sub\n")
			val store = AppSettingsStore(file)
			assertFalse(store.settings.value.diagnosticsEnabled)
			store.update { it.copy(diagnosticsEnabled = true) }
			assertTrue(AppSettingsStore(file).settings.value.diagnosticsEnabled)
			store.update { it.copy(diagnosticsEnabled = false) }
			assertFalse(AppSettingsStore(file).settings.value.diagnosticsEnabled)
			file.writeText("expDiagnosticLogging=true\n")
			assertTrue(AppSettingsStore(file).settings.value.diagnosticsEnabled)
			file.writeText("diagnosticsEnabled=false\nexpDiagnosticLogging=true\n")
			assertFalse(AppSettingsStore(file).settings.value.diagnosticsEnabled)
			file.writeText("diagnosticsEnabled=invalid\n")
			assertFalse(AppSettingsStore(file).settings.value.diagnosticsEnabled)
		} finally {
			Files.deleteIfExists(file.toPath())
			Files.deleteIfExists(root)
		}
	}

	@Test
	fun experimentalFeaturesForceEffectiveDiagnosticsWithoutOverwritingPreference() {
		val base = AppSettings(diagnosticsEnabled = false)
		assertFalse(base.experimentalFeaturesEnabled)
		assertFalse(base.effectiveDiagnosticsEnabled)
		assertFalse(base.diagnosticsLocked)

		val one = base.copy(expAsyncFetching = true)
		assertTrue(one.experimentalFeaturesEnabled)
		assertTrue(one.effectiveDiagnosticsEnabled)
		assertTrue(one.diagnosticsLocked)
		assertFalse(one.diagnosticsEnabled)

		val multiple = one.copy(expPagination = true, expSmartDownloads = true)
		assertTrue(multiple.effectiveDiagnosticsEnabled)

		assertFalse(multiple.copy(expAsyncFetching = false, expPagination = false, expSmartDownloads = false).effectiveDiagnosticsEnabled)
		val preferenceOnly = base.copy(diagnosticsEnabled = true)
		assertTrue(preferenceOnly.effectiveDiagnosticsEnabled)
		assertFalse(preferenceOnly.experimentalFeaturesEnabled)
		assertTrue(
			base.copy(diagnosticsEnabled = true, expAsyncFetching = true)
				.copy(expAsyncFetching = false)
				.effectiveDiagnosticsEnabled,
		)
		// Default-on compatibility toggles are not opt-in experiments and cannot force logs.
		assertFalse(
			base.copy(
				expDebouncedSearch = true,
				expImageCaching = true,
				expFadeTransitions = true,
				expHardwareScrolling = true,
				expMpvBuffering = true,
			).experimentalFeaturesEnabled,
		)
	}

	@Test
	fun diagnosticsPolicyUpdatesTheActualLoggingSwitch() {
		DiagnosticLogging.suppressedForSession = false
		try {
			DiagnosticLogging.syncWith(AppSettings(diagnosticsEnabled = false))
			assertFalse(DiagnosticLogging.active)
			DiagnosticLogging.syncWith(AppSettings(diagnosticsEnabled = true))
			assertTrue(DiagnosticLogging.active)
			DiagnosticLogging.syncWith(AppSettings(diagnosticsEnabled = false, expAsyncFetching = true))
			assertTrue(DiagnosticLogging.active)
			DiagnosticLogging.syncWith(AppSettings(diagnosticsEnabled = false))
			assertFalse(DiagnosticLogging.active)
		} finally {
			DiagnosticLogging.enabled = false
			DiagnosticLogging.suppressedForSession = false
		}
	}

	@Test
	fun allDiagnosticFilesRespondToLiveToggle() {
		val directory = Files.createTempDirectory("diagnostic-logging")
		val context = LoggerContext().apply {
			mdcAdapter = org.slf4j.helpers.BasicMDCAdapter()
			start()
		}
		try {
			DiagnosticLogging.enabled = false
			val xml = javaClass.getResourceAsStream("/logback.xml")!!.bufferedReader().use { it.readText() }
				.replace("\${LOCALAPPDATA:-\${user.home}/AppData/Roaming}/AniLife/logs", directory.toString().replace('\\', '/'))
			JoranConfigurator().apply { setContext(context); doConfigure(xml.byteInputStream()) }
			val names = mapOf("anilife.log" to "test.app", "updater.log" to "AniLife.updater", "providers.log" to "AniLife.providers", "servers.log" to "AniLife.servers")
			fun emit(message: String) = names.values.forEach { context.getLogger(it).warn(message) }
			emit("disabled-before")
			names.keys.forEach { assertFalse(Files.readString(directory.resolve(it)).contains("disabled-before")) }
			DiagnosticLogging.enabled = true
			emit("enabled-entry")
			names.keys.forEach { assertTrue(Files.readString(directory.resolve(it)).contains("enabled-entry"), it) }
			val sizes = names.keys.associateWith { Files.size(directory.resolve(it)) }
			DiagnosticLogging.suppressedForSession = true
			emit("private-entry")
			names.keys.forEach { assertFalse(Files.readString(directory.resolve(it)).contains("private-entry"), it) }
			DiagnosticLogging.suppressedForSession = false
			DiagnosticLogging.enabled = false
			emit("disabled-after")
			names.keys.forEach {
				assertFalse(Files.readString(directory.resolve(it)).contains("disabled-after"))
				assertEquals(sizes.getValue(it), Files.size(directory.resolve(it)))
			}
		} finally {
			DiagnosticLogging.enabled = false
			DiagnosticLogging.suppressedForSession = false
			context.stop()
			directory.toFile().deleteRecursively()
		}
	}
}
