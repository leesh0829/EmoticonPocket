[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT' -or $env:GITHUB_ACTIONS -ne 'true') { throw 'This acceptance test owns an isolated Windows CI profile only.' }
$root = Split-Path $PSScriptRoot -Parent
$manifest = Get-Content (Join-Path $root 'dist/update-windows.json') -Raw | ConvertFrom-Json
$setup = Join-Path $root ('dist/' + $manifest.assetUrl.Split('/')[-1])
$profile = Join-Path $env:APPDATA 'EmoticonPocket'
$desktop = Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'EmoticonPocket.lnk'
$menu = Join-Path ([Environment]::GetFolderPath('Programs')) 'EmoticonPocket.lnk'
if ((Test-Path $profile) -or (Test-Path $desktop) -or (Test-Path $menu)) { throw 'Fixture refuses to alter an existing profile or shortcut.' }
$ownedRoot = Join-Path $env:TEMP ('conpocket-installer-fixture-' + [Guid]::NewGuid().ToString('N'))
$destination = Join-Path $ownedRoot 'installed app with spaces'
$neighbor = Join-Path $ownedRoot 'unrelated-user-file.txt'
$createdProfile = $false
function Invoke-Owned([string]$file,[string]$arguments) {
    $info = New-Object Diagnostics.ProcessStartInfo
    $info.FileName=$file; $info.Arguments=$arguments; $info.UseShellExecute=$false
    $process = [Diagnostics.Process]::Start($info)
    if (-not $process.WaitForExit(180000)) { throw 'Owned installer fixture exceeded its deadline.' }
    if ($process.ExitCode -ne 0) { throw ('Installer exit code: '+$process.ExitCode) }
    $process.Dispose()
}
try {
    New-Item -ItemType Directory -Path $ownedRoot,$profile | Out-Null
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
    if (-not (Test-Path $desktop) -or -not (Test-Path $menu)) { throw 'Installer did not create shortcuts.' }
    Invoke-Owned $setup '/S /currentuser --updated'
    if (-not (Test-Path $exe) -or (Get-FileHash $sentinel -Algorithm SHA256).Hash -ne $hash) { throw 'Reinstall changed the path or library.' }
    $uninstall=Get-ChildItem -LiteralPath $destination -Filter '*Uninstall*.exe' | Select-Object -First 1
    if (-not $uninstall) { throw 'Missing uninstaller' }
    Invoke-Owned $uninstall.FullName '/S /currentuser'
    $deadline=[DateTime]::UtcNow.AddSeconds(30)
    while ((Test-Path $exe) -or (Test-Path $desktop) -or (Test-Path $menu)) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Uninstaller did not remove owned application files/shortcuts.' }
        Start-Sleep -Milliseconds 100
    }
    if (-not (Test-Path $sentinel) -or (Get-FileHash $sentinel -Algorithm SHA256).Hash -ne $hash -or -not (Test-Path $neighbor)) { throw 'Uninstall removed user data.' }
    Write-Output 'PASS: real ConPocket NSIS install/reinstall/uninstall preserves the existing library and adjacent data.'
} finally {
    if ($createdProfile -and (Test-Path $profile)) { Remove-Item -LiteralPath $profile -Recurse -Force }
    if (Test-Path $ownedRoot) { Remove-Item -LiteralPath $ownedRoot -Recurse -Force }
}
