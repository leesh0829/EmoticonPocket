# GitHub releases and app updates implementation plan

Spec: docs/superpowers/specs/2026-12-08-github-updates-design.md

- [x] Inspect repo/toolchain/auth and confirm public visibility/user terminology.
- [x] Delegate isolated release manifest/client and installer UI/verifier with fixed interfaces; tests first.
- [x] Create public repository and configure encrypted signing secrets using existing install identity.
- [x] App-open update banner/manual check integration, cache/lifecycle tests; preserve existing UI.
- [x] Release build signing, packaging script/tests and pinned GitHub Actions tag workflow.
- [x] Generalize Korean/English product descriptions and source terms; exclude local/private/build artifacts.
- [x] Full local tests/build and focused review; verify release APK same signer as prior version.
- [x] Push clean initial source/tag; wait for signed public release and verify live metadata/downloads.
