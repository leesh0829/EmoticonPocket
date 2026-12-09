package app.conpocket;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Looper;
import android.text.InputType;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PhysicalKeyboardTest {
    private StickerKeyboard service;
    private EditText editor;
    private long time = 1;

    private void setup() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        editor = new EditText(activity);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        activity.setContentView(editor); editor.requestFocus();
        service = Robolectric.buildService(StickerKeyboard.class).create().get();
        EditorInfo info = new EditorInfo(); info.inputType = editor.getInputType();
        info.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        info.initialSelStart = info.initialSelEnd = 0;
        InputConnection connection = editor.onCreateInputConnection(info); assertNotNull(connection);
        ReflectionHelpers.setField(service, "mStartedInputConnection", connection);
        ReflectionHelpers.setField(service, "mInputEditorInfo", info);
        service.onStartInput(info, false);
    }
    private KeyEvent event(int action, int code, int meta, int repeat, int scan, int flags) {
        return new KeyEvent(0, time++, action, code, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD,
                scan, flags, InputDevice.SOURCE_KEYBOARD);
    }
    private boolean down(int code, int meta, int repeat) {
        KeyEvent key = event(KeyEvent.ACTION_DOWN, code, meta, repeat, 0, 0);
        return service.onKeyDown(code, key);
    }
    private boolean up(int code, int meta) { return service.onKeyUp(code, event(KeyEvent.ACTION_UP, code, meta, 0, 0, 0)); }
    private void tap(int code) { tap(code, 0); }
    private void tap(int code, int meta) {
        KeyEvent key = event(KeyEvent.ACTION_DOWN, code, meta, 0, 0, 0);
        if (!service.onKeyDown(code, key)) editor.dispatchKeyEvent(key);
        key = event(KeyEvent.ACTION_UP, code, meta, 0, 0, 0);
        if (!service.onKeyUp(code, key)) editor.dispatchKeyEvent(key);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void type(String ascii) {
        for (char key : ascii.toCharArray()) tap(KeyEvent.KEYCODE_A + Character.toLowerCase(key) - 'a',
                Character.isUpperCase(key) ? KeyEvent.META_SHIFT_ON : 0);
    }
    private String text() { return editor.getText().toString(); }
    @After public void close() { if (service != null) service.onDestroy(); }

    @Test public void physicalLettersComposeKoreanWithoutCreatingOrOpeningTheScreenKeyboard() {
        setup(); type("gksrmf"); assertEquals("한글", text());
        assertNull(ReflectionHelpers.getField(service, "panel"));
    }

    @Test public void languageKeySwitchesBothWaysAndFinalizesThePreviousWord() {
        setup(); type("rk"); assertEquals("가", text());
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH); type("b");
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH); type("sk");
        assertEquals("가b나", text());
    }

    @Test public void dedicatedLanguageRepeatDoesNotToggleAgainOrInsertAnything() {
        setup(); assertTrue(down(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, 0));
        assertTrue(down(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, 1));
        assertTrue(down(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, 2));
        assertTrue(up(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0)); type("a"); assertEquals("a", text());
    }

    @Test public void rightAltTapSwitchesButAltGrChordDoesNot() {
        setup(); tap(KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON);
        type("a"); assertEquals("a", text());
        tap(KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON);
        assertTrue(down(KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON, 0));
        assertFalse(down(KeyEvent.KEYCODE_E, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON, 0));
        assertFalse(up(KeyEvent.KEYCODE_E, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON));
        assertTrue(up(KeyEvent.KEYCODE_ALT_RIGHT, 0)); type("rk"); assertEquals("a가", text());
    }

    @Test public void shiftSpaceSwitchesOnceEvenIfShiftIsReleasedBeforeSpace() {
        setup(); assertTrue(down(KeyEvent.KEYCODE_SPACE, KeyEvent.META_SHIFT_ON, 0));
        assertTrue(down(KeyEvent.KEYCODE_SPACE, KeyEvent.META_SHIFT_ON, 1));
        assertTrue(up(KeyEvent.KEYCODE_SPACE, 0)); type("a");
        tap(KeyEvent.KEYCODE_SPACE, KeyEvent.META_SHIFT_ON); type("rk"); assertEquals("a가", text());
    }

    @Test public void koreanShiftMakesTenseLettersWhileCapsLockDoesNot() {
        setup(); tap(KeyEvent.KEYCODE_R, KeyEvent.META_CAPS_LOCK_ON); tap(KeyEvent.KEYCODE_K);
        tap(KeyEvent.KEYCODE_SPACE); type("Rk"); assertEquals("가 까", text());
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH);
        // CapsLock processing belongs to the native English key map. Verify our
        // route preserves that event instead of testing Robolectric's key map.
        assertFalse(down(KeyEvent.KEYCODE_A, KeyEvent.META_CAPS_LOCK_ON, 0));
        assertFalse(up(KeyEvent.KEYCODE_A, KeyEvent.META_CAPS_LOCK_ON));
        assertEquals("가 까", text());
    }

    @Test public void ctrlMetaAndAltShortcutsPassThroughWithoutAddingHangul() {
        setup(); type("gks");
        assertFalse(down(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON, 0));
        assertFalse(up(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON));
        assertFalse(down(KeyEvent.KEYCODE_A, KeyEvent.META_META_ON, 0));
        assertFalse(up(KeyEvent.KEYCODE_A, KeyEvent.META_META_ON));
        assertFalse(down(KeyEvent.KEYCODE_A, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON, 0));
        assertFalse(up(KeyEvent.KEYCODE_A, 0)); assertEquals("한", text());
    }

    @Test public void arrowsEndCompositionBeforeEditingAtTheNewCursor() {
        setup(); type("rksk"); assertEquals("가나", text());
        tap(KeyEvent.KEYCODE_DPAD_LEFT); type("rk"); assertEquals("가가나", text());
    }

    @Test public void physicalBackspaceUncomposesJamoAndDeletesNewlineImmediately() {
        setup(); type("gks"); tap(KeyEvent.KEYCODE_DEL); assertEquals("하", text());
        tap(KeyEvent.KEYCODE_DEL); assertEquals("ㅎ", text());
        tap(KeyEvent.KEYCODE_DEL); assertEquals("", text());
        type("sk"); tap(KeyEvent.KEYCODE_ENTER); assertEquals("나\n", text());
        tap(KeyEvent.KEYCODE_DEL); assertEquals("나", text()); type("rk"); assertEquals("나가", text());
    }

    @Test public void screenLanguageButtonAndPhysicalLanguageKeyStayInSync() {
        setup(); service.onCreateInputView();
        KeyboardPanel panel = ReflectionHelpers.getField(service, "panel"); panel.configure(false, false, "↵");
        find(panel, "한/영").performClick(); type("a"); assertEquals("a", text());
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH);
        assertNotNull(find(panel, "한국어   ␣")); type("rk"); assertEquals("a가", text());
    }

    @Test public void systemSubtypeChangeSelectsTheMatchingPhysicalLanguage() {
        setup();
        subtype(new InputMethodSubtype.InputMethodSubtypeBuilder()
                .setSubtypeLocale("en_US").setSubtypeMode("keyboard").setIsAsciiCapable(true).build());
        type("a"); assertEquals("a", text());
        subtype(new InputMethodSubtype.InputMethodSubtypeBuilder()
                .setSubtypeLocale("ko_KR").setSubtypeMode("keyboard").build());
        type("rk"); assertEquals("a가", text());
    }

    @Test public void languageModeSurvivesEditorChangesAndViewRecreation() {
        setup(); tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH);
        EditorInfo info = service.getCurrentInputEditorInfo(); service.onStartInput(info, false);
        service.onCreateInputView(); service.onStartInputView(info, false);
        KeyboardPanel panel = ReflectionHelpers.getField(service, "panel");
        assertNotNull(find(panel, "English   ␣")); type("a"); assertEquals("a", text());
    }

    @Test public void rawAndPasswordEditorsKeepNativePhysicalKeyHandling() {
        setup(); EditorInfo info = service.getCurrentInputEditorInfo();
        info.inputType = InputType.TYPE_NULL; assertFalse(down(KeyEvent.KEYCODE_A, 0, 0));
        assertFalse(up(KeyEvent.KEYCODE_A, 0));
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        assertFalse(down(KeyEvent.KEYCODE_A, 0, 0)); assertFalse(up(KeyEvent.KEYCODE_A, 0)); assertEquals("", text());
    }

    @Test public void softKeyboardEventsCannotBeTranslatedAgainOrChangeLanguage() {
        setup();
        KeyEvent down = event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, 0, 0, KeyEvent.FLAG_SOFT_KEYBOARD);
        KeyEvent up = event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, 0, 0, KeyEvent.FLAG_SOFT_KEYBOARD);
        assertFalse(service.onKeyDown(down.getKeyCode(), down)); assertFalse(service.onKeyUp(up.getKeyCode(), up));
        type("rk"); assertEquals("가", text());
    }

    @Test public void linuxHangulScanCodeCanSwitchWhenTheBridgeSendsUnknownKeyCode() {
        setup();
        assertTrue(service.onKeyDown(KeyEvent.KEYCODE_UNKNOWN, event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_UNKNOWN, 0, 0, 122, 0)));
        assertTrue(service.onKeyUp(KeyEvent.KEYCODE_UNKNOWN, event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_UNKNOWN, 0, 0, 122, 0)));
        type("a"); assertEquals("a", text());
    }

    @Test public void physicalTypingInEmoticonSearchCannotLeakIntoTheChatEditor() {
        setup(); service.onCreateInputView();
        KeyboardPanel panel = ReflectionHelpers.getField(service, "panel"); panel.configure(false, false, "↵");
        find(panel, "이모티콘").performClick(); find(panel, "이모티콘 검색").performClick();
        type("gksrmf");
        assertEquals("한글", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH); type("a");
        assertEquals("한글a", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        tap(KeyEvent.KEYCODE_DEL); tap(KeyEvent.KEYCODE_ENTER);
        assertEquals("한글", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("", text());
    }

    @Test public void alreadyComposedDesktopTextIsInsertedOnceWithoutTranslatingItAgain() {
        setup(); type("rk");
        KeyEvent committed = new KeyEvent(time++, "한글 😀", KeyCharacterMap.VIRTUAL_KEYBOARD, 0);
        assertTrue(service.onKeyMultiple(committed.getKeyCode(), 0, committed));
        assertEquals("가한글 😀", text());
    }

    @Test public void absentInputConnectionCannotSwallowPhysicalLetterEvents() {
        setup(); ReflectionHelpers.setField(service, "mStartedInputConnection", null);
        assertFalse(down(KeyEvent.KEYCODE_A, 0, 0)); assertFalse(up(KeyEvent.KEYCODE_A, 0));
    }

    @Test public void localSearchNavigationAndForwardDeleteCannotEditTheChat() {
        setup(); editor.setText("ab"); editor.setSelection(0);
        KeyboardPanel panel = openSearch();
        for (int code : new int[]{KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END}) tap(code);
        assertEquals("ab", text()); assertEquals(0, editor.getSelectionStart());
        assertEquals("", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
    }

    @Test public void localSearchWorksEvenWhenTheUnderlyingEditorIsNumeric() {
        setup(); service.getCurrentInputEditorInfo().inputType = InputType.TYPE_CLASS_NUMBER;
        KeyboardPanel panel = openSearch(); type("gksrmf");
        assertEquals("한글", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("", text());
    }

    @Test public void physicalCtrlPasteTargetsTheLocalSearchInsteadOfTheChat() {
        setup(); editor.setText("chat"); editor.setSelection(0);
        KeyboardPanel panel = openSearch();
        service.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("query", "검색어"));
        tap(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON);
        assertEquals("검색어", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("chat", text());
    }

    @Test public void physicalInputClearsStaleCompactTouchUndoInLocalSearch() {
        setup(); new KeyboardPreferences(service).setLayout(false, KoreanLayout.Type.CHEONJIIN);
        KeyboardPanel panel = openSearch();
        find(panel, "ㄱㅋ").performClick(); find(panel, "ㄱㅋ").performClick();
        assertEquals("ㅋ", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        tap(KeyEvent.KEYCODE_K); assertEquals("카", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        tap(KeyEvent.KEYCODE_DEL); assertEquals("ㅋ", ((TextView) find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("", text());
    }

    @Test public void englishKeyHeldAcrossLanguageChangeKeepsItsNativeRepeatAndKeyUp() {
        setup(); tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH);
        assertFalse(down(KeyEvent.KEYCODE_A, 0, 0));
        tap(KeyEvent.KEYCODE_LANGUAGE_SWITCH);
        assertFalse(down(KeyEvent.KEYCODE_A, 0, 1)); assertFalse(up(KeyEvent.KEYCODE_A, 0));
        type("rk"); assertEquals("가", text());
    }

    @Test public void consumedKeyRepeatCannotStartANativeShortcutMidPress() {
        setup(); assertTrue(down(KeyEvent.KEYCODE_R, 0, 0));
        assertTrue(down(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON, 1));
        assertTrue(up(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON)); assertEquals("ㄱ", text());
    }

    @Test public void canceledRightAltAndDuplicateDownDuringAChordCannotToggleLanguage() {
        setup(); int alt = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON;
        assertTrue(down(KeyEvent.KEYCODE_ALT_RIGHT, alt, 0));
        assertTrue(service.onKeyUp(KeyEvent.KEYCODE_ALT_RIGHT, event(KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_ALT_RIGHT, 0, 0, 0, KeyEvent.FLAG_CANCELED)));
        type("rk"); assertEquals("가", text());
        assertTrue(down(KeyEvent.KEYCODE_ALT_RIGHT, alt, 0)); assertFalse(down(KeyEvent.KEYCODE_E, alt, 0));
        up(KeyEvent.KEYCODE_E, alt); assertTrue(down(KeyEvent.KEYCODE_ALT_RIGHT, alt, 0));
        assertTrue(up(KeyEvent.KEYCODE_ALT_RIGHT, 0)); type("sk"); assertEquals("가나", text());
    }

    private KeyboardPanel openSearch() {
        service.onCreateInputView(); KeyboardPanel panel = ReflectionHelpers.getField(service, "panel");
        panel.configure(false, false, "↵"); find(panel, "이모티콘").performClick(); find(panel, "이모티콘 검색").performClick();
        return panel;
    }

    private void subtype(InputMethodSubtype subtype) {
        ReflectionHelpers.callInstanceMethod(service, "onCurrentInputMethodSubtypeChanged",
                ReflectionHelpers.ClassParameter.from(InputMethodSubtype.class, subtype));
    }

    private View find(View view, String value) {
        if (value.equals(view.getContentDescription()) || view instanceof TextView text && value.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), value); if (found != null) return found;
        }
        return null;
    }
}
