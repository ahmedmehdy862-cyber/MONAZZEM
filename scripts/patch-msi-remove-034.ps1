# يضيف إلى جدول Upgrade في MSI سطرًا يزيل منتج 0.34.0 القديم (UpgradeCode التلقائي القديم)،
# فيحلّ الإصدار الجديد محلّه بدل أن يُثبَّت بجانبه. يُشغَّل بعد بناء MSI وقبل أي مجموع تحققي.
# الاستعمال: pwsh scripts/patch-msi-remove-034.ps1 -Msi <path>
param([Parameter(Mandatory = $true)][string]$Msi)
$ErrorActionPreference = "Stop"
$oldCode = "{BCE8365D-A006-3062-8955-1B723E84E901}"
$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase($Msi, 1)
function Rows($sql) {
    $v = $db.OpenView($sql); $v.Execute(); $out = @(); $r = $v.Fetch()
    while ($r) { $out += (1..6 | ForEach-Object { $r.StringData($_) }) -join " | "; $r = $v.Fetch() }
    $v.Close(); return $out
}
$before = @(Rows 'SELECT * FROM Upgrade' | Where-Object { $_ -and $_.Trim(" |") })
$before | ForEach-Object { Write-Host "Upgrade row before: $_" }
if ($before.Count -lt 1) { throw "no Upgrade row found before patching" }
if (@($before | Where-Object { $_ -like "*$oldCode*" }).Count -gt 0) { throw "MSI already carries the old UpgradeCode" }
$v = $db.OpenView("INSERT INTO ``Upgrade`` (``UpgradeCode``,``VersionMin``,``VersionMax``,``Language``,``Attributes``,``ActionProperty``) VALUES ('$oldCode','0.0.0','0.34.0',NULL,768,'OLD034FOUND')")
$v.Execute(); $v.Close()
$db.Commit()
$after = @(Rows 'SELECT * FROM Upgrade' | Where-Object { $_ -and $_.Trim(" |") })
$after | ForEach-Object { Write-Host "Upgrade row after: $_" }
if ($after.Count -ne ($before.Count + 1) -or -not ($after -like "*$oldCode*")) { throw "patch did not land" }
$scheduled = @(Rows "SELECT Action FROM InstallExecuteSequence WHERE Action='RemoveExistingProducts'" | Where-Object { $_ -and $_.Trim(" |") })
if ($scheduled.Count -lt 1) { throw "RemoveExistingProducts is not scheduled in the MSI" }
[System.Runtime.InteropServices.Marshal]::ReleaseComObject($db) | Out-Null
[System.Runtime.InteropServices.Marshal]::ReleaseComObject($installer) | Out-Null
$db = $null; [GC]::Collect()
Write-Host "MSI patched: now removes 0.34.0 as well as earlier 0.35.x. sha256=$((Get-FileHash $Msi -Algorithm SHA256).Hash)"
