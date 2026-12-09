package app.conpocket;

import android.app.Activity;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Exercise real EditText editing with the optional capabilities absent in some editors. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EditorCompatibilityTest {
    private StickerKeyboard service;
    private KeyboardPanel.Listener keys;
    private EditText editor;
    private InputConnection nativeEditor;
    private boolean extraction = true, beforeReadable = true, codePointDelete = true, charDelete = true;
    private boolean acknowledgeIgnoredDelete, asynchronousKeys;
    private int beforeLimit = Integer.MAX_VALUE, oldCursor;
    private final StringBuilder submitted = new StringBuilder();

    private void setup(boolean sendAction) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        editor = new EditText(activity);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        activity.setContentView(editor); editor.requestFocus();
        nativeEditor = editor.onCreateInputConnection(new EditorInfo()); assertNotNull(nativeEditor);
        EditText target = editor;
        InputConnection connection = new InputConnectionWrapper(nativeEditor, false) {
            @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
                return extraction ? super.getExtractedText(request, flags) : null;
            }
            @Override public CharSequence getTextBeforeCursor(int count, int flags) {
                return beforeReadable ? super.getTextBeforeCursor(Math.min(count, beforeLimit), flags) : null;
            }
            @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
                return codePointDelete ? super.deleteSurroundingTextInCodePoints(before, after) : acknowledgeIgnoredDelete;
            }
            @Override public boolean deleteSurroundingText(int before, int after) {
                return charDelete && super.deleteSurroundingText(before, after);
            }
            @Override public boolean performEditorAction(int action) {
                submitted.append(editor.getText()); editor.setText(""); return true;
            }
            @Override public boolean sendKeyEvent(KeyEvent event) {
                if (asynchronousKeys) {
                    // Robolectric has no bound cross-process IME dispatch channel. Queue
                    // the real target's key dispatch, including the native false ack.
                    new android.os.Handler(Looper.getMainLooper()).post(() -> target.dispatchKeyEvent(event));
                    return false;
                }
                return target.dispatchKeyEvent(event);
            }
        };
        service = Robolectric.buildService(StickerKeyboard.class).create().get();
        EditorInfo info = new EditorInfo();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = sendAction ? EditorInfo.IME_ACTION_SEND : EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        info.initialSelStart = info.initialSelEnd = 0;
        ReflectionHelpers.setField(service, "mStartedInputConnection", connection);
        ReflectionHelpers.setField(service, "mInputEditorInfo", info);
        service.onCreateInputView();
        KeyboardPanel panel = ReflectionHelpers.getField(service, "panel");
        keys = ReflectionHelpers.getField(panel, "listener");
    }

    private void type(String jamo) { for (char key : jamo.toCharArray()) keys.input(key, true); }
    private String text() { return editor.getText().toString(); }
    private void notifySelection(boolean nativeSpanEnded) {
        if (nativeSpanEnded) nativeEditor.finishComposingText();
        int cursor = editor.getSelectionEnd();
        int start = BaseInputConnection.getComposingSpanStart(editor.getText());
        int end = BaseInputConnection.getComposingSpanEnd(editor.getText());
        service.onUpdateSelection(oldCursor, oldCursor, cursor, cursor, start, end);
        oldCursor = cursor;
    }
    private void typeWithCallbacks(String jamo, boolean endSpan) {
        for (char key : jamo.toCharArray()) { keys.input(key, true); notifySelection(endSpan); }
    }
    private void delete() { keys.backspace(); Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    @After public void close() { if (service != null) service.onDestroy(); }

    @Test public void missingExtractedTextDoesNotSplitJamoAfterSpanEndNotifications() {
        extraction = false; setup(false);
        typeWithCallbacks("ㄱㅗㅏㅊㅓㄴㅊㅓㅇㅅㅏㅇㅕㄱ", true);
        assertEquals("과천청사역", text());
    }

    @Test public void missingExtractedTextAndUnreportedSpanStillComposeContinuousWords() {
        extraction = false; setup(false);
        for (char key : "ㅎㅏㄴㄱㅡㄹ".toCharArray()) {
            keys.input(key, true);
            int cursor = editor.getSelectionEnd();
            service.onUpdateSelection(oldCursor, oldCursor, cursor, cursor, -1, -1);
            oldCursor = cursor;
        }
        assertEquals("한글", text());
    }

    @Test public void shortenedSurroundingTextIsNotMistakenForAnExternalEdit() {
        beforeLimit = 1; setup(false);
        typeWithCallbacks("ㅎㅏㄴㄱㅡㄹㅇㅣㅂㄴㅣㄷㅏ", false);
        assertEquals("한글입니다", text());
    }

    @Test public void opaqueEditorCanContinueCompositionUsingItsOwnSelectionNotifications() {
        extraction = false; beforeReadable = false; setup(false);
        typeWithCallbacks("ㅎㅏㄴㄱㅡㄹ", true);
        assertEquals("한글", text());
    }

    @Test public void genuineCursorMovementStillEndsCompositionWhenExtractedTextIsUnavailable() {
        extraction = false; setup(false);
        typeWithCallbacks("ㄱㅏㄱㅏ", false); assertEquals("가가", text());
        editor.setSelection(1);
        service.onUpdateSelection(2, 2, 1, 1, 0, 2);
        type("ㄴㅏ"); assertEquals("가나가", text());
    }

    @Test public void delayedEmptySelectionAfterSendCannotSplitTheNextSyllableWithoutExtraction() {
        extraction = false; setup(true);
        typeWithCallbacks("ㄱㅏ", false); keys.enter();
        assertEquals("가", submitted.toString());
        type("ㄴ"); service.onUpdateSelection(1, 1, 0, 0, -1, -1);
        type("ㅏ"); assertEquals("나", text());
    }

    @Test public void oldSpaceBoundaryNotificationCannotReanchorTheNewWordOverEarlierText() {
        extraction = false; setup(false); typeWithCallbacks("ㄱㅏ", false);
        keys.input(' ', false); type("ㄴ");
        service.onUpdateSelection(1, 1, 1, 1, -1, -1);
        type("ㅏ"); assertEquals("가 나", text());
    }

    @Test public void largerOldMessageCursorCannotReanchorTheNewMessage() {
        extraction = false; setup(true); type("ㄱㅏㄴㅏㄷㅏㄹㅏㅁㅏ"); keys.enter();
        type("ㄴ"); service.onUpdateSelection(5, 5, 5, 5, -1, -1);
        type("ㅏ"); assertEquals("나", text());
    }

    @Test public void completeSnapshotStillDetectsExternalReplacementWhenShortSuffixMatches() {
        beforeLimit = 1; setup(false); type("ㄱㅏㄴㅏ");
        editor.setText("다나"); editor.setSelection(2);
        type("ㄷㅏ"); assertEquals("다나다", text());
    }

    @Test public void selectionDuringCompositionReplacesOnlyTheSelectedText() {
        beforeLimit = 1; setup(false); type("ㄱㅏㄱㅏ");
        editor.setSelection(1, 2); type("ㄴㅏ"); assertEquals("가나", text());
    }

    @Test public void newlineCanBeDeletedImmediatelyWhenCodePointDeletionIsUnsupported() {
        codePointDelete = false; setup(false);
        type("ㄱㅏ"); keys.enter(); assertEquals("가\n", text());
        delete(); assertEquals("가", text());
        delete(); assertEquals("", text());
        type("ㄴㅏ"); assertEquals("나", text());
    }

    @Test public void deletionFallbackKeepsSurrogatePairsIntactAndDoesNotDeleteAnExtraCharacter() {
        codePointDelete = false; setup(false);
        editor.setText("A😀\n"); editor.setSelection(editor.length());
        delete(); assertEquals("A😀", text());
        delete(); assertEquals("A", text());
        delete(); assertEquals("", text());
        delete(); assertEquals("", text());
    }

    @Test public void nativeDeleteKeyIsUsedWhenBothSurroundingDeletionMethodsAreUnsupported() {
        codePointDelete = false; charDelete = false; setup(false);
        editor.setText("가\n"); editor.setSelection(editor.length());
        delete(); assertEquals("가", text());
        delete(); assertEquals("", text());
    }

    @Test public void nativeDeleteKeyCanDeleteWithoutSurroundingTextAccess() {
        codePointDelete = false; beforeReadable = false; setup(false);
        editor.setText("A😀"); editor.setSelection(editor.length());
        delete(); assertEquals("A", text());
    }

    @Test public void shortenedContextCannotMakeDeletionLeaveHalfOfASurrogatePair() {
        codePointDelete = false; beforeLimit = 1; setup(false);
        editor.setText("A😀"); editor.setSelection(editor.length());
        delete(); assertEquals("A", text());
    }

    @Test public void acknowledgedButUnsupportedCodePointDeletionCannotBlockNewlineDeletion() {
        codePointDelete = false; acknowledgeIgnoredDelete = true; setup(false);
        type("ㄱㅏ"); keys.enter(); delete(); assertEquals("가", text());
    }

    @Test public void queuedNativeDeleteCannotDeleteACharacterFromTheImmediatelyFollowingInput() {
        codePointDelete = false; charDelete = false; asynchronousKeys = true; setup(false);
        type("ㄱㅏ"); keys.enter(); keys.backspace(); type("ㄴㅏ");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("가나", text());
    }

    @Test public void switchingEditorsCannotReplayDeferredInputIntoTheNewField() {
        codePointDelete = false; charDelete = false; asynchronousKeys = true; setup(false);
        type("ㄱㅏ"); keys.enter(); keys.backspace(); type("ㄴㅏ");
        service.onFinishInput();
        EditText other = new EditText(editor.getContext()); other.setInputType(InputType.TYPE_CLASS_TEXT);
        ((Activity) editor.getContext()).setContentView(other); other.requestFocus();
        InputConnection next = other.onCreateInputConnection(new EditorInfo());
        ReflectionHelpers.setField(service, "mStartedInputConnection", next);
        EditorInfo info = new EditorInfo(); info.inputType = InputType.TYPE_CLASS_TEXT;
        info.initialSelStart = info.initialSelEnd = 0;
        ReflectionHelpers.setField(service, "mInputEditorInfo", info);
        service.onStartInput(info, false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("", other.getText().toString());
        type("ㄷㅏ"); assertEquals("다", other.getText().toString());
    }

    @Test public void standardCommittedDeletionOnlyDeletesOneCharacter() {
        setup(false); editor.setText("ab\n"); editor.setSelection(editor.length());
        delete(); assertEquals("ab", text());
    }

    @Test public void selectedTextDeletionDoesNotEatCharactersOutsideTheSelection() {
        codePointDelete = false; setup(false); editor.setText("가나다"); editor.setSelection(1, 2);
        delete(); assertEquals("가다", text());
    }
}
