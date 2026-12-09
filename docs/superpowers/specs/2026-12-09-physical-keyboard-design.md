# Physical keyboard Korean/English support

The IME currently handles only Back in physical key callbacks and declares only a Korean subtype. A physical PC keyboard therefore bypasses the screen-keyboard composer and language button entirely.

Handle dedicated LANGUAGE_SWITCH (including the generic Linux Hangul scan122 fallback), a lone right-Alt tap, and Shift+Space. One press toggles once; repeats and canceled/right-Alt modifier chords do not toggle. Balanced consumed down/up events are tracked by device/key. Soft-keyboard synthetic events bypass translation.

Use standard two-set Korean physical positions, with Shift tense letters/vowels and CapsLock ignored for Korean. Physical Korean input shares the existing validated composer/delete path; native English events and Ctrl/Alt/Meta shortcuts remain available. Raw/numeric/password fields retain native handling. Input works with no screen keyboard view; language changes must not show it. Keep screen-button, stored language and system Korean/English subtype notifications consistent.

Physical input while the IME's own emoticon search is open must edit the local search only, never the underlying chat. Already-composed desktop strings remain literal. Input-session switches discard held-key state while preserving language choice.

No new storage permission or dependency. WSL native tests/build; preserve package/signing identity. Release0.4/code18 and public instructions for the supported keys. Physical Multi Control event delivery cannot be verified without the connected device.
