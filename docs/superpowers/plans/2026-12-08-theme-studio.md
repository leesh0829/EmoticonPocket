# Theme studio implementation plan

> Agentic workers: execute natively and use dispatching-parallel-agents for independent assets, theme model and crop modules. Root owns editor and runtime integration.

**Goal:** Original vector controls and a complete live keyboard theme editor.
**Architecture:** Immutable extended KeyboardTheme; ThemeStore persists active theme. Original IconDrawable/KeycapDrawable plus shared themed runtime rendering. WallpaperCropActivity writes private cropped file; theme editor holds draft until Save.
**Spec:** docs/superpowers/specs/2026-12-08-theme-studio-design.md
**Constraints:** Java17/SDK35/min28, no dependencies/permissions/haptics, WSL only, no parallel Gradle runs, preserve existing data/touch geometry.

- [x] Theme model/persistence/palettes: tests for legacy preset, all custom roles/styles/wallpaper roundtrip, draft isolation and invalid input; implement agreed ThemeStore APIs.
- [x] Original vector icons and keycap drawable: render bounds/tints/styles; replace clipboard footer and popup colors; root integrates keyboard keys.
- [x] Wallpaper crop: bounded decode, fixed-aspect drag/pinch/zoom, private output and cancellation; pure transform and native view tests.
- [x] ThemeEditorActivity + preview with hotspot hit testing, color picker and horizontal palette/style trays, saved-state draft, explicit save/cancel, wallpaper result integration.
- [x] Route settings to editor, apply runtime theme to toolbar/function keys/popups/wallpaper, update version 0.7.
- [x] Coordinated red/green tests, fresh review, final ./gradlew :app:testDebugUnitTest :app:assembleDebug, versioned APK and validation record.

Review focus: preview/runtime parity; image cancellation never changes active theme; stable hitboxes under styles; transparency and contrast stay user-controlled; process recreation preserves unsaved draft; native icons don't depend on emoji fonts.

User steering implemented: final Save prompts a theme name; multiple immutable named profiles, update/Save As, gallery activation/edit/delete and persisted reset baselines.
Final validation: 127 tests, no failures/errors/skips; APK builds in WSL. See docs/validation-0.7.txt.
