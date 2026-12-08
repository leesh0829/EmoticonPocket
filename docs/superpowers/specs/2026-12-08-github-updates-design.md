# GitHub releases and app updates

User authorizes public GitHub repository and release publishing, app update recommendations and a button to update. New public/display terminology: 이모티콘, 메신저, 이모티콘포켓; English repository EmoticonPocket. Preserve internal app.conpocket ID and existing data/signing identity.

Public repository: leesh0829/EmoticonPocket. App checks latest published non-prerelease release and its update.json asset; exact packageName/versionCode/hash/size/trusted release URLs and APK asset match. App-open checks use a15-minute cache; manual check bypasses cache. A newer version shows a recommendation/button. Existing metadata and failure handling never block typing or normal app use. No update networking in the input-method service.

Update button starts a foreground download, checks actual package/version/signing certificates/SHA-256 and hands off to Android installer with read permission. Unknown-source permission may need a one-time Android Settings confirmation; no silent installation, no background installer starts and no re-open loop after cancellation. Download metadata/ID persist through process/permission transitions. Re-verify files after returning from background.

Future version tags trigger Linux GitHub Actions tests, signed release build and APK/update.json/checksum publishing. Signing key remains encrypted in GitHub repository secrets and never in source. Existing installation signing key is retained so updates preserve app data. App release metadata uses integer versionCode, not version-string lexicographic comparison.

Repository excludes local.properties, build/cache data, keystores, credentials and historical APK binaries; APKs are release assets. Generalized terminology applies to code UI, documentation, tests and new release notes. No source history containing earlier public-facing terms is pushed.
