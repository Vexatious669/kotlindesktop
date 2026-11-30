param([Parameter(Mandatory = $true)][string]$MsiPath)

$ErrorActionPreference = 'Stop'
$installer = New-Object -ComObject WindowsInstaller.Installer
$database = $installer.GetType().InvokeMember('OpenDatabase', 'InvokeMethod', $null, $installer, @($MsiPath, 1))
$view = $database.GetType().InvokeMember('OpenView', 'InvokeMethod', $null, $database, @('SELECT `WixRemoveFolderEx`, `Component_`, `Property` FROM `WixRemoveFolderEx`'))
$view.GetType().InvokeMember('Execute', 'InvokeMethod', $null, $view, $null)
$record = $view.GetType().InvokeMember('Fetch', 'InvokeMethod', $null, $view, $null)
if ($null -eq $record) { throw 'Expected jpackage recursive folder cleaner is missing.' }
$id = $record.GetType().InvokeMember('StringData', 'GetProperty', $null, $record, [object[]]@([int]1))
$component = $record.GetType().InvokeMember('StringData', 'GetProperty', $null, $record, [object[]]@([int]2))
$property = $record.GetType().InvokeMember('StringData', 'GetProperty', $null, $record, [object[]]@([int]3))
$extra = $view.GetType().InvokeMember('Fetch', 'InvokeMethod', $null, $view, $null)
$view.GetType().InvokeMember('Close', 'InvokeMethod', $null, $view, $null)
if ($null -ne $extra -or $component -notmatch '^crm_rf[0-9a-f]+$' -or $property -notmatch '^RM_RF[0-9A-F]+$' -or $id -notmatch '^wrf[0-9A-F]+$') {
	throw 'Unexpected recursive folder cleaner layout; refusing to modify the installer.'
}
$delete = $database.GetType().InvokeMember('OpenView', 'InvokeMethod', $null, $database, @("DELETE FROM ``WixRemoveFolderEx`` WHERE ``WixRemoveFolderEx`` = '$id'"))
$delete.GetType().InvokeMember('Execute', 'InvokeMethod', $null, $delete, $null)
$delete.GetType().InvokeMember('Close', 'InvokeMethod', $null, $delete, $null)
$database.GetType().InvokeMember('Commit', 'InvokeMethod', $null, $database, $null)
