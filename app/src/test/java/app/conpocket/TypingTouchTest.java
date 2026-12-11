package app.conpocket;

import android.app.Activity;
import android.graphics.Rect;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TypingTouchTest {
    private final StringBuilder typed = new StringBuilder();
    private int sends;
    private long time = 1;

    private KeyboardPanel panel() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        KeyboardPanel panel = new KeyboardPanel(activity, new KeyboardPanel.Listener() {
            @Override public void input(char key, boolean korean) { typed.append(key); }
            @Override public void backspace() { }
            @Override public void enter() { sends++; }
            @Override public void finishComposition() { }
            @Override public void attach(StickerStore.Sticker sticker) { }
            @Override public void library() { }
            @Override public void previousKeyboard() { }
            @Override public void hide() { }
            @Override public void macro(MacroStore.Slot slot) { }
            @Override public void cursor(CursorNavigator.Direction direction) { }
            @Override public void clipboardOpened() { }
            @Override public void clipboardPaste(ClipboardStore.Entry entry) { }
            @Override public void clipboardDelete(ClipboardStore.Entry entry) { }
            @Override public void settings() { }
            @Override public void clipboardSetPinned(java.util.Map<String,Boolean> changes) { }
            @Override public void clipboardClearUnpinned() { }
            @Override public void editSelection(int action) { }
            @Override public void textMacro(String text) { typed.append(text); }
        });
        activity.setContentView(panel);
        panel.configure(false, false, "↵");
        layout(panel);
        return panel;
    }
    private void layout(View panel) {
        panel.measure(View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
        panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
    }
    private View find(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View result = find(group.getChildAt(i), text); if (result != null) return result;
        }
        return null;
    }
    private Rect bounds(ViewGroup panel, View key) {
        assertNotNull(key);
        Rect result = new Rect(0, 0, key.getWidth(), key.getHeight());
        panel.offsetDescendantRectToMyCoords(key, result);
        return result;
    }
    private void event(View target, int action, int[] ids, float[] x, float[] y) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] coordinates = new MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            properties[i] = new MotionEvent.PointerProperties(); properties[i].id = ids[i];
            properties[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coordinates[i] = new MotionEvent.PointerCoords(); coordinates[i].x = x[i]; coordinates[i].y = y[i];
            coordinates[i].pressure = 1; coordinates[i].size = 1;
        }
        MotionEvent event = MotionEvent.obtain(1, time++, action, ids.length, properties, coordinates,
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        target.dispatchTouchEvent(event); event.recycle();
    }
    private void overlap(KeyboardPanel panel, Rect first, Rect second, boolean secondUpFirst) {
        float ax = first.exactCenterX(), ay = first.exactCenterY(), bx = second.exactCenterX(), by = second.exactCenterY();
        event(panel, MotionEvent.ACTION_DOWN, new int[]{7}, new float[]{ax}, new float[]{ay});
        event(panel, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, bx}, new float[]{ay, by});
        event(panel, MotionEvent.ACTION_POINTER_UP | ((secondUpFirst ? 1 : 0) << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, bx}, new float[]{ay, by});
        event(panel, MotionEvent.ACTION_UP, new int[]{secondUpFirst ? 7 : 19},
                new float[]{secondUpFirst ? ax : bx}, new float[]{secondUpFirst ? ay : by});
    }

    private Rect gutter(KeyboardPanel panel, String text, boolean left) {
        View key = find(panel, text); Rect cell = bounds(panel, key);
        Rect row = bounds(panel, (View) key.getParent());
        return new Rect(left ? row.left : cell.right, cell.top, left ? cell.left : row.right, cell.bottom);
    }
    private void tap(KeyboardPanel panel, Rect target) {
        event(panel, MotionEvent.ACTION_DOWN, new int[]{3}, new float[]{target.exactCenterX()}, new float[]{target.exactCenterY()});
        event(panel, MotionEvent.ACTION_UP, new int[]{3}, new float[]{target.exactCenterX()}, new float[]{target.exactCenterY()});
    }
    @Test public void middleRowBlankEdgesTypeTheirAdjacentLetters() {
        KeyboardPanel panel = panel();
        tap(panel, gutter(panel, "ㅁ", true)); tap(panel, gutter(panel, "ㅣ", false));
        assertEquals("ㅁㅣ", typed.toString());
    }
    @Test public void fastTwoThumbTypingInBothGuttersKeepsPressOrder() {
        KeyboardPanel panel = panel(); StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            overlap(panel, gutter(panel, "ㅁ", true), gutter(panel, "ㅣ", false), i % 2 == 0);
            expected.append("ㅁㅣ");
        }
        assertEquals(expected.toString(), typed.toString());
    }
    @Test public void keyAndItsGutterCanBePressedByTwoFingersInEitherOrder() {
        KeyboardPanel panel = panel(); Rect key = bounds(panel, find(panel, "ㅁ")), edge = gutter(panel, "ㅁ", true);
        overlap(panel, key, edge, true); overlap(panel, edge, key, false);
        assertEquals("ㅁㅁㅁㅁ", typed.toString());
    }
    @Test public void driftingBetweenGutterAndKeyDoesNotDropOrDuplicateATap() {
        KeyboardPanel panel = panel(); Rect key = bounds(panel, find(panel, "ㅣ")), edge = gutter(panel, "ㅣ", false);
        for (boolean startsAtEdge : new boolean[]{true, false}) {
            Rect start = startsAtEdge ? edge : key, end = startsAtEdge ? key : edge;
            event(panel, MotionEvent.ACTION_DOWN, new int[]{3}, new float[]{start.exactCenterX()}, new float[]{start.exactCenterY()});
            event(panel, MotionEvent.ACTION_MOVE, new int[]{3}, new float[]{end.exactCenterX()}, new float[]{end.exactCenterY()});
            event(panel, MotionEvent.ACTION_UP, new int[]{3}, new float[]{end.exactCenterX()}, new float[]{end.exactCenterY()});
        }
        assertEquals("ㅣㅣ", typed.toString());
    }
    @Test public void cancelledGutterTouchOrVerticalEscapeDoesNotType() {
        KeyboardPanel panel = panel(); Rect edge = gutter(panel, "ㅁ", true);
        event(panel, MotionEvent.ACTION_DOWN, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.exactCenterY()});
        event(panel, MotionEvent.ACTION_CANCEL, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.exactCenterY()});
        event(panel, MotionEvent.ACTION_DOWN, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.exactCenterY()});
        event(panel, MotionEvent.ACTION_MOVE, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.top - edge.height()});
        event(panel, MotionEvent.ACTION_UP, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.top - edge.height()});
        assertEquals("", typed.toString()); assertEquals(0, sends);
    }
    @Test public void englishMiddleRowGuttersUseCurrentLetters() {
        KeyboardPanel panel = panel(); panel.setKoreanLanguage(false); layout(panel);
        tap(panel, gutter(panel, "a", true)); tap(panel, gutter(panel, "l", false));
        assertEquals("al", typed.toString());
    }
    @Test public void blankEdgesKeepTheExistingVisibleKeyGeometry() {
        KeyboardPanel panel = panel(); Rect first = bounds(panel, find(panel, "ㅁ")), last = bounds(panel, find(panel, "ㅣ"));
        Rect row = bounds(panel, (View) find(panel, "ㅁ").getParent());
        float unit = row.width() / 10f;
        assertEquals(unit / 2f, first.left - row.left, 1); assertEquals(unit / 2f, row.right - last.right, 1);
        assertEquals(unit, first.width(), 1); assertEquals(unit, last.width(), 1);
    }
    @Test public void gutterHitsReachBothEndsOfThePreviouslyBlankArea() {
        KeyboardPanel panel = panel(); Rect left = gutter(panel, "ㅁ", true), right = gutter(panel, "ㅣ", false);
        for (Rect edge : new Rect[]{left, right}) {
            tap(panel, new Rect(edge.left, edge.top, edge.left + 1, edge.bottom));
            tap(panel, new Rect(edge.right - 1, edge.top, edge.right, edge.bottom));
        }
        assertEquals("ㅁㅁㅣㅣ", typed.toString());
    }
    @Test public void gutterTypingInSearchStaysLocalToTheQuery() {
        KeyboardPanel panel = panel();
        description(panel, "이모티콘").performClick(); description(panel, "이모티콘 검색").performClick(); layout(panel);
        tap(panel, gutter(panel, "ㅁ", true)); tap(panel, gutter(panel, "ㅣ", false));
        assertEquals("미", ((TextView) description(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("", typed.toString()); assertEquals(0, sends);
        panel.closeSearch();
    }
    @Test @Config(sdk = 28, qualifiers = "w731dp-h330dp-land-xxhdpi")
    public void landscapeGuttersWorkWithAndWithoutSplitTyping() {
        for (boolean split : new boolean[]{false, true}) {
            new KeyboardPreferences(RuntimeEnvironment.getApplication()).setEnabled(KeyboardPreferences.Toggle.LANDSCAPE_SPLIT, split);
            KeyboardPanel panel = panel();
            panel.measure(View.MeasureSpec.makeMeasureSpec(2192, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(990, View.MeasureSpec.AT_MOST));
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            tap(panel, gutter(panel, "ㅁ", true)); tap(panel, gutter(panel, "ㅣ", false));
        }
        assertEquals("ㅁㅣㅁㅣ", typed.toString());
    }
    private View description(View view, String label) {
        if (label.equals(view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = description(group.getChildAt(i), label); if (found != null) return found;
        }
        return null;
    }
    @Test public void gutterHoldKeepsTheOriginalFingerCoordinatesAndDoesNotTypeATap() {
        KeyboardPanel panel = panel(); HoldKey key = (HoldKey) find(panel, "ㅁ"); Rect edge = gutter(panel, "ㅁ", true);
        java.util.List<Float> point = new java.util.ArrayList<>(); java.util.List<Boolean> ends = new java.util.ArrayList<>();
        key.setDragHold(new HoldKey.DragHold() {
            public void start(float x, float y) { point.add(x); point.add(y); }
            public void move(float x, float y) { }
            public void end(boolean cancelled) { ends.add(cancelled); }
        });
        event(panel, MotionEvent.ACTION_DOWN, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.exactCenterY()});
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertEquals(2, point.size()); assertEquals(edge.exactCenterX(), point.get(0), 0.01f);
        assertEquals(edge.exactCenterY(), point.get(1), 0.01f);
        event(panel, MotionEvent.ACTION_UP, new int[]{3}, new float[]{edge.exactCenterX()}, new float[]{edge.exactCenterY()});
        assertEquals(java.util.List.of(false), ends); assertEquals("", typed.toString());
    }

    @Test public void twoThumbsAcrossDifferentRowsKeepBothLettersInPressOrder() {
        KeyboardPanel panel = panel();
        overlap(panel, bounds(panel, find(panel, "ㅂ")), bounds(panel, find(panel, "ㅁ")), true);
        assertEquals("ㅂㅁ", typed.toString());
    }
    @Test public void rapidOverlappingTypingDoesNotDropOrDuplicateKeys() {
        KeyboardPanel panel = panel();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 80; i++) {
            overlap(panel, bounds(panel, find(panel, "ㅂ")), bounds(panel, find(panel, "ㅁ")), i % 2 == 0);
            expected.append("ㅂㅁ");
        }
        assertEquals(expected.toString(), typed.toString());
    }
    @Test public void overlappingTouchesOnTheSameKeyAreBothAccepted() {
        KeyboardPanel panel = panel(); Rect key = bounds(panel, find(panel, "ㅋ"));
        overlap(panel, key, key, true);
        assertEquals("ㅋㅋ", typed.toString());
    }
    @Test public void spaceBetweenTwoNumberKeysIsStillAnInputTarget() {
        KeyboardPanel panel = panel();
        Rect one = bounds(panel, find(panel, "1")), two = bounds(panel, find(panel, "2"));
        float x = (one.right + two.left) / 2f, y = one.exactCenterY();
        event(panel, MotionEvent.ACTION_DOWN, new int[]{0}, new float[]{x}, new float[]{y});
        event(panel, MotionEvent.ACTION_UP, new int[]{0}, new float[]{x}, new float[]{y});
        assertEquals(1, typed.length());
        assertTrue("1".contentEquals(typed) || "2".contentEquals(typed));
    }
    @Test public void smallReleaseDriftDoesNotDiscardTheKey() {
        HoldKey key = new HoldKey(RuntimeEnvironment.getApplication(), new GesturePopup(), KeyboardTheme.find("light"));
        key.layout(0, 0, 100, 60);
        int[] clicks = {0}; key.setOnClickListener(view -> clicks[0]++);
        event(key, MotionEvent.ACTION_DOWN, new int[]{0}, new float[]{98}, new float[]{30});
        event(key, MotionEvent.ACTION_UP, new int[]{0}, new float[]{103}, new float[]{30});
        assertEquals(1, clicks[0]);
    }
    @Test public void shiftAndLetterCanOverlapWithoutLosingOrLoweringTheLetter() {
        KeyboardPanel panel = panel();
        overlap(panel, bounds(panel, find(panel, "⇧")), bounds(panel, find(panel, "ㅂ")), false);
        assertEquals("ㅃ", typed.toString());
    }
    @Test public void keysHaveHapticFeedbackDisabled() {
        KeyboardPanel panel = panel();
        assertFalse(find(panel, "ㅂ").isHapticFeedbackEnabled());
        assertFalse(find(panel, "↵").isHapticFeedbackEnabled());
    }
    @Test public void aConsumedHeldFingerDoesNotBlockAnotherTapOnThatKey() {
        KeyboardPanel panel = panel();
        Rect a = bounds(panel, find(panel, "ㅂ")), b = bounds(panel, find(panel, "ㅁ"));
        float ax = a.exactCenterX(), ay = a.exactCenterY(), bx = b.exactCenterX(), by = b.exactCenterY();
        event(panel, MotionEvent.ACTION_DOWN, new int[]{7}, new float[]{ax}, new float[]{ay});
        event(panel, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, bx}, new float[]{ay, by});
        event(panel, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, bx}, new float[]{ay, by});
        event(panel, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, ax}, new float[]{ay, ay});
        event(panel, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{ax, ax}, new float[]{ay, ay});
        event(panel, MotionEvent.ACTION_UP, new int[]{7}, new float[]{ax}, new float[]{ay});
        assertEquals("ㅂㅁㅂ", typed.toString());
    }
    @Test public void languageChangeOverlappingTheNextLetterUsesTheNewLanguage() {
        KeyboardPanel panel = panel();
        overlap(panel, bounds(panel, find(panel, "한/영")), bounds(panel, find(panel, "ㅂ")), false);
        assertEquals("q", typed.toString());
    }
    @Test public void symbolChangeOverlappingTheNextKeyUsesTheNewSymbol() {
        KeyboardPanel panel = panel();
        overlap(panel, bounds(panel, find(panel, "!#1")), bounds(panel, find(panel, "ㅂ")), false);
        assertEquals("+", typed.toString());
    }
    @Test public void overlappingAnotherFingerDoesNotSendWhileEnterIsStillHeld() {
        KeyboardPanel panel = panel();
        Rect enter = bounds(panel, find(panel, "↵")), key = bounds(panel, find(panel, "ㅂ"));
        event(panel, MotionEvent.ACTION_DOWN, new int[]{7}, new float[]{enter.exactCenterX()}, new float[]{enter.exactCenterY()});
        event(panel, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, new float[]{enter.exactCenterX(), key.exactCenterX()},
                new float[]{enter.exactCenterY(), key.exactCenterY()});
        event(panel, MotionEvent.ACTION_CANCEL, new int[]{7, 19}, new float[]{enter.exactCenterX(), key.exactCenterX()},
                new float[]{enter.exactCenterY(), key.exactCenterY()});
        assertEquals(0, sends);
    }
}
