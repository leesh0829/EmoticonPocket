# Punctuation popup and emoji picker

User supplied a concrete correction and reference images. Continue in existing native Java app, WSL Gradle, without a new approval gate (user autonomy instructions).

- [x] Reproduce long-label truncation in real popup layout and smile release inserting a glyph rather than opening a picker.
- [x] Preserve six-column symbol rows; span each footer shortcut across two columns, fit complete one-line text. Use the same cell geometry for hover, release and source-key fallback; preserve macro grids.
- [x] Original smile vector opens an in-keyboard Unicode emoji panel only on release. Categories and recent choices, text insertion using complete sequences, backspace and return/back. Preserve local sticker search isolation.
- [x] Test final release on wide cells, cancellation, emoji insertion/navigation/local search; run one full Gradle test/build command per change batch, review, package APK0.12 and validation record.

No new dependencies or network emoji assets. Android renders emoji with the device font. Existing settings/themes/macros and normal typing stay compatible.

Validation: 219 tests passed, assembleDebug successful; native popup/palette render inspected; APK/hash in docs/validation-0.12.txt.
