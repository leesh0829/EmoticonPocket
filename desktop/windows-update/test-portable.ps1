$ErrorActionPreference = 'Stop'
# Native-only transaction smoke tests. This file is never executed in WSL.
$stage = Join-Path $env:TEMP ('desktop-update-native-' + [guid]::NewGuid())
$root = Join-Path $env:TEMP ('desktop-update-target-' + [guid]::NewGuid())
New-Item -ItemType Directory $stage,$root | Out-Null
try {
  $source = 'using System; using System.IO; class App { static void Main() { var p = Environment.GetEnvironmentVariable("DESKTOP_UPDATE_READY_FILE"); if (p != null) File.WriteAllText(p, "ready"); } }'
  $target = Join-Path $root 'App.exe'
  Add-Type -TypeDefinition $source -Language CSharp -OutputAssembly $target -OutputType ConsoleApplication
  $payload = Join-Path $stage 'payload.exe'
  Copy-Item -LiteralPath $target -Destination $payload
  $request = @{ target=$target;payload=$payload;parentPid=2147483647;format='exe';size=(Get-Item $payload).Length;sha256=(Get-FileHash $payload -Algorithm SHA256).Hash.ToLowerInvariant();ready=(Join-Path $stage 'ready');proceed=(Join-Path $stage 'proceed');applicationId='native.test' }
  $requestFile = Join-Path $stage 'request.json'
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  $helper = Join-Path $PSScriptRoot 'portable-helper.ps1'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly
  if ($LASTEXITCODE -ne 0) { throw 'Valid payload preflight failed' }
  # Exercise the same physical directory through both 8.3 and expanded names.
  # Do not skip this regression: a native test volume without aliases must report it.
  Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Text;
public static class PortablePathAliases {
  [DllImport("kernel32.dll", EntryPoint = "GetShortPathNameW", ExactSpelling = true, CharSet = CharSet.Unicode, SetLastError = true)]
  public static extern uint GetShortPathNameW(string path, StringBuilder result, uint size);
}
'@
  $longStage = [IO.Path]::GetFullPath($stage)
  $buffer = New-Object Text.StringBuilder 32768
  $length = [PortablePathAliases]::GetShortPathNameW($longStage, $buffer, $buffer.Capacity)
  if ($length -eq 0 -or $length -ge $buffer.Capacity) { throw 'Could not obtain native short path for handshake regression' }
  $shortStage = $buffer.ToString()
  if ([string]::Equals($shortStage, $longStage, [StringComparison]::OrdinalIgnoreCase)) { throw 'Native fixture needs an actual short/long alias pair' }
  Write-Output ('Handshake path fixture: raw=' + $stage + '; expanded=' + $longStage + '; short=' + $shortStage)
  foreach ($useShortRequest in @($false, $true)) {
    $requestPath = Join-Path $(if ($useShortRequest) { $shortStage } else { $longStage }) 'request.json'
    $request.ready = Join-Path $(if ($useShortRequest) { $longStage } else { $shortStage }) 'ready'
    $request.proceed = Join-Path $(if ($useShortRequest) { $shortStage } else { $longStage }) 'proceed'
    $request | ConvertTo-Json | Set-Content $requestPath -Encoding UTF8
    & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestPath -ValidateOnly
    if ($LASTEXITCODE -ne 0) { throw 'Equivalent short/long handshake paths rejected' }
  }
  foreach ($field in @('ready', 'proceed')) {
    $saved = $request[$field]
    foreach ($invalid in @((Join-Path $root $field), (Join-Path $stage ($field + '-foreign')), (Join-Path $stage ('..\outside\' + $field)))) {
      $request[$field] = $invalid
      $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
      $ErrorActionPreference = 'Continue'
      & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly 2>$null
      $ErrorActionPreference = 'Stop'
      if ($LASTEXITCODE -eq 0) { throw ('Unpinned handshake accepted: ' + $field) }
    }
    $request[$field] = $saved
  }
  $request.ready = Join-Path $stage 'ready'
  $request.proceed = Join-Path $stage 'proceed'
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  Write-Output 'Native handshake: mixed short/long aliases accepted; foreign filenames/directories and escaping traversal rejected'
  Set-Content $request.proceed 'go'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile
  if ($LASTEXITCODE -ne 0 -or -not (Test-Path (Join-Path $stage 'startup-ready')) -or (Test-Path (Join-Path $stage 'backup/App.exe'))) { throw 'Path-preserving update failed' }
  Remove-Item -LiteralPath (Join-Path $stage 'startup-ready')
  $originalHash = (Get-FileHash $target -Algorithm SHA256).Hash
  # A digest-valid file that cannot start must trigger rollback to the old executable.
  [IO.File]::WriteAllText($payload, 'not a Windows executable')
  $request.size = (Get-Item $payload).Length
  $request.sha256 = (Get-FileHash $payload -Algorithm SHA256).Hash.ToLowerInvariant()
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  Remove-Item -LiteralPath (Join-Path $stage 'backup') -Recurse -Force -ErrorAction SilentlyContinue
  $ErrorActionPreference = 'Continue'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile 2>$null
  $ErrorActionPreference = 'Stop'
  if ($LASTEXITCODE -eq 0 -or (Get-FileHash $target -Algorithm SHA256).Hash -ne $originalHash) { throw 'Failed startup did not roll back' }
  $request.sha256 = '0' * 64
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  $ErrorActionPreference = 'Continue'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly 2>$null
  $ErrorActionPreference = 'Stop'
  if ($LASTEXITCODE -eq 0) { throw 'Corrupt payload accepted' }
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  $zipFile = Join-Path $stage 'payload.zip'
  $archive = [IO.Compression.ZipFile]::Open($zipFile, 'Create')
  $entry = $archive.CreateEntry('../escape.exe'); $writer = New-Object IO.StreamWriter($entry.Open()); $writer.Write('bad'); $writer.Dispose(); $archive.Dispose()
  $request.format = 'zip'; $request.payload = $zipFile; $request.size = (Get-Item $zipFile).Length; $request.sha256 = (Get-FileHash $zipFile -Algorithm SHA256).Hash.ToLowerInvariant()
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  $ErrorActionPreference = 'Continue'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly 2>$null
  $ErrorActionPreference = 'Stop'
  if ($LASTEXITCODE -eq 0) { throw 'ZIP traversal accepted' }
  if (Test-Path (Join-Path $stage 'startup-ready')) { Remove-Item -LiteralPath (Join-Path $stage 'startup-ready') }
  # Valid extracted ZIP updates preserve unrelated user configuration.
  Remove-Item -LiteralPath $zipFile
  Remove-Item -LiteralPath (Join-Path $stage 'backup') -Recurse -Force -ErrorAction SilentlyContinue
  [IO.File]::WriteAllText((Join-Path $root 'settings.json'), 'keep-user-settings')
  $archive = [IO.Compression.ZipFile]::Open($zipFile, 'Create')
  $archive.CreateEntry('resources/') | Out-Null
  $archive.CreateEntry('locales/') | Out-Null
  [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $target, 'App.exe') | Out-Null
  $entry = $archive.CreateEntry('LICENSE.electron.txt'); $writer = New-Object IO.StreamWriter($entry.Open()); $writer.Write('Electron MIT license fixture'); $writer.Dispose()
  $entry = $archive.CreateEntry('resources/app.asar'); $writer = New-Object IO.StreamWriter($entry.Open()); $writer.Write('fixture archive'); $writer.Dispose(); $archive.Dispose()
  $request.size = (Get-Item $zipFile).Length; $request.sha256 = (Get-FileHash $zipFile -Algorithm SHA256).Hash.ToLowerInvariant()
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile
  if ($LASTEXITCODE -ne 0 -or (Get-Content (Join-Path $root 'settings.json') -Raw) -ne 'keep-user-settings') { throw 'ZIP update did not preserve user configuration' }
  Write-Output 'Native helper: EXE/ZIP path preservation, ready handshake, rollback, backups, corruption and ZIP traversal passed'
} finally { Remove-Item -LiteralPath $stage,$root -Recurse -Force }
