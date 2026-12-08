# Keyboard controls implementation plan

**Goal:** Match the referenced keyboard's layout and gesture behavior while adding user-configured macros, clipboard and cursor controls.

**Architecture:** Retain the native Java IME and existing Hangul engine. Keep hit testing/cursor fallback/alternate mappings independent of Android for unit tests; use an IME-owned popup window whose gesture is tracked by the original pressed key. Store themes/macros and local clipboard metadata in app-private preferences.

**Spec:** `docs/reference-analysis-2026-12-07.md`, plus the user's follow-up requiring text and image macros and selectable themes.

**Constraints:** Android 9+, current Java/Gradle toolchain; WSL build only; preserve imported files and debug signing; one relevant validation command per implementation batch. No device/emulator is connected.

1. Test final-position popup selection, cancellation, duplicate release, 12-cell geometry and code-point/line cursor boundaries. Run the unit tests red, implement those helpers and alternate mappings.
2. Implement press/hold/slide/release buttons and non-focusable IME-owned popups. Integrate the 1–0 fractions, Korean shifted letters, English case variants and 3×4 enter macro grid. Cancel pending input on hide/detach/multi-touch.
3. Add one app settings screen for five theme previews and editing twelve text/image macro slots. Preserve exact text/newlines; empty slots insert nothing; stale image references produce a visible message.
4. Add local text/image clipboard history, individual removal, current clip capture and a three-column keyboard panel. Keep clipboard images separate from the sticker library. Integrate native cursor arrows and line movement, with logical-line fallback.
5. Update instructions and APK version. Validate the full unit suite and APK using `./gradlew :app:testDebugUnitTest :app:assembleDebug`; package a versioned APK and report physical-device verification limits.

Review focus: screen-edge popup clipping; actual up-event coordinates rather than stale hover; default key not inserted alongside an alternate/macro; newline-preserving text macros; deleted macro images; no double cursor movement if native handling succeeds; no screenshot contents in committed files.
