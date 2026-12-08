# Samsung keyboard reference analysis — 2026-12-07

Reviewed all 19 PNGs dated 2026-12-07 under `C:\Users\adelie\Downloads\Mobile Devices`. No screenshots or unrelated message contents are copied into the project.

| Screenshot time | Relevant observation |
| --- | --- |
| 15:18:07 | English QWERTY, separate digit row, inset middle letter row, wider shift/delete/enter, large spacebar |
| 15:18:10 | Korean two-set layout with the same geometry |
| 15:18:15 | First symbol page; numbers stay above three symbol rows |
| 15:18:18 | Second symbol page; consistent keyboard shape |
| 15:18:31 | Clipboard shortcut in the toolbar; temporary paste suggestion |
| 15:18:38 | English mode in messenger |
| 15:18:43 | First symbol page in messenger |
| 15:18:45 | Korean mode in messenger |
| 15:18:52 | Holding 1: original digit plus ½, ⅓, ¼, ⅕, ⅙, ⅛; two rows |
| 15:19:03 | Holding 2: 2, ⅔, ⅖ |
| 15:19:06 | Holding 3: 3, ¾, ⅗, ⅜ |
| 15:19:15 | Holding 4: 4, ⅘ |
| 15:19:18 | Holding 5: 5, ⅚, ⅝ |
| 15:19:21 | Holding 6: single-digit popup |
| 15:19:23 | Holding 7: ⅞, 7; popup stays inside the screen |
| 15:19:50 | Holding ㅂ exposes ㅃ |
| 15:19:59 | Holding ㅅ exposes ㅆ |
| 15:20:03 | Clipboard replaces the key area, three image columns, keyboard-return control |
| 15:20:07 | Clipboard supports both text and images |

The reference has a customized sky-blue surface, deeper blue letter keys, near-white special/digit keys, pink popup surfaces and cyan selection. Recreate that as a selectable **하늘색** theme, not the default. Default **라이트** uses white/black, with **다크**, **민트**, and **라벤더** alternatives. Do not copy the reference's custom font.

Long-press interaction is one continuous gesture: down starts the timer; opening and sliding only update feedback; release resolves the item under the final finger position and inserts once. Cancellation, lifting outside both the popup and original key, hiding the keyboard, and detachment must insert nothing. The 0.4 user correction requires independent simultaneous typing pointers; a second finger must not cancel an ordinary pending key. Popup ownership remains scoped to the originating key. Releasing on the original key chooses the popup's initial selection. Popups are clamped horizontally to the screen, with their default cell aligned with the source key when possible. The enter popup has exactly 3 columns and 4 rows; all 12 slots exist even when unconfigured.

Macros are configured in the app, with a title and either text (including newlines) or a reference to an imported image/GIF. Macro insertion never automatically presses send. Cursor buttons `<`/`>` move one position and `<<`/`>>` move to the current line's start/end, not the whole document. Use native movement keys so soft-wrapped lines follow the host editor's layout, with a code-point-safe logical-line fallback.

The clipboard panel displays current system clipboard items and ConPocket's own recent text/image history. Samsung's private stored history is not an Android public clipboard API. Copy image bytes into separate app-private storage and share only the selected item's URI. Exclude system-marked sensitive items and password inputs from history capture. Limit history to 24 entries and provide individual deletion.

Official references: [Samsung keyboard settings](https://www.samsung.com/us/support/answer/ANS10002366/), [Android copy/paste](https://developer.android.com/develop/ui/views/touch-and-input/copy-paste), [InputConnection](https://developer.android.com/reference/android/view/inputmethod/InputConnection).

SMS OTP is a feasibility question answered separately: SMS User Consent can deliver a single incoming message after consent; SMS Retriever needs an app hash in the message. Do not claim broad automatic access to third-party authentication messages.
