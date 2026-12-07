package me.enivzoy.anilife.app.data

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdaterWindowsHandoffTest {
	private fun encoded(script: String): String =
		Base64.getEncoder().encodeToString(script.toByteArray(StandardCharsets.UTF_16LE))

	@Test
	fun helperWaitsForExitAndInstallerThenStartsNewProcessWithSpecialPaths() {
		if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return
		val root = Files.createTempDirectory("updater handoff % & 测试 ")
		try {
			val helper = root.resolve("helper script.ps1")
			val job = root.resolve("job % &.json")
			val marker = root.resolve("result.txt")
			val installed = root.resolve("installed.txt")
			val restarted = root.resolve("restarted.txt")
			val installer = UpdateProcess("powershell.exe", listOf("-NoProfile", "-EncodedCommand", encoded("Start-Sleep -Milliseconds 500; [IO.File]::WriteAllText('${installed.toString().replace("'", "''")}', 'installed')")))
			val restart = UpdateProcess("powershell.exe", listOf("-NoProfile", "-EncodedCommand", encoded("if ([IO.File]::Exists('${installed.toString().replace("'", "''")}')) { [IO.File]::WriteAllText('${restarted.toString().replace("'", "''")}', 'restarted') }")))
			val oldApp = ProcessBuilder("powershell.exe", "-NoProfile", "-Command", "Start-Sleep -Seconds 2").start()
			Files.writeString(helper, windowsInstallScript)
			Files.writeString(job, updateJobJson(oldApp.pid(), installer, restart, marker))
			val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", helper.toString(), job.toString()).start()
			Thread.sleep(500)
			assertFalse(Files.exists(installed))
			assertTrue(process.waitFor(20, TimeUnit.SECONDS))
			assertEquals(0, process.exitValue())
			assertEquals("0", Files.readString(marker))
			repeat(50) {
				if (!Files.exists(restarted)) Thread.sleep(100)
			}
			assertEquals("restarted", Files.readString(restarted))
			assertFalse(Files.exists(job))
			assertFalse(Files.exists(helper))
		} finally {
			root.toFile().deleteRecursively()
		}
	}
}
