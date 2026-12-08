package app.conpocket;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import java.time.Duration;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-xxhdpi")
public class KeyboardFeatureTest {
    private final Recorder recorder = new Recorder();
    private KeyboardPanel panel() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        KeyboardPanel panel = new KeyboardPanel(activity, recorder);
        android.widget.FrameLayout host = new android.widget.FrameLayout(activity);
        host.addView(panel, new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
        activity.setContentView(host); panel.configure(false, false, "↵");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return panel;
    }
    private View find(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View result = find(group.getChildAt(i), text); if (result != null) return result;
        }
        return null;
    }
    private View control(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i=0;i<group.getChildCount();i++) {
            View found=control(group.getChildAt(i),description); if(found!=null)return found;
        }
        return null;
    }
    private Rect visibleKey(KeyboardPanel panel, String text) {
        View key = find(panel, text); assertNotNull(text, key);
        Rect rect = new Rect(0, 0, key.getWidth(), key.getHeight());
        panel.offsetDescendantRectToMyCoords(key, rect);
        Rect padding = new Rect(); key.getBackground().getPadding(padding);
        return new Rect(rect.left + padding.left, rect.top + padding.top,
                rect.right - padding.right, rect.bottom - padding.bottom);
    }
    @Test public void portraitGeometryMatchesSamsungReferenceAt1080Pixels() {
        KeyboardPanel panel = panel();
        assertEquals(882, panel.getHeight());
        Rect one = visibleKey(panel, "1"), first = visibleKey(panel, "ㅂ");
        assertEquals(23, one.left, 1); assertEquals(96, one.height(), 1);
        assertEquals(201.5, one.exactCenterY(), 1.5);
        assertEquals(341.5, first.exactCenterY(), 1.5); assertEquals(116, first.height(), 1);
        String[] third = {"ㅋ", "ㅌ", "ㅊ", "ㅍ", "ㅠ", "ㅜ", "ㅡ"};
        double[] centers = {224, 329.5, 434.5, 539.5, 644.5, 749.5, 855};
        for (int i = 0; i < third.length; i++) {
            Rect key = visibleKey(panel, third[i]);
            assertEquals(third[i], centers[i], key.exactCenterX(), 1.5);
            assertEquals(641.5, key.exactCenterY(), 1.5);
        }
        Rect comma = visibleKey(panel, ","), space = visibleKey(panel, "한국어   ␣"), period = visibleKey(panel, ".");
        assertEquals(316, comma.exactCenterX(), 1.5); assertEquals(585, space.exactCenterX(), 1.5);
        assertEquals(417, space.width(), 2); assertEquals(854.5, period.exactCenterX(), 1.5);
        assertEquals(791.5, space.exactCenterY(), 1.5);
        assertEquals(space.top, comma.top); assertEquals(space.top, period.top);
    }
    @Test public void longSpaceMovesCursorWithoutInsertingSpaceOrCharacters() {
        KeyboardPanel panel = panel();
        Rect space = visibleKey(panel, "한국어   ␣");
        float x = space.exactCenterX(), y = space.exactCenterY();
        touch(panel, MotionEvent.ACTION_DOWN, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        touch(panel, MotionEvent.ACTION_MOVE, x + 48, y);
        touch(panel, MotionEvent.ACTION_UP, x + 48, y);
        assertEquals("", recorder.text.toString());
        assertEquals(Arrays.asList(CursorNavigator.Direction.RIGHT, CursorNavigator.Direction.RIGHT), recorder.moves);
    }
    @Test public void clipboardHasEditCommandsAndPinningRequiresConfirmation() {
        KeyboardPanel panel = panel();
        panel.setClipboard(Arrays.asList(new ClipboardStore.Entry("text:a", "alpha", ""),
                new ClipboardStore.Entry("text:b", "beta", "", true)));
        control(panel, "클립보드").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        for (String label : new String[]{"전체선택", "복사", "잘라내기", "붙여넣기", "삭제", "고정"}) {
            assertNotNull(label, control(panel, label));
        }
        control(panel, "고정").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        ((View) find(panel, "alpha").getParent()).performClick();
        assertTrue(recorder.pins.isEmpty()); assertEquals("", recorder.text.toString());
        control(panel, "고정 확인").performClick();
        assertEquals(Boolean.TRUE, recorder.pins.get("text:a"));
        control(panel, "전체선택").performClick(); control(panel, "복사").performClick();
        control(panel, "잘라내기").performClick(); control(panel, "붙여넣기").performClick();
        assertEquals(Arrays.asList(android.R.id.selectAll, android.R.id.copy, android.R.id.cut, android.R.id.paste), recorder.edits);
    }
    private void touch(View target, int action, float x, float y) {
        int[] origin = new int[2]; target.getLocationOnScreen(origin);
        MotionEvent event = MotionEvent.obtain(0, 0, action, x + origin[0], y + origin[1], 0);
        event.offsetLocation(-origin[0], -origin[1]);
        target.dispatchTouchEvent(event); event.recycle();
    }
    private android.widget.GridView grid(View view) {
        if (view instanceof android.widget.GridView grid) return grid;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            android.widget.GridView found = grid(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
    @Test public void clipboardPinSelectionPreservesScrolledPosition() {
        KeyboardPanel panel = panel();
        List<ClipboardStore.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 24; i++) entries.add(new ClipboardStore.Entry("text:" + i, "entry " + i, ""));
        panel.setClipboard(entries); control(panel, "클립보드").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        grid(panel).setSelection(12);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int first = grid(panel).getFirstVisiblePosition(), top = grid(panel).getChildAt(0).getTop();
        assertTrue(first > 0);
        control(panel, "고정").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(first, grid(panel).getFirstVisiblePosition());
        assertEquals(top, grid(panel).getChildAt(0).getTop());
        grid(panel).getChildAt(0).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(first, grid(panel).getFirstVisiblePosition());
        assertEquals(top, grid(panel).getChildAt(0).getTop());
        control(panel, "고정 확인").performClick();
        assertEquals(Boolean.TRUE, recorder.pins.get("text:" + first));
    }
    @Test public void numberMacrosPersistForAllDigitsAndKeepFractions() {
        MacroStore store = new MacroStore(org.robolectric.RuntimeEnvironment.getApplication());
        for (char digit : "1234567890".toCharArray()) for (int i = 0; i < 3; i++) {
            store.saveNumber(digit, i, "slot" + i, "  " + digit + ":" + i + "\n끝  ");
        }
        MacroStore restored = new MacroStore(org.robolectric.RuntimeEnvironment.getApplication());
        for (char digit : "1234567890".toCharArray()) for (int i = 0; i < 3; i++) {
            assertEquals("  " + digit + ":" + i + "\n끝  ", restored.getNumber(digit, i).text);
        }
        assertTrue(Arrays.asList(KeyAlternates.forKey('1')).contains("½"));
        assertTrue(Arrays.asList(KeyAlternates.forKey('3')).contains("¾"));
    }
    @Test public void numberPopupIncludesSavedPhraseAndCommitsOnlyThatPhraseOnRelease() {
        MacroStore store = new MacroStore(org.robolectric.RuntimeEnvironment.getApplication());
        store.saveNumber('1', 0, "내 인사", "안녕하세요\n반갑습니다");
        KeyboardPanel panel = panel(); Rect key = visibleKey(panel, "1");
        touch(panel, MotionEvent.ACTION_DOWN, key.exactCenterX(), key.exactCenterY());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        android.widget.PopupWindow window = Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        assertNotNull(window);
        View phrase = find(window.getContentView(), "내 인사"); assertNotNull(phrase);
        assertNotNull(find(window.getContentView(), "½"));
        int[] point = new int[2], origin = new int[2]; phrase.getLocationOnScreen(point); panel.getLocationOnScreen(origin);
        touch(panel, MotionEvent.ACTION_UP, point[0] + phrase.getWidth() / 2f - origin[0],
                point[1] + phrase.getHeight() / 2f - origin[1]);
        assertEquals("안녕하세요\n반갑습니다", recorder.text.toString());
    }
    @Test public void punctuationPopupsIncludeSpaceAdjacentAlternatives() {
        for (char key : new char[]{',','.'}) {
            List<String> options = Arrays.asList(KeyAlternates.forKey(key));
            for (String symbol : Arrays.asList("?", "!", "@", "#", "'", ",")) assertTrue(options.contains(symbol));
            assertEquals(String.valueOf(key), options.get(KeyAlternates.initial(key, options.size())));
        }
    }
    static class Recorder implements KeyboardPanel.Listener {
        final StringBuilder text = new StringBuilder();
        final List<CursorNavigator.Direction> moves = new ArrayList<>();
        final List<Integer> edits = new ArrayList<>();
        final Map<String,Boolean> pins = new HashMap<>();
        public void input(char key, boolean korean) { text.append(key); }
        public void backspace() { } public void enter() { } public void finishComposition() { }
        public void attach(StickerStore.Sticker sticker) { } public void library() { }
        public void previousKeyboard() { } public void hide() { } public void macro(MacroStore.Slot slot) { }
        public void cursor(CursorNavigator.Direction direction) { moves.add(direction); }
        public void clipboardOpened() { } public void clipboardPaste(ClipboardStore.Entry entry) { text.append(entry.text); }
        public void clipboardDelete(ClipboardStore.Entry entry) { } public void settings() { }
        public void clipboardSetPinned(Map<String,Boolean> changes) { pins.putAll(changes); }
        public void clipboardClearUnpinned() { }
        public void editSelection(int action) { edits.add(action); }
        public void textMacro(String value) { text.append(value); }
    }
}
