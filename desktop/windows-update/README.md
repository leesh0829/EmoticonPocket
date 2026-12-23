# Windows update integration

The application owns update checks in the main process. Startup checks run after eight seconds;
Updates → Check for updates and Cancel update download remain available. Downloads and restart/install
each require confirmation. Offline/rate-limit errors never prevent ordinary use. Only numeric stable
versions strictly newer than package.json are accepted; repository URLs and application ID are pinned
in config.json. Neither configuration nor published artifacts contain credentials.

NSIS builds use pinned electron-updater 6.8.11 (builder-util-runtime 9.7.0), manual download and
manual installation. The pinned httpExecutor adapter bounds metadata at 1 MiB and downloads at
512 MiB, validates SHA-256 and framework SHA-512, and retains framework caching, signature checks
and quitAndInstall(false, true). Differential/web installers are disabled. Existing signing configuration
is retained; release owners must continue signing with the existing identity when one is configured.

Portable builds use update-windows-portable.json with the same manifest fields as update-windows.json:
applicationId, version, assetUrl, sha256, size, releaseUrl and format (exe for an outer portable launcher,
zip for extracted ZIP apps). A ZIP cannot update an outer portable EXE or vice versa. The helper waits
for preflight ready, user confirmation and graceful app exit; it never kills processes or elevates.
It backs up only replaced package files, preserves the current executable path, rejects unsafe ZIP paths,
symlinks, duplicates and oversized expanded content, then checks a ready marker after restart.
Startup failure rolls back; a running app that declines graceful close leaves backups and result.txt
for manual recovery instead of overwriting locked files. ZIPs may contain only root files and the
resources/locales/swiftshader directories. userData/settings/library files are outside that plan.
The native helper and staging request are local, never downloaded executable scripts.

Package version: use the actual package.json version and tag desktop-v<version>.
Run npm ci, npm run test:updates, then npm run build:win on native Windows.
Run windows-update/test-portable.ps1 in Windows PowerShell to verify native transactions.
The Windows workflow builds only Windows distributions. It publishes only matched binary artifacts
and update metadata; portable/helper native execution has not been validated from WSL.

Desktop uses desktop-v<version> tags and scans stable releases independently of GitHub latest.
Every desktop release uses --latest=false. Existing v* Android release and update.json are untouched;
Android latest discovery therefore continues to receive Android releases. Desktop release contract is
EmoticonPocket-PC-<version>-x64.zip plus update-windows-portable.json.
