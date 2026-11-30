param([Parameter(Mandatory = $true)][string]$MsiPath)

$ErrorActionPreference = 'Stop'
$installer = New-Object -ComObject WindowsInstaller.Installer
$testId = [Guid]::NewGuid().ToString('N')
$registryKey = "Software\AniLifeInstallerTest-$testId"
$registryPath = "HKCU:\$registryKey"
$testMsi = Join-Path ([System.IO.Path]::GetTempPath()) "AniLife-installer-test-$testId.msi"

function Invoke-Query($database, [string]$query) {
	$view = $database.OpenView($query)
	$view.Execute() | Out-Null
	return $view
}

try {
	Copy-Item -LiteralPath $MsiPath -Destination $testMsi
	$database = $installer.OpenDatabase($testMsi, 1)
	$view = Invoke-Query $database 'SELECT `WixRemoveFolderEx` FROM `WixRemoveFolderEx`'
	if ($null -ne $view.Fetch()) { throw 'MSI contains a recursive uninstall cleaner.' }
	$view.Close()
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($view) | Out-Null
	$view = Invoke-Query $database "SELECT ``Dialog`` FROM ``Dialog`` WHERE ``Dialog`` = 'InstallDirDlg'"
	if ($null -eq $view.Fetch()) { throw 'MSI installation folder chooser is missing.' }
	$view.Close()
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($view) | Out-Null
	$view = Invoke-Query $database "SELECT ``Action``, ``Sequence`` FROM ``InstallExecuteSequence`` WHERE ``Action`` = 'InstallValidate' OR ``Action`` = 'RemoveExistingProducts' OR ``Action`` = 'InstallInitialize'"
	$sequence = @{}
	while ($record = $view.Fetch()) { $sequence[$record.StringData(1)] = $record.IntegerData(2) }
	if ($sequence.Count -ne 3 -or $sequence.InstallValidate -ge $sequence.RemoveExistingProducts -or $sequence.RemoveExistingProducts -ge $sequence.InstallInitialize) {
		throw 'Major-upgrade removal is not between InstallValidate and InstallInitialize.'
	}
	$view.Close()
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($view) | Out-Null
	$view = Invoke-Query $database "UPDATE ``RegLocator`` SET ``Key`` = '$registryKey' WHERE ``Signature_`` = 'FindPreviousInstallDir'"
	$view.Close()
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($view) | Out-Null
	$view = $null
	$database.Commit()
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($database) | Out-Null
	$database = $null

	$session = $installer.OpenPackage($testMsi, 1)
	foreach ($action in @('AppSearch', 'CostInitialize', 'FileCost', 'CostFinalize')) { $session.DoAction($action) | Out-Null }
	$expectedDefault = Join-Path $env:LOCALAPPDATA 'AniLifeApp'
	if ($session.Property('INSTALLDIR').TrimEnd('\') -ne $expectedDefault.TrimEnd('\')) { throw 'Incorrect fresh-install default directory.' }
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($session) | Out-Null
	$session = $null

	$saved = Join-Path ([System.IO.Path]::GetTempPath()) 'AniLife test location with spaces'
	New-Item -Path $registryPath -Force | Out-Null
	New-ItemProperty -Path $registryPath -Name InstallDirectory -Value $saved -PropertyType String | Out-Null
	$session = $installer.OpenPackage($testMsi, 1)
	$session.DoAction('AppSearch') | Out-Null
	if ($session.Property('PREVIOUSINSTALLDIR') -ne $saved) { throw 'Registry search did not recover the selected path.' }
	$session.DoAction('RestoreInstallDir') | Out-Null
	foreach ($action in @('CostInitialize', 'FileCost', 'CostFinalize')) { $session.DoAction($action) | Out-Null }
	if ($session.Property('INSTALLDIR').TrimEnd('\') -ne $saved.TrimEnd('\')) { throw 'Remembered installation path was not applied.' }
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($session) | Out-Null
	$session = $null

	$session = $installer.OpenPackage($testMsi, 1)
	$session.DoAction('AppSearch') | Out-Null
	$session.GetType().InvokeMember('Property', 'SetProperty', $null, $session, @('INSTALLDIR', 'C:\Explicit choice'))
	if ($session.EvaluateCondition('PREVIOUSINSTALLDIR AND NOT INSTALLDIR AND NOT Installed') -ne 0) {
		throw 'An explicit installation path would be replaced by the remembered path.'
	}
	[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($session) | Out-Null
	$session = $null
	Write-Output 'Installer location and recursive-cleanup checks passed.'
} finally {
	foreach ($object in @($session, $view, $database)) {
		if ($null -ne $object -and [System.Runtime.InteropServices.Marshal]::IsComObject($object)) {
			[System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($object) | Out-Null
		}
	}
	if (Test-Path -LiteralPath $registryPath) { Remove-Item -LiteralPath $registryPath }
	if (Test-Path -LiteralPath $testMsi) { Remove-Item -LiteralPath $testMsi }
}
