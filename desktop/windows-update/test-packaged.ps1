param([Parameter(Mandatory=$true)][string]$PackagedZip)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$stage = Join-Path $env:TEMP ('desktop-update-' + [guid]::NewGuid().ToString('N'))
$targetRoot = Join-Path $env:TEMP ('desktop-package-test-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $stage,$targetRoot | Out-Null
try {
  $payload = Join-Path $stage 'payload.zip'; Copy-Item $PackagedZip $payload
  $zip = [IO.Compression.ZipFile]::OpenRead($payload)
  try {
    $inventory = @($zip.Entries | ForEach-Object { $_.FullName })
    if ('LICENSE.electron.txt' -notin $inventory) { throw 'Real builder ZIP is missing required Electron license' }
    $executables = @($inventory | Where-Object { $_ -notmatch '/' -and $_ -like '*.exe' })
    if ($executables.Count -ne 1) { throw 'Expected one root application executable' }
    $target = Join-Path $targetRoot $executables[0]
    [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry($executables[0]), $target, $false)
    $inventory | Set-Content (Join-Path $PSScriptRoot '../dist/portable-inventory.txt')
  } finally { $zip.Dispose() }
  $r = @{target=$target;payload=$payload;format='zip';size=(Get-Item $payload).Length;sha256=(Get-FileHash $payload -Algorithm SHA256).Hash.ToLowerInvariant();ready=(Join-Path $stage 'ready');proceed=(Join-Path $stage 'proceed');parentPid=2147483647}
  $request = Join-Path $stage 'request.json'; $r | ConvertTo-Json | Set-Content $request -Encoding UTF8
  & powershell.exe -NoProfile -NonInteractive -File (Join-Path $PSScriptRoot 'portable-helper.ps1') -RequestFile $request -ValidateOnly
  if ($LASTEXITCODE -ne 0) { throw 'Actual packaged ZIP rejected by helper' }
  Write-Output ('Actual packaged ZIP preflight passed: ' + $inventory.Count + ' entries, license retained')
} finally { Remove-Item -LiteralPath $stage,$targetRoot -Recurse -Force }
