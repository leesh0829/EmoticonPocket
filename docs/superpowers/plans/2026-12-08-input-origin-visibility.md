# Input-origin-aware hardware keyboard visibility

User correction supersedes0.11 always-accept visibility: Multi Control mouse/PCtyping should keep the software keyboard hidden. User prefers distinguishing direct phone touch from mouse, with repeated interactions as a fallback when origin cannot be identified. Root implementation choices announced: fresh direct finger/stylus opens normally; hardware mouse/unknown requests require3 distinct requests within800ms gaps. De-duplicate requests within80ms. Native input-tool information is API34+; older/missing information uses fallback. This counts delivered IME requests rather than receiving raw events in another app.

- [x] Inspect current always-accept overrides, official InputMethodService/EditorInfo tool callbacks, framework configuration/hide lifecycle.
- [x] Reproduce six failures from the old policy with new behavior tests (SDK28 plus actual SDK34 framework).
- [x] Add small visibility intent state; preserve platform default/global show preference, explicit force request and framework mShowInputRequested. No requestShowSelf loops, global-setting writes, accessibility permission or app tap interception.
- [x] Reset gesture on new editor/end/hide and physical typing; preserve an intentionally shown session through configuration changes until hidden.
- [x] Full ./gradlew :app:testDebugUnitTest :app:assembleDebug, focused review, APK0.13 and validation record.

Final: 226 tests and assembleDebug passed. Follow-up review caveats addressed: do not trust retained initial tool metadata; update existing frame after new-editor reset. See docs/validation-0.13.txt for platform provenance limits and artifact hash.
