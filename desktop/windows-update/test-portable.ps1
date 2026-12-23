$ErrorActionPreference = 'Stop'
# Native-only transaction smoke tests. This file is never executed in WSL.
$stage = Join-Path $env:TEMP ('desktop-update-native-' + [guid]::NewGuid())
$root = Join-Path $env:TEMP ('desktop-update-target-' + [guid]::NewGuid())
New-Item -ItemType Directory $stage,$root | Out-Null
try {
  $helper = Join-Path $PSScriptRoot 'portable-helper.ps1'
  # Load only the exact production hash function, without running a transaction.
  $tokens = $null; $parseErrors = $null
  $ast = [Management.Automation.Language.Parser]::ParseFile([IO.Path]::GetFullPath($helper), [ref]$tokens, [ref]$parseErrors)
  if ($parseErrors.Count -ne 0) { throw 'Production helper parse failed' }
  $definitions = @($ast.FindAll({ param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq 'Get-DesktopUpdateSha256' }, $false))
  if ($definitions.Count -ne 1) { throw 'Expected exactly one production SHA-256 function' }
  . ([scriptblock]::Create($definitions[0].Extent.Text))
  $knownFile = Join-Path $stage 'known-hash.bin'
  [IO.File]::WriteAllBytes($knownFile, [Text.Encoding]::ASCII.GetBytes('abc'))
  $actual = @(Get-DesktopUpdateSha256 $knownFile)
  if ($actual.Count -ne 1 -or $actual[0] -isnot [string] -or $actual[0] -cne 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad' -or $actual[0] -cnotmatch '^[0-9a-f]{64}$') { throw 'Production SHA-256 known-byte digest/output mismatch' }
  # Successful hashing must close its file handle, and a denied open must throw.
  $exclusive = [IO.FileStream]::new($knownFile, [IO.FileMode]::Open, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
  try {
    $denied = $false
    try { $null = Get-DesktopUpdateSha256 $knownFile } catch { $denied = $true }
    if (-not $denied) { throw 'Production SHA-256 accepted a denied file open' }
  } finally { $exclusive.Dispose() }
  if ((Get-DesktopUpdateSha256 $knownFile) -cne $actual[0]) { throw 'Production SHA-256 failed after denied open' }
  [IO.File]::WriteAllBytes($knownFile, [byte[]]@())
  if ((Get-DesktopUpdateSha256 $knownFile) -cne 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855') { throw 'Production SHA-256 empty-file digest mismatch' }
  Remove-Item -LiteralPath $knownFile -Force
  Write-Output 'Production SHA-256: known-byte/empty digests, canonical single output and file-handle cleanup PASS'
  $source = 'using System; using System.IO; class App { static void Main() { var p = Environment.GetEnvironmentVariable("DESKTOP_UPDATE_READY_FILE"); if (p != null) File.WriteAllText(p, "ready"); } }'
  $target = Join-Path $root 'App.exe'
  Add-Type -TypeDefinition $source -Language CSharp -OutputAssembly $target -OutputType ConsoleApplication
  $payload = Join-Path $stage 'payload.exe'
  Copy-Item -LiteralPath $target -Destination $payload
  $request = @{ target=$target;payload=$payload;parentPid=2147483647;format='exe';size=(Get-Item $payload).Length;sha256=(Get-DesktopUpdateSha256 $payload);ready=(Join-Path $stage 'ready');proceed=(Join-Path $stage 'proceed');applicationId='native.test' }
  $requestFile = Join-Path $stage 'request.json'
  # Independently verify literal known bytes through a real production helper child.
  $savedSize = $request.size; $savedDigest = $request.sha256
  [IO.File]::WriteAllBytes($payload, [Text.Encoding]::ASCII.GetBytes('abc'))
  $request.size = 3
  $request.sha256 = 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad'
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly
  if ($LASTEXITCODE -ne 0) { throw 'Production helper child rejected known-byte SHA-256 preflight' }
  Copy-Item -LiteralPath $target -Destination $payload -Force
  $request.size = $savedSize; $request.sha256 = $savedDigest
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly
  if ($LASTEXITCODE -ne 0) { throw 'Valid payload preflight failed' }
  # Exercise actual NTFS short/long aliases while both handshake leaves are absent.
  # Missing aliases are an environment failure, never a skipped regression.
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
  function Assert-AbsentHandshakeLeaves {
    foreach ($leaf in @('ready', 'proceed')) {
      if (Test-Path -LiteralPath (Join-Path $stage $leaf)) { throw ('Preflight created or reused handshake leaf: ' + $leaf) }
    }
  }
  foreach ($useShortRequest in @($false, $true)) {
    Assert-AbsentHandshakeLeaves
    $requestPath = Join-Path $(if ($useShortRequest) { $shortStage } else { $longStage }) 'request.json'
    $request.ready = Join-Path $(if ($useShortRequest) { $longStage } else { $shortStage }) 'ready'
    $request.proceed = Join-Path $(if ($useShortRequest) { $shortStage } else { $longStage }) 'proceed'
    $request | ConvertTo-Json | Set-Content $requestPath -Encoding UTF8
    Write-Output ('Absent-leaf alias case: request=' + $requestPath + '; ready=' + $request.ready + '; proceed=' + $request.proceed)
    & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestPath -ValidateOnly
    if ($LASTEXITCODE -ne 0) { throw 'Equivalent short/long handshake paths rejected' }
    Assert-AbsentHandshakeLeaves
  }
  function Assert-RejectedHandshake([string]$field, [string]$invalid) {
    $saved = $request[$field]
    try {
      $request[$field] = $invalid
      $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
      $ErrorActionPreference = 'Continue'
      & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly 2>$null
      $ErrorActionPreference = 'Stop'
      if ($LASTEXITCODE -eq 0) { throw ('Unpinned handshake accepted: ' + $field + ' input=' + $invalid) }
    } finally { $request[$field] = $saved }
  }
  $foreignParent = Join-Path $stage 'foreign-parent'
  New-Item -ItemType Directory $foreignParent | Out-Null
  foreach ($field in @('ready', 'proceed')) {
    foreach ($invalid in @($field, ('C:' + $field), ('\' + $field), (Join-Path $root $field), (Join-Path $foreignParent $field), (Join-Path $stage ($field + '-foreign')), (Join-Path $stage ('..\outside\' + $field)), (Join-Path $stage ('foreign-parent\..\' + $field)))) {
      Assert-RejectedHandshake $field $invalid
      Assert-AbsentHandshakeLeaves
    }
  }
  # Junctions need no symlink privilege and exercise both an aliased parent and
  # an existing reparse leaf. Remove links non-recursively even on assertion failure.
  $junctionParent = Join-Path $stage 'junction-parent'
  New-Item -ItemType Junction -Path $junctionParent -Value $longStage | Out-Null
  try {
    foreach ($field in @('ready', 'proceed')) { Assert-RejectedHandshake $field (Join-Path $junctionParent $field) }
  } finally { [IO.Directory]::Delete($junctionParent) }
  foreach ($field in @('ready', 'proceed')) {
    $junctionLeaf = Join-Path $stage $field
    New-Item -ItemType Junction -Path $junctionLeaf -Value $root | Out-Null
    try { Assert-RejectedHandshake $field $junctionLeaf }
    finally { [IO.Directory]::Delete($junctionLeaf) }
  }
  Assert-AbsentHandshakeLeaves
  $request.ready = Join-Path $stage 'ready'
  $request.proceed = Join-Path $stage 'proceed'
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  Write-Output 'Native handshake: absent mixed short/long aliases accepted; relative, foreign, traversal and reparse paths rejected'
  Set-Content $request.proceed 'go'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile
  if ($LASTEXITCODE -ne 0 -or -not (Test-Path (Join-Path $stage 'startup-ready')) -or (Test-Path (Join-Path $stage 'backup/App.exe'))) { throw 'Path-preserving update failed' }
  Remove-Item -LiteralPath (Join-Path $stage 'startup-ready')
  $originalHash = (Get-DesktopUpdateSha256 $target)
  # A digest-valid file that cannot start must trigger rollback to the old executable.
  [IO.File]::WriteAllText($payload, 'not a Windows executable')
  $request.size = (Get-Item $payload).Length
  $request.sha256 = (Get-DesktopUpdateSha256 $payload)
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  Remove-Item -LiteralPath (Join-Path $stage 'backup') -Recurse -Force -ErrorAction SilentlyContinue
  $ErrorActionPreference = 'Continue'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile 2>$null
  $ErrorActionPreference = 'Stop'
  if ($LASTEXITCODE -eq 0 -or (Get-DesktopUpdateSha256 $target) -ne $originalHash) { throw 'Failed startup did not roll back' }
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
  $request.format = 'zip'; $request.payload = $zipFile; $request.size = (Get-Item $zipFile).Length; $request.sha256 = (Get-DesktopUpdateSha256 $zipFile)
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
  # A legitimate allowlisted root file must pass; user configuration must not.
  $allowed = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'runtime-root-files.json') -Raw | ConvertFrom-Json
  if ($allowed.Count -ne 15 -or @($allowed | Where-Object { $_ -isnot [string] }).Count -ne 0 -or 'LICENSE.electron.txt' -notin $allowed -or 'settings.json' -in $allowed -or 'library.json' -in $allowed) { throw 'Root allowlist is not the expected flat string collection' }
  Write-Output 'Native allowlist: 15 flat strings; Electron license accepted; user configuration excluded'
  $archive = [IO.Compression.ZipFile]::Open($zipFile, 'Update')
  try { $entry = $archive.CreateEntry('settings.json'); $writer = New-Object IO.StreamWriter($entry.Open()); $writer.Write('forbidden replacement'); $writer.Dispose() } finally { $archive.Dispose() }
  $request.size = (Get-Item $zipFile).Length; $request.sha256 = (Get-DesktopUpdateSha256 $zipFile)
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  $ErrorActionPreference = 'Continue'
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile -ValidateOnly 2>$null
  $ErrorActionPreference = 'Stop'
  if ($LASTEXITCODE -eq 0 -or (Get-Content (Join-Path $root 'settings.json') -Raw) -ne 'keep-user-settings') { throw 'ZIP root user configuration was accepted or changed' }
  # The rejected fixture extracted earlier allowed entries; discard only its unpacked tree.
  Remove-Item -LiteralPath (Join-Path $stage 'unpacked') -Recurse -Force
  $archive = [IO.Compression.ZipFile]::Open($zipFile, 'Update')
  try { $archive.GetEntry('settings.json').Delete() } finally { $archive.Dispose() }
  $request.size = (Get-Item $zipFile).Length; $request.sha256 = (Get-DesktopUpdateSha256 $zipFile)
  $request | ConvertTo-Json | Set-Content $requestFile -Encoding UTF8
  & powershell.exe -NoProfile -NonInteractive -File $helper -RequestFile $requestFile
  if ($LASTEXITCODE -ne 0 -or (Get-Content (Join-Path $root 'settings.json') -Raw) -ne 'keep-user-settings') { throw 'ZIP update did not preserve user configuration' }
  Write-Output 'Native helper: EXE/ZIP path preservation, ready handshake, rollback, backups, corruption and ZIP traversal passed'
} finally { Remove-Item -LiteralPath $stage,$root -Recurse -Force }
