package app.conpocket;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Looper;
import android.text.InputType;
import android.text.Layout;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static app.conpocket.CursorNavigator.Direction.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SmartCursorTest {
    @Test public void logicalSmartArrowsReachBoundaryBeforeCrossingLine() {
        String text = "abcd\n가😀나\nxy";
        assertEquals(5, CursorNavigator.move(text, 8, SMART_UP));
        assertEquals(0, CursorNavigator.move(text, 5, SMART_UP));
        assertEquals(9, CursorNavigator.move(text, 8, SMART_DOWN));
        assertEquals(12, CursorNavigator.move(text, 9, SMART_DOWN));
    }

    @Test public void logicalSmartArrowsHandleEmptyTrailingAndUnicodeLines() {
        assertEquals(0, CursorNavigator.move("", 0, SMART_UP));
        assertEquals(0, CursorNavigator.move("", 0, SMART_DOWN));
        String text = "가😀나\n\n끝\n";
        assertEquals(0, CursorNavigator.move(text, 3, SMART_UP));
        assertEquals(4, CursorNavigator.move(text, 3, SMART_DOWN));
        assertEquals(0, CursorNavigator.move(text, 5, SMART_UP));
        assertEquals(6, CursorNavigator.move(text, 5, SMART_DOWN));
        assertEquals(6, CursorNavigator.move(text, 8, SMART_UP));
        assertEquals(8, CursorNavigator.move(text, 8, SMART_DOWN));
    }

    @Test public void nativeSmartUpUsesWrappedVisualLineThenGoesUp() {
        EditText editor = editor();
        Layout layout = editor.getLayout();
        assertTrue("Fixture must soft-wrap without newline characters", layout.getLineCount() >= 4);
        int start = layout.getLineStart(2);
        editor.setSelection(start + 3);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, SMART_UP);
        idle();
        assertEquals(start, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, SMART_UP);
        idle();
        assertEquals(1, layout.getLineForOffset(editor.getSelectionStart()));
    }

    @Test public void nativeSmartDownUsesWrappedVisualLineThenGoesDown() {
        EditText editor = editor();
        Layout layout = editor.getLayout();
        int start = layout.getLineStart(1);
        // Native Android End keeps the caret on this visual line.
        int end = layout.getLineEnd(1) - 1;
        editor.setSelection(start + 3);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, SMART_DOWN);
        idle();
        assertEquals(end, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, SMART_DOWN);
        idle();
        assertEquals(2, layout.getLineForOffset(editor.getSelectionStart()));
    }

    @Test public void editorThatRejectsKeysUsesLogicalFallbackAndAbsoluteOffset() {
        EditText editor = editor();
        InputConnection connection = new BaseInputConnection(editor, true) {
            int selection = 3;
            @Override public boolean sendKeyEvent(android.view.KeyEvent event) { return false; }
            @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
                ExtractedText text = new ExtractedText();
                text.text = "가😀나\n끝"; text.startOffset = 20;
                text.partialStartOffset = -1; text.partialEndOffset = -1;
                text.selectionStart = selection; text.selectionEnd = selection;
                return text;
            }
            @Override public boolean setSelection(int start, int end) {
                assertEquals(start, end);
                selection = start - 20;
                editor.setSelection(start - 20);
                return true;
            }
        };
        EditorCursorNavigator.move(connection, SMART_UP);
        idle();
        assertEquals(0, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, SMART_DOWN);
        idle();
        assertEquals(4, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, SMART_DOWN);
        idle();
        assertEquals(6, editor.getSelectionStart());
    }

    @Test public void rapidSmartPressesKeepEachNavigationInOrder() {
        EditText editor = editor();
        Layout layout = editor.getLayout();
        editor.setSelection(layout.getLineStart(2) + 3);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, SMART_UP);
        EditorCursorNavigator.move(connection, SMART_UP);
        idle();
        assertEquals(1, layout.getLineForOffset(editor.getSelectionStart()));
    }

    @Test public void unsupportedSmartArrowCollapsesSelectionToLogicalBoundary() {
        EditText editor = editor();
        editor.setSelection(2, 5);
        InputConnection connection = new BaseInputConnection(editor, true) {
            @Override public boolean sendKeyEvent(android.view.KeyEvent event) { return false; }
            @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
                ExtractedText text = new ExtractedText();
                text.text = "abcdef\nnext"; text.startOffset = 0;
                text.partialStartOffset = -1; text.partialEndOffset = -1;
                text.selectionStart = editor.getSelectionStart();
                text.selectionEnd = editor.getSelectionEnd();
                return text;
            }
            @Override public boolean setSelection(int start, int end) {
                editor.setSelection(start, end);
                return true;
            }
        };
        EditorCursorNavigator.move(connection, SMART_UP);
        idle();
        assertEquals(0, editor.getSelectionStart());
        assertEquals(0, editor.getSelectionEnd());
    }

    @Test public void nativeHorizontalArrowMovesOnlyOnce() {
        EditText editor = editor();
        editor.setSelection(10);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, LEFT);
        idle();
        assertEquals(9, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, RIGHT);
        idle();
        assertEquals(10, editor.getSelectionStart());
    }

    @Test public void rapidNativeHorizontalArrowsPreserveOneStepPerPress() {
        EditText editor = editor();
        editor.setSelection(10);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, LEFT);
        EditorCursorNavigator.move(connection, LEFT);
        idle();
        assertEquals(8, editor.getSelectionStart());
    }

    @Test public void cursorPadVerticalArrowMovesImmediatelyToAdjacentVisualLine() {
        EditText editor = editor();
        Layout layout = editor.getLayout();
        editor.setSelection(layout.getLineStart(2) + 3);
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        EditorCursorNavigator.move(connection, UP);
        idle();
        assertEquals(layout.getLineStart(1) + 3, editor.getSelectionStart());
        EditorCursorNavigator.move(connection, DOWN);
        idle();
        assertEquals(layout.getLineStart(2) + 3, editor.getSelectionStart());
    }

    @Test public void nativeHomeAndEndAtWrappedBoundaryDoNotJumpToLogicalBoundary() {
        EditText editor = editor();
        Layout layout = editor.getLayout();
        InputConnection connection = editor.onCreateInputConnection(new EditorInfo());
        int start = layout.getLineStart(2), end = layout.getLineEnd(2) - 1;
        editor.setSelection(start);
        EditorCursorNavigator.move(connection, LINE_START);
        idle();
        assertEquals(start, editor.getSelectionStart());
        editor.setSelection(end);
        EditorCursorNavigator.move(connection, LINE_END);
        idle();
        assertEquals(end, editor.getSelectionStart());
    }

    private EditText editor() {
        org.robolectric.android.controller.ActivityController<Activity> controller =
                Robolectric.buildActivity(Activity.class).setup().visible();
        controller.windowFocusChanged(true);
        Activity activity = controller.get();
        EditText editor = new EditText(activity);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(20);
        editor.setPadding(0, 0, 0, 0);
        editor.setText("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        activity.setContentView(editor);
        editor.measure(View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
        editor.layout(0, 0, 140, 500);
        editor.requestFocus();
        idle();
        assertTrue("Native IME key delivery requires window focus", editor.hasWindowFocus());
        return editor;
    }

    private void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
}
