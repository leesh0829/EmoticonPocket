package app.conpocket;

import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Uses the editor's visual-line navigation, with logical-line fallback for unsupported keys. */
final class EditorCursorNavigator {
    // Entries live only until their last posted navigation check completes.
    private static final Map<InputConnection, ArrayDeque<CursorNavigator.Direction>> pending = new IdentityHashMap<>();
    private EditorCursorNavigator() { }

    static void move(InputConnection connection, CursorNavigator.Direction direction) {
        if (connection == null) return;
        ArrayDeque<CursorNavigator.Direction> queue = pending.get(connection);
        if (queue != null) {
            queue.add(direction);
            return;
        }
        queue = new ArrayDeque<>();
        queue.add(direction);
        pending.put(connection, queue);
        runNext(connection);
    }

    private static void runNext(InputConnection connection) {
        CursorNavigator.Direction direction = pending.get(connection).getFirst();
        try {
            if (direction == CursorNavigator.Direction.SMART_UP || direction == CursorNavigator.Direction.SMART_DOWN) {
                moveSmart(connection, direction);
            } else {
                ExtractedText before = extracted(connection);
                boolean accepted = sendKey(connection, keyCode(direction));
                afterNativeEvents(connection, () -> {
                    ExtractedText after = extracted(connection);
                    // A false result can still have queued native movement. Fall back only if
                    // the editor stayed unchanged after processing that event pair.
                    // At a soft-wrap edge an unchanged Home/End is already the native result;
                    // applying a logical boundary there would jump across visual lines.
                    if (!accepted && sameSelection(before, after)
                            && direction != CursorNavigator.Direction.LINE_START
                            && direction != CursorNavigator.Direction.LINE_END) {
                        fallback(connection, after, direction);
                    }
                    complete(connection);
                });
            }
        } catch (RuntimeException exception) {
            pending.remove(connection);
            throw exception;
        }
    }

    private static void complete(InputConnection connection) {
        ArrayDeque<CursorNavigator.Direction> queue = pending.get(connection);
        queue.removeFirst();
        if (queue.isEmpty()) pending.remove(connection);
        else runNext(connection);
    }

    private static void afterNativeEvents(InputConnection connection, Runnable check) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { check.run(); }
            catch (RuntimeException disconnectedEditor) {
                // The input session can close while its native keys are queued.
                pending.remove(connection);
            }
        });
    }

    private static void moveSmart(InputConnection connection, CursorNavigator.Direction direction) {
        boolean up = direction == CursorNavigator.Direction.SMART_UP;
        ExtractedText before = extracted(connection);
        sendKey(connection, up ? KeyEvent.KEYCODE_MOVE_HOME : KeyEvent.KEYCODE_MOVE_END);
        // BaseInputConnection queues native events and can return false even when it dispatched
        // them. Let the editor process the complete key pair before observing or falling back.
        afterNativeEvents(connection, () -> {
            ExtractedText after = extracted(connection);
            if (!sameSelection(before, after)) {
                complete(connection);
                return;
            }
            CursorNavigator.Direction vertical = up ? CursorNavigator.Direction.UP : CursorNavigator.Direction.DOWN;
            sendKey(connection, keyCode(vertical));
            afterNativeEvents(connection, () -> {
                ExtractedText moved = extracted(connection);
                if (sameSelection(after, moved)) fallback(connection, moved, direction);
                complete(connection);
            });
        });
    }

    private static boolean sameSelection(ExtractedText before, ExtractedText after) {
        return valid(before) && valid(after)
                && before.startOffset == after.startOffset
                && before.selectionStart == after.selectionStart && before.selectionEnd == after.selectionEnd
                && before.text.toString().contentEquals(after.text);
    }

    private static ExtractedText extracted(InputConnection connection) {
        ExtractedTextRequest request = new ExtractedTextRequest();
        request.hintMaxChars = Integer.MAX_VALUE;
        request.hintMaxLines = Integer.MAX_VALUE;
        ExtractedText text = connection.getExtractedText(request, 0);
        if (!valid(text)) return null;
        // Editors can reuse their response object or editable buffer for the next request.
        ExtractedText snapshot = new ExtractedText();
        snapshot.text = text.text.toString();
        snapshot.startOffset = text.startOffset;
        snapshot.selectionStart = text.selectionStart;
        snapshot.selectionEnd = text.selectionEnd;
        snapshot.partialStartOffset = text.partialStartOffset;
        snapshot.partialEndOffset = text.partialEndOffset;
        return snapshot;
    }

    private static boolean valid(ExtractedText text) {
        return text != null && text.text != null && text.startOffset >= 0
                && text.partialStartOffset < 0
                && text.selectionStart >= 0 && text.selectionStart <= text.text.length()
                && text.selectionEnd >= 0 && text.selectionEnd <= text.text.length();
    }

    private static void fallback(InputConnection connection, ExtractedText text, CursorNavigator.Direction direction) {
        if (!valid(text)) return;
        int start = text.selectionStart, end = text.selectionEnd;
        int target;
        if (start != end && (direction == CursorNavigator.Direction.LEFT || direction == CursorNavigator.Direction.RIGHT)) {
            target = direction == CursorNavigator.Direction.LEFT ? Math.min(start, end) : Math.max(start, end);
        } else target = CursorNavigator.move(text.text.toString(), end, direction);
        connection.setSelection(text.startOffset + target, text.startOffset + target);
    }

    private static int keyCode(CursorNavigator.Direction direction) {
        return switch (direction) {
            case LEFT -> KeyEvent.KEYCODE_DPAD_LEFT;
            case RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT;
            case UP -> KeyEvent.KEYCODE_DPAD_UP;
            case DOWN -> KeyEvent.KEYCODE_DPAD_DOWN;
            case LINE_START, SMART_UP -> KeyEvent.KEYCODE_MOVE_HOME;
            case LINE_END, SMART_DOWN -> KeyEvent.KEYCODE_MOVE_END;
        };
    }

    private static boolean sendKey(InputConnection connection, int code) {
        long time = SystemClock.uptimeMillis();
        int flags = KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE;
        boolean accepted = connection.sendKeyEvent(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, code,
                0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags));
        connection.sendKeyEvent(new KeyEvent(time, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code,
                0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags));
        return accepted;
    }
}
