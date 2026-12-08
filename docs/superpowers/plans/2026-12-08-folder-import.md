# Folder Import Implementation Plan

**Goal:** One folder selection imports a named emoticon pack.

**Spec:** ../specs/2026-12-08-folder-import-design.md

**Architecture:** FolderImporter enumerates SAF documents and copies files through existing stores. ImportSession retains work/results without Activity references; MainActivity handles picker and presentation.

**Constraints:** Native Java/Android APIs, minSDK28, no new dependencies/storage permissions. Keep existing file picker, 100-image/12MB/4096px limits and signing identity. User-facing terminology: 이모티콘/메신저.

**Review focus:** partial provider failures; inaccessible/loading listings; metadata rollback; rotation during copying; existing single-image flow and capacity boundaries.

- [x] Add end-to-end FolderImportTest with a real test documents provider and PNG/GIF fixtures. Prove missing folder button/behavior fails via `bash gradlew :app:testDebugUnitTest --tests app.conpocket.FolderImportTest`.
- [x] Add FolderImporter.importFolder(Uri), ImportSession.start(Callable<Result>)/attach/detach and wire MainActivity's new picker (request11). Test original byte preservation, named membership/selection, mixed files, empty/denied/loading folders, remaining capacity, cancellation, rotation and existing file selection.
- [x] Run focused tests once after the code batch, fix any failures. Review the implementation, then set0.2/code16 and update README/release notes. Run `bash scripts/verify.sh` with existing signing env once for the final batch.
- [x] Publish source and signed GitHub release, verify latest metadata/APK/hash/certificate. Record validation and finish with install/use link.

Execution: in this session on feature branch, following the user's autonomous implementation/test/fix workflow. Routine implementation choices follow the spec; no user decision is pending.

Review: failed creation rollback and concurrent separate-store order overwrite were reproduced by two additional failing tests. Pack metadata creation/membership/cover now commits once; failed commits restore the prior string-metadata snapshot; all store instances serialize mutations. Both regressions and the full suite pass.
