# Korean keyboard input references (0.10)

The supplied Samsung selection screenshots determine the visible key arrangements. In particular, 단모음 is the screenshot's 8/8/6 arrangement (ㅂㅈㄷㄱㅅㅗㅐㅔ / ㅁㄴㅇㄹㅎㅓㅏㅣ / ㅋㅌㅊㅍㅜㅡ), without a shift key. 두벌식 and 두벌식 + 단모음 use the standard 10/9/7 arrangement. Basic and centered compact arrangements have different functional-key columns while sharing their family's algorithm. The unpictured 천지인 플러스 중앙 arrangement extends the pictured centered 천지인 with the pictured Plus consonant pairs.

Sources inspected on 2026-12-08:

- [Rivo mini manufacturer manual, sections E5–E6, PDF page 10](https://rivo.me/ko/rivomini/manual_1.0.4.pdf#page=10): primary documentation for 천지인 ㅣ/ㆍ/ㅡ, consonant cycles ㄱ/ㅋ/ㄲ, ㄴ/ㄹ, ㄷ/ㅌ/ㄸ, ㅂ/ㅍ/ㅃ, ㅅ/ㅎ/ㅆ, ㅈ/ㅊ/ㅉ, ㅇ/ㅁ; 나랏글's six consonants, paired ㅏㅓ and ㅗㅜ vowels, explicit stroke/tense commands and ㄴ→ㄸ, ㅁ→ㅃ tense shortcuts. PDF text extraction occasionally substitutes similar jamo, so compare with the supplied screenshot.
- [Samsung Members: 천지인 플러스 쌍자음](https://r1.community.samsung.com/t5/갤럭시-a-j-노트/천지인-플러스-쌍자음/td-p/8893861) and [Samsung Members: all five Plus tense keys](https://r1.community.samsung.com/t5/good-lock/키즈카페에서-쌍자음-입력-방식을-바꾸는-기능이-생겼으면-좋겠습니다/td-p/11748416): Samsung-hosted user reports, with a staff acknowledgement on the first page, establish that Plus repeats the aspirated keys ㅋ/ㅌ/ㅍ/ㅎ/ㅊ to produce ㄲ/ㄸ/ㅃ/ㅆ/ㅉ. This differs from 단모음's ㄱ/ㄷ/ㅂ/ㅅ/ㅈ double taps.
- [H나랏글 developer's App Store description](https://apps.apple.com/us/app/h나랏글/id6825797261): primary implementer description of the stroke chains ㄱ→ㅋ, ㄴ→ㄷ→ㅌ, ㅁ→ㅂ→ㅍ, ㅅ→ㅈ→ㅊ, ㅇ→ㅎ and explicit tense conversion.
- [SKY-II 한글 reference](https://dark.namu.moe/w/SKY-II%20한글): Vega's complete paired-key arrangement, three taps for tense consonants and the 나무위키 example.
- [돛단배 input-method developer's implementation notes](https://blog.peremen.name/entry/dotdanbae-hangul-input-for-sailfish-os/): primary implementer notes on compact-key conflict boundaries and the Vega ㅣㅡ key's third-tap ㅢ shortcut.
- [WM Keyboard implementer's Korean-layout documentation](https://wmkeyboard.github.io/languages/cjk/): primary implementer reference for Cheonjiin vowel strokes, pending dot cycling, Plus tense keys, Vega vowel combinations, and Naratgeul stroke operations on combined ㅐ/ㅔ.
- [Samsung 단모음 usage example](https://nara.tistory.com/12454): confirms double-tap consonants and y-vowels, and the 학교 ambiguity requiring a pause between ㄱ keys.

## Transport contract

`KoreanLayout.fromId(String)` returns a layout object, safely defaulting to 두벌식 for null/stale IDs. Both the layout and its `Type` expose `title`, `qwerty` and `splitSupported`. Only 두벌식 and 단모음 support splitting.

`KoreanKeyEngine.press(token, uptimeMillis)` returns an atomic suffix edit: remove `Edit.remove` raw compatibility-jamo characters from the existing `HangulComposer`, then append `Edit.append`. This is not a rendered-text count. Cheonjiin's incomplete dot strokes may temporarily emit `ㆍ` or `ㆍㆍ`. Subsequent strokes replace that suffix with a modern vowel; the existing composer then builds the syllable.

Literal jamo are QWERTY key tokens. Compact group tokens match their displayed jamo groups. Naratgeul additionally consumes `@stroke` and `@tense`. Generic functional commands (`@delete`, `@enter`, `@space`, `@language`, `@symbols`, `@comma`, `@period`, `@left`, `@right`) are handled by the panel/service; they never become Korean text. Enter, space, navigation, language/symbol changes and external editor invalidation reset the engine. Search owns an independent engine/composer.

`KoreanKeyEngine.backspace(uptimeMillis)` returns an atomic inverse edit of the latest text-producing physical key. It restores the previous stroke/cycle/modifier state and refreshes its selection time to the deletion time, so `갸 → delete → 가 → ㆍ → 갸` also works after a pause. If it returns null, the owner performs its ordinary raw composer/editor deletion. The history is bounded to 128 keys, and context resets clear it. The actual input and local search paths both use this API; they do not feed `@delete` to `press`.

Implicit multi-tap selection expires at 800 ms, including the exact boundary; expiry preserves composition deletion history. A reversed clock clears both. A different consonant begins another letter. Explicit Naratgeul modifiers remain applicable to the current pending letter after a reading pause. Reset clears engine selection/history, leaving already-emitted text to the owner's composer lifecycle.

## Validation

`KoreanLayoutEngineTest` exercises the real existing `HangulComposer`, all 21 Cheonjiin vowels, both basic/centered variants, distinct Plus tense keys, Vega paired vowels and third-tap ㅢ, Naratgeul stroke/tense/combined vowels, 학교/한글/신라/서울 examples, stroke deletion and continuation across pauses, bounded undo history, the exact timeout boundary, reversed time, reset, and functional command isolation. It runs as a local JUnit test without Android or new dependencies. `CompactServiceTest` additionally checks the Android editor and local search transport, external clears, Enter/new message separation and delayed stroke correction.
