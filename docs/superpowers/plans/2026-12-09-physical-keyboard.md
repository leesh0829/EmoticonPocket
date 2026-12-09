# Physical Keyboard Implementation Plan

**Goal:** Physical Korean/English switching and Korean composition while the software keyboard stays hidden.

**Spec:** ../specs/2026-12-09-physical-keyboard-design.md

**Architecture:** PhysicalKeyboardInput owns key identity/language/modifier handling; StickerKeyboard routes its output into existing composition or local search. KeyboardPanel shares language changes and input routing; input_method.xml also declares English.

**Constraints:** Java17/minSDK28, no dependencies/permissions, preserve shortcuts/visibility/native raw editors, standard two-set physical mapping independent of screen layouts.

- [x] Real editor/service tests reproduce missing physical conversion, dedicated/right-Alt/ShiftSpace switching, repeats, Shift/Caps, shortcuts, cursor/delete, panel/subtype synchronization, raw/password/soft events, local search isolation, literal desktop strings.
- [x] Implement PhysicalKeyboardInput, service callbacks, panel language routing, preferences and English subtype. Run focused PhysicalKeyboardTest and existing visibility/composition tests; correct failures.
- [x] Focused independent review, fix blockers with reproducing tests. Set0.4/code18 and update usage/release docs; run signed scripts/verify.sh once for the final batch.
- [ ] Publish and verify latest release metadata/APK/hash/certificate; record real-device limitations.

Review: local-search native editing leakage, stale compact touch undo and native-held key ownership reproduced and corrected; additional null-connection/right-Alt repeat cases verified. Eight targeted regressions failed before fixes and passed afterward. Native English CapsLock is tested at the pass-through boundary rather than asserting Robolectric key-map behavior. Final full suite passed.
