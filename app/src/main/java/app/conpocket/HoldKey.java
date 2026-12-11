package app.conpocket;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import java.util.function.Supplier;

/** Select on the final UP coordinates, never on popup opening or on MOVE. */
final class HoldKey extends Button {
    interface DragHold {
        void start(float x, float y);
        void move(float x, float y);
        void end(boolean cancelled);
    }
    private KeyFeedback feedback;
    private boolean previewSuppressed;
    private View leftGutter, rightGutter;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final GesturePopup popup;
    private final KeyboardTheme theme;
    private final TypingSession session;
    private final int touchSlop;
    private int pointerId = -1;
    private Supplier<GesturePopup.Options> choices;
    private Runnable repeat;
    private boolean flushOnOverlap;
    private DragHold dragHold;
    private boolean dragging;
    private float lastRawX, lastRawY;
    private boolean cancelled, opened, repeated, holdConsumed;
    private final Runnable hold = this::hold;

    HoldKey(Context context, GesturePopup popup, KeyboardTheme theme) {
        this(context, popup, theme, new TypingSession());
    }
    HoldKey(Context context, GesturePopup popup, KeyboardTheme theme, TypingSession session) {
        super(context); this.popup = popup; this.theme = theme; this.session = session;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setHapticFeedbackEnabled(false); setSoundEffectsEnabled(false);
    }
    void setFeedback(KeyFeedback value) { feedback = value; }
    void setPreviewSuppressed(boolean value) { previewSuppressed = value; if (value) closePreview(); }
    void closePreview() { if (feedback != null) feedback.close(); }
    void setChoices(Supplier<GesturePopup.Options> choices) { this.choices = choices; }
    void setRepeat(Runnable action) { repeat = action; }
    void setFlushOnOverlap(boolean enabled) { flushOnOverlap = enabled; }
    void setDragHold(DragHold listener) { dragHold = listener; }
    void extendTouchTo(View gutter, boolean left) {
        if (left) leftGutter = gutter; else rightGutter = gutter;
    }

    private void hold() {
        if (!isPressed() || cancelled || !isShown()) return;
        closePreview();
        if (dragHold != null) {
            holdConsumed = true; dragging = true; dragHold.start(lastRawX, lastRawY);
        } else if (repeat != null) {
            repeated = true; repeat.run(); handler.postDelayed(hold, 65);
        } else if (choices != null) {
            // Once the hold threshold passed, never turn failure/cancellation into Enter/send.
            holdConsumed = true;
            opened = popup.show(this, choices.get(), theme);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> startPointer(event, event.getActionIndex());
            case MotionEvent.ACTION_POINTER_DOWN -> {
                closePreview();
                // Different keys receive split DOWN events. This case is a second
                // finger on the same key: finish the older tap before tracking it.
                int index = event.getActionIndex();
                if (!withinSlop(event.getX(index), event.getY(index))) break;
                if (pointerId != -1 && (opened || holdConsumed || repeated || dragging)) cancelGesture();
                else startPointer(event, index);
            }
            case MotionEvent.ACTION_MOVE -> {
                int index = event.findPointerIndex(pointerId);
                if (index < 0 || cancelled) break;
                lastRawX = rawX(event, index); lastRawY = rawY(event, index);
                if (dragging) dragHold.move(lastRawX, lastRawY);
                else if (opened) popup.moveFor(this, lastRawX, lastRawY);
                else if (!withinSlop(event.getX(index), event.getY(index))) {
                    cancelled = true; setPressed(false); closePreview(); handler.removeCallbacks(hold);
                }
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                int index = event.getActionIndex();
                if (event.getPointerId(index) == pointerId) finishPointer(event, index);
            }
            case MotionEvent.ACTION_CANCEL -> cancelGesture();
            default -> { }
        }
        return true;
    }

    private void startPointer(MotionEvent event, int index) {
        session.begin(this);
        handler.removeCallbacksAndMessages(null); popup.cancelFor(this);
        pointerId = event.getPointerId(index);
        lastRawX = rawX(event, index); lastRawY = rawY(event, index);
        cancelled = false; opened = false; repeated = false; holdConsumed = false;
        dragging = false;
        setPressed(true);
        if (feedback != null) feedback.down(this, !previewSuppressed && event.getPointerCount() == 1);
        if (choices != null || repeat != null || dragHold != null) handler.postDelayed(hold, 380);
    }

    private void finishPointer(MotionEvent event, int index) {
        closePreview();
        handler.removeCallbacks(hold); setPressed(false); pointerId = -1;
        session.end(this);
        if (dragging) {
            dragHold.move(rawX(event, index), rawY(event, index)); finishDrag(false);
        } else if (opened && !cancelled) popup.releaseFor(this, rawX(event, index), rawY(event, index));
        else if (!cancelled && !repeated && !holdConsumed
                && withinSlop(event.getX(index), event.getY(index))) performClick();
        opened = false;
    }

    void finishForNextKey() {
        closePreview();
        handler.removeCallbacksAndMessages(null);
        finishDrag(true);
        boolean commit = flushOnOverlap && pointerId != -1 && !cancelled && !opened && !repeated && !holdConsumed;
        pointerId = -1;
        cancelled = true; holdConsumed = true; opened = false; setPressed(false);
        popup.cancelFor(this);
        if (commit) performClick();
    }

    private boolean withinSlop(float x, float y) {
        int left = leftGutter == null ? 0 : leftGutter.getWidth();
        int right = rightGutter == null ? 0 : rightGutter.getWidth();
        return x >= -left - touchSlop && x < getWidth() + right + touchSlop
                && y >= -touchSlop && y < getHeight() + touchSlop;
    }

    // getRawX(index) starts at API 29. This preserves the tracked pointer on API 28 too.
    private float rawX(MotionEvent event, int index) { return event.getRawX() + event.getX(index) - event.getX(0); }
    private float rawY(MotionEvent event, int index) { return event.getRawY() + event.getY(index) - event.getY(0); }

    void cancelGesture() {
        closePreview();
        handler.removeCallbacksAndMessages(null); cancelled = true;
        finishDrag(true);
        setPressed(false); opened = false; pointerId = -1;
        popup.cancelFor(this); session.end(this);
    }
    private void finishDrag(boolean cancelled) {
        if (dragging) { dragging = false; dragHold.end(cancelled); }
    }
    @Override public boolean performClick() { super.performClick(); return true; }
    @Override protected void onDetachedFromWindow() { cancelGesture(); super.onDetachedFromWindow(); }
}
