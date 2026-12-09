package app.conpocket;

import android.view.KeyEvent;
import java.util.HashSet;
import java.util.Set;

/** Physical QWERTY input is two-set Korean, independent of the on-screen layout. */
final class PhysicalKeyboardInput {
    interface Listener {
        boolean acceptsText();
        boolean localSearch();
        void input(char value, boolean korean);
        void backspace();
        void searchEnter();
        void searchPaste();
        void searchCancel();
        void finishForNativeKey();
        void languageChanged(boolean korean);
        void languageFeedback(boolean korean);
    }
    private static final String JAMO = "ㅁㅠㅊㅇㄷㄹㅎㅗㅑㅓㅏㅣㅡㅜㅐㅔㅂㄱㄴㅅㅕㅍㅈㅌㅛㅋ";
    private final Listener listener;
    private final Set<Long> consumed = new HashSet<>(), languageKeys = new HashSet<>();
    private final Set<Long> nativeHeld = new HashSet<>();
    private final Set<Integer> rightAlt = new HashSet<>(), altChord = new HashSet<>();
    private boolean korean;

    PhysicalKeyboardInput(boolean korean, Listener listener) { this.korean = korean; this.listener = listener; }
    boolean korean() { return korean; }
    void setKorean(boolean value) {
        if (korean == value) return;
        korean = value; listener.languageChanged(value);
    }
    void resetKeys() { consumed.clear(); nativeHeld.clear(); languageKeys.clear(); rightAlt.clear(); altChord.clear(); }

    private void toggleLanguage() { setKorean(!korean); listener.languageFeedback(korean); }

    boolean down(int code, KeyEvent event) {
        if (soft(event)) return false;
        long id = identity(event);
        boolean local = listener.localSearch();
        if (code != KeyEvent.KEYCODE_ALT_RIGHT && rightAlt.contains(event.getDeviceId())) altChord.add(event.getDeviceId());
        if (nativeHeld.contains(id)) {
            // Keep the original DOWN/UP recipient when language changes mid-press.
            // A newly opened local search suppresses repeats but still releases the native key.
            if (local && !KeyEvent.isModifierKey(code)) return true;
            if (!KeyEvent.isModifierKey(code)) listener.finishForNativeKey();
            return false;
        }
        if (languageKeys.contains(id)) return true;
        boolean modifiers = event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed();
        if (consumed.contains(id) && modifiers) return true;
        if ((code == KeyEvent.KEYCODE_LANGUAGE_SWITCH || code == KeyEvent.KEYCODE_UNKNOWN && event.getScanCode() == 122)
                && !event.isCtrlPressed() && !event.isMetaPressed()
                || code == KeyEvent.KEYCODE_SPACE && event.isShiftPressed() && !modifiers) {
            if (event.getRepeatCount() == 0 && !consumed.contains(id)) toggleLanguage();
            consumed.add(id); languageKeys.add(id); return true;
        }
        if (code == KeyEvent.KEYCODE_ALT_RIGHT && !event.isCtrlPressed() && !event.isMetaPressed()
                && !event.isShiftPressed() && (event.getMetaState() & KeyEvent.META_ALT_LEFT_ON) == 0) {
            if (event.getRepeatCount() == 0 && !consumed.contains(id)) { rightAlt.add(event.getDeviceId()); altChord.remove(event.getDeviceId()); }
            consumed.add(id); return true;
        }
        if (modifiers) {
            if (local && !KeyEvent.isModifierKey(code) && code != KeyEvent.KEYCODE_TAB) {
                if (event.isCtrlPressed() && !event.isAltPressed() && !event.isMetaPressed()
                        && code == KeyEvent.KEYCODE_V) listener.searchPaste();
                else if (!event.isCtrlPressed() && !event.isMetaPressed()) {
                    int unicode = event.getUnicodeChar();
                    if (unicode >= 32 && unicode <= Character.MAX_VALUE && !Character.isSurrogate((char) unicode)) listener.input((char) unicode, false);
                }
                consumed.add(id); return true;
            }
            listener.finishForNativeKey(); return nativeKey(id);
        }
        if (KeyEvent.isModifierKey(code)) return nativeKey(id);
        if (!local && !listener.acceptsText()) return nativeKey(id);
        // Preserve native English layout/dead keys/shortcuts. A held key that began
        // as Korean remains paired until UP, even if the language changes meanwhile.
        if (!korean && !local && !consumed.contains(id)) { listener.finishForNativeKey(); return nativeKey(id); }
        if (code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z) {
            int index = code - KeyEvent.KEYCODE_A;
            char value;
            if (korean) {
                value = JAMO.charAt(index);
                if (event.isShiftPressed()) value = switch (value) {
                    case 'ㄱ' -> 'ㄲ'; case 'ㄷ' -> 'ㄸ'; case 'ㅂ' -> 'ㅃ'; case 'ㅅ' -> 'ㅆ';
                    case 'ㅈ' -> 'ㅉ'; case 'ㅐ' -> 'ㅒ'; case 'ㅔ' -> 'ㅖ'; default -> value;
                };
            } else {
                int unicode = event.getUnicodeChar();
                value = unicode >= 'a' && unicode <= 'z' || unicode >= 'A' && unicode <= 'Z'
                        ? (char) unicode : (char) ((event.isShiftPressed() ^ event.isCapsLockOn() ? 'A' : 'a') + index);
            }
            listener.input(value, korean); consumed.add(id); return true;
        }
        if (code == KeyEvent.KEYCODE_DEL) { listener.backspace(); consumed.add(id); return true; }
        if (local && (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            listener.searchEnter(); consumed.add(id); return true;
        }
        if (local && code == KeyEvent.KEYCODE_ESCAPE) { listener.searchCancel(); consumed.add(id); return true; }
        if (local && switch (code) {
            case KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MOVE_HOME,
                    KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> true;
            default -> false;
        }) { consumed.add(id); return true; }
        int unicode = event.getUnicodeChar();
        if (code == KeyEvent.KEYCODE_SPACE) unicode = ' ';
        if (unicode >= 32 && unicode <= Character.MAX_VALUE && !Character.isSurrogate((char) unicode)) {
            listener.input((char) unicode, false); consumed.add(id); return true;
        }
        listener.finishForNativeKey();
        return nativeKey(id);
    }

    boolean up(int code, KeyEvent event) {
        if (soft(event)) return false;
        long id = identity(event);
        if (nativeHeld.remove(id)) return false;
        languageKeys.remove(id);
        boolean handled = consumed.remove(id);
        if (code == KeyEvent.KEYCODE_ALT_RIGHT && rightAlt.remove(event.getDeviceId())) {
            boolean chord = altChord.remove(event.getDeviceId());
            if (handled && !chord && !event.isCanceled()) toggleLanguage();
        }
        return handled;
    }
    private boolean nativeKey(long id) {
        if (consumed.contains(id)) return true;
        nativeHeld.add(id); return false;
    }
    private static boolean soft(KeyEvent event) { return (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) != 0; }
    private static long identity(KeyEvent event) {
        return ((long) event.getDeviceId() << 32) | ((long) event.getKeyCode() & 0xffff) << 16 | event.getScanCode() & 0xffff;
    }
}
