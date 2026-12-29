[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT' -or $env:GITHUB_ACTIONS -ne 'true') { throw 'This acceptance test owns an isolated Windows CI profile only.' }
$root = Split-Path $PSScriptRoot -Parent
$manifest = Get-Content (Join-Path $root 'dist/update-windows.json') -Raw | ConvertFrom-Json
$setup = Join-Path $root ('dist/' + $manifest.assetUrl.Split('/')[-1])
$profile = Join-Path $env:APPDATA 'EmoticonPocket'
$programFolder = Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'Program'
$plainDesktop = Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'EmoticonPocket.lnk'
$desktop = Join-Path $programFolder 'EmoticonPocket.lnk'
$menu = Join-Path ([Environment]::GetFolderPath('Programs')) 'EmoticonPocket.lnk'
if ((Test-Path $profile) -or (Test-Path $programFolder) -or (Test-Path $plainDesktop) -or (Test-Path $menu)) { throw 'Fixture refuses to alter an existing profile or shortcut.' }
$ownedRoot = Join-Path (Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'Temp') ('conpocket-installer-fixture-' + [Guid]::NewGuid().ToString('N'))
$destination = Join-Path $ownedRoot 'installed app with spaces'
$neighbor = Join-Path $ownedRoot 'unrelated-user-file.txt'
$createdProfile = $false
$createdProgram = $false
$failures = New-Object 'System.Collections.Generic.List[string]'
function Invoke-Owned([string]$file,[string]$arguments,[switch]$AllowFailure) {
    if ([IO.Path]::GetFileName($file).StartsWith('Uninstall ')) {
        $copy = Join-Path $ownedRoot ('owned-uninstaller-' + [Guid]::NewGuid().ToString('N') + '.exe')
        Copy-Item -LiteralPath $file -Destination $copy
        $file = $copy
        $arguments += ' _?=' + $destination
    }
    $info = New-Object Diagnostics.ProcessStartInfo
    $info.FileName=$file; $info.Arguments=$arguments; $info.UseShellExecute=$false
    $process = [Diagnostics.Process]::Start($info)
    if (-not $process.WaitForExit(180000)) {
        Get-Process | Where-Object { $_.Id -eq $process.Id -or $_.ProcessName -like '*uninstall*' -or $_.ProcessName -like '*setup*' } | Select-Object Id,ProcessName,MainWindowTitle | Format-Table -Wrap | Out-Host
        Write-Host ('Fixture process: '+$file+' '+$arguments)
        throw 'Owned installer fixture exceeded its deadline.'
    }
    $exitCode = $process.ExitCode
    $process.Dispose()
    if ($AllowFailure) { return $exitCode }
    if ($exitCode -ne 0) {
        Get-ChildItem -LiteralPath $destination -Filter 'ns*.tmp' -File -ErrorAction SilentlyContinue | Where-Object { $_.Length -lt 16384 } | ForEach-Object { Write-Host ([IO.File]::ReadAllText($_.FullName)) }
        throw ('Installer exit code: '+$exitCode)
    }
}
try {
    New-Item -ItemType Directory -Path $ownedRoot,$profile,$programFolder,$destination,(Join-Path $destination 'resources\user-owned') | Out-Null
    $createdProgram = $true
    $inside = Join-Path $destination 'user-sentinel.txt'
    $nested = Join-Path $destination 'resources\user-owned\settings.json'
    [IO.File]::WriteAllText($inside,'Keep unowned files inside the application directory')
    [IO.File]::WriteAllText($nested,'Keep nested unowned settings')
    $createdProfile = $true
    $sentinel = Join-Path $profile 'native-fixture-user-library.txt'
    [IO.File]::WriteAllText($sentinel,'Keep the existing user library')
    [IO.File]::WriteAllText($neighbor,'Keep the adjacent user file')
    $hash=(Get-FileHash $sentinel -Algorithm SHA256).Hash
    Invoke-Owned $setup ('/S /currentuser --updated /D='+$destination)
    $exe=Join-Path $destination 'EmoticonPocket.exe'
    if (-not (Test-Path $exe)) { throw 'Installer did not honor the requested path.' }
    node (Join-Path $PSScriptRoot 'verify-installed.cjs') $destination
    if ($LASTEXITCODE -ne 0) { throw 'Installed package inventory mismatch' }
    if (-not (Test-Path $desktop) -or (Test-Path $plainDesktop) -or -not (Test-Path $menu)) { $failures.Add('Program-folder shortcut requirement was not honored.') }
    $uninstall=Get-ChildItem -LiteralPath $destination -Filter '*Uninstall*.exe' | Select-Object -First 1
    if (-not $uninstall) { throw 'Missing uninstaller' }
    Invoke-Owned $uninstall.FullName '/S /currentuser'
    $deadline=[DateTime]::UtcNow.AddSeconds(30)
    while ((Test-Path $exe) -or (Test-Path $desktop) -or (Test-Path $menu)) {
        if ([DateTime]::UtcNow -gt $deadline) { Write-Host ('Remaining: exe='+(Test-Path $exe)+' Program='+(Test-Path $desktop)+' menu='+(Test-Path $menu)); throw 'Uninstaller did not remove owned application files/shortcuts.' }
        Start-Sleep -Milliseconds 100
    }
    if (-not (Test-Path $sentinel) -or (Get-FileHash $sentinel -Algorithm SHA256).Hash -ne $hash -or -not (Test-Path $neighbor)) { throw 'Uninstall removed user data.' }
    if (-not (Test-Path $inside) -or -not (Test-Path $nested)) { $failures.Add('Uninstall deleted unowned files inside the installation directory.') }
    if ($failures.Count) { throw ($failures -join ' / ') }
    # Now exercise the update path after the initial ownership regressions passed.
    Invoke-Owned $setup ('/S /currentuser --updated /D='+$destination)
    # A locked package resource must abort and restore every already-staged file.
    $uninstaller = Get-ChildItem -LiteralPath $destination -Filter '*Uninstall*.exe' | Select-Object -First 1
    $ownedUninstaller = Join-Path $ownedRoot 'fixture-owned-uninstaller.exe'
    Copy-Item -LiteralPath $uninstaller.FullName -Destination $ownedUninstaller
    $locked = [IO.File]::Open((Join-Path $destination 'resources\app.asar'), [IO.FileMode]::Open, [IO.FileAccess]::Read, [IO.FileShare]::None)
    try {
        $exitCode = Invoke-Owned $ownedUninstaller ('/S /currentuser --updated _?='+$destination) -AllowFailure
        if ($exitCode -eq 0) { throw 'A locked resource must reject uninstall before registry/shortcut changes.' }
    } finally { $locked.Dispose() }
    node (Join-Path $PSScriptRoot 'verify-installed.cjs') $destination
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $desktop) -or -not (Test-Path $inside)) { throw 'Locked-resource rollback did not preserve the application and user data.' }
    Write-Output 'PASS: locked-resource uninstall restored the complete original application and shortcuts.'
    Invoke-Owned $setup '/S /currentuser --updated'
    if (-not (Test-Path $exe) -or -not (Test-Path $inside) -or -not (Test-Path $nested) -or (Get-FileHash $sentinel -Algorithm SHA256).Hash -ne $hash) { throw 'Reinstall changed path, user files or library.' }
    $uninstall=Get-ChildItem -LiteralPath $destination -Filter '*Uninstall*.exe' | Select-Object -First 1
    Invoke-Owned $uninstall.FullName '/S /currentuser'
    $deadline=[DateTime]::UtcNow.AddSeconds(30)
    while ((Test-Path $exe) -or (Test-Path $desktop) -or (Test-Path $menu)) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Updated installation did not uninstall.' }
        Start-Sleep -Milliseconds 100
    }
    Remove-Item -LiteralPath $programFolder
    $createdProgram = $false
    Invoke-Owned $setup ('/S /currentuser --updated /D='+$destination)
    if (-not (Test-Path $plainDesktop)) { throw 'Without Program folder, the installer must create the regular Desktop shortcut.' }
    $uninstall=Get-ChildItem -LiteralPath $destination -Filter '*Uninstall*.exe' | Select-Object -First 1
    Invoke-Owned $uninstall.FullName '/S /currentuser'
    $deadline=[DateTime]::UtcNow.AddSeconds(30)
    while ((Test-Path $exe) -or (Test-Path $plainDesktop) -or (Test-Path $menu)) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Fallback shortcut was not removed.' }
        Start-Sleep -Milliseconds 100
    }
    if (-not (Test-Path $inside) -or -not (Test-Path $nested) -or -not (Test-Path $sentinel)) { throw 'Fallback uninstall removed user data.' }
    Write-Output 'PASS: real ConPocket NSIS install/reinstall/uninstall preserves the existing library and adjacent data.'
} finally {
    if ($createdProgram -and (Test-Path $programFolder)) { Remove-Item -LiteralPath $programFolder -Recurse -Force }
    if ($createdProfile -and (Test-Path $profile)) { Remove-Item -LiteralPath $profile -Recurse -Force }
    if (Test-Path $ownedRoot) { Remove-Item -LiteralPath $ownedRoot -Recurse -Force }
}
