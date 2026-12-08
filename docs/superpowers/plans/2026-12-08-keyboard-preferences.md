# Keyboard preferences implementation plan

**Goal:** Requested toolbar order,9 Korean input choices and editable runtime keyboard settings.
**Spec:** docs/superpowers/specs/2026-12-08-keyboard-preferences-design.md
**Execution:** dispatching-parallel-agents for independent layout engine, preference UI/model, runtime Panel integration; root owns service transport/integration/review/package. WSL-native Gradle only; no parallel Gradle processes.

- [x] KoreanLayout definitions + KoreanKeyEngine, native-Java edit operations, reference research and meaningful Korean composition regressions for each family.
- [x] KeyboardPreferences persistence + controls in KeyboardSettingsActivity; pattern validation and current date/time insertion helper; preferences backward defaults/migration tests.
- [x] KeyboardPanel toolbar order/visibility/type rendering/split; height scaling and key feedback configuration; shared popup release-time dynamic values.
- [x] StickerKeyboard compact transport handles atomic remove/raw append with prior composition validation; local search compact edits isolated. Settings manifest permission only for optional vibration.
- [x] Coordinated RED/GREEN and full ./gradlew :app:testDebugUnitTest :app:assembleDebug; fresh review, fix observed defects; APK0.10 and record.

Shared interfaces are fixed in agent briefs before implementation. Default behavior and all existing regression tests remain unless explicitly changed by the user.

Final validation: 211 tests, 0 failures/errors/skipped; assembleDebug successful. APK and SHA-256 recorded in docs/validation-0.10.txt. Review findings resolved, including paused stroke correction and compact multi-touch transitions. No physical Galaxy test.
