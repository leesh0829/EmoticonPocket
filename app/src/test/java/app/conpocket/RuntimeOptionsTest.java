package app.conpocket;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-port-xxhdpi")
public class RuntimeOptionsTest {
    private KeyboardPanel panel() { return panel(new KeyboardFeatureTest.Recorder()); }
    private KeyboardPanel panel(KeyboardFeatureTest.Recorder recorder) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        KeyboardPanel panel = new KeyboardPanel(activity, recorder);
        activity.setContentView(panel); panel.configure(false, false, "↵");
        measure(panel, 1080, 2193); return panel;
    }
    private void measure(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }
    private View control(View view, String description) {
        if (description.equals(view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = control(group.getChildAt(i), description); if (found != null) return found;
        }
        return null;
    }
    private View text(View view, String value) {
        if (view instanceof TextView label && value.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = text(group.getChildAt(i), value); if (found != null) return found;
        }
        return null;
    }
    @Test public void toolbarHasRequestedDestinationAndCursorOrder() {
        KeyboardPanel panel = panel(); ViewGroup toolbar = (ViewGroup) panel.getChildAt(0);
        List<String> descriptions = new ArrayList<>();
        for (int i = 0; i < toolbar.getChildCount(); i++) descriptions.add(String.valueOf(toolbar.getChildAt(i).getContentDescription()));
        assertEquals(Arrays.asList("위: 줄 처음 또는 윗줄", "아래: 줄 끝 또는 아랫줄", "클립보드", "이모티콘", "커서 왼쪽 한 칸", "커서 오른쪽 한 칸"), descriptions);
    }
    @Test public void alternateTabsKeepReturnDestinationAndHideCurrentDestination() {
        KeyboardPanel panel = panel(); control(panel, "클립보드").performClick();
        assertNull(control(panel, "클립보드")); assertNotNull(control(panel, "문자 입력"));
        control(panel, "이모티콘").performClick();
        assertNull(control(panel, "이모티콘")); assertNotNull(control(panel, "문자 입력"));
        control(panel, "문자 입력").performClick(); assertNotNull(text(panel, "ㅂ"));
    }
    @Test public void runtimeReadsVisibilityPreferencesAndKeepsLetterRowHeight() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.NUMBER_ROW, false);
        preferences.setEnabled(KeyboardPreferences.Toggle.CURSOR_KEYS, false);
        preferences.setEnabled(KeyboardPreferences.Toggle.CLIPBOARD_TAB, false);
        KeyboardPanel panel = panel();
        assertNull(text(panel, "1")); assertNull(control(panel, "클립보드"));
        assertNull(control(panel, "커서 왼쪽 한 칸"));
        assertEquals(150, text(panel, "ㅂ").getHeight()); assertEquals(752, panel.getHeight());
        control(panel, "이모티콘").performClick(); assertNotNull(control(panel, "문자 입력"));
    }
    @Test public void heightPercentageHasStableParentConstrainedMeasurement() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setHeightPercent(false, 130);
        KeyboardPanel panel = panel(); assertTrue(panel.getHeight() > 1100);
        measure(panel, 1080, 900); int height = panel.getHeight();
        assertTrue(height <= 900); assertTrue(height >= 890);
        measure(panel, 1080, height); assertEquals(height, panel.getHeight());
    }
    @Test public void danmoeumUsesEngineRouteAndDubeolKeepsLegacyRoute() {
        final List<String> tokens = new ArrayList<>();
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder() {
            public void koreanKey(String token) { tokens.add(token); }
        };
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setLayout(false, KoreanLayout.Type.DANMOEUM);
        KeyboardPanel panel = new KeyboardPanel(RuntimeEnvironment.getApplication(), recorder);
        panel.configure(false, false, "↵"); text(panel, "ㅂ").performClick();
        assertNull("Samsung 단모음 uses double tapping instead of Shift", control(panel, "시프트"));
        assertEquals(Arrays.asList("ㅂ"), tokens); assertEquals("", recorder.text.toString());
        preferences.setLayout(false, KoreanLayout.Type.DUBEOL); panel.configure(false, false, "↵");
        text(panel, "ㅂ").performClick(); assertEquals("ㅂ", recorder.text.toString());
    }
    @Test public void landscapeSplitControlsCannotWriteToExternalEditorDuringSearch() {
        RuntimeEnvironment.setQualifiers("w731dp-h330dp-land-xxhdpi");
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.LANDSCAPE_SPLIT, true);
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder();
        KeyboardPanel panel = new KeyboardPanel(RuntimeEnvironment.getApplication(), recorder);
        panel.configure(false, false, "↵"); measure(panel, 2192, 990);
        assertNotNull(control(panel, "분할 전체선택"));
        control(panel, "분할 전체선택").performClick(); assertEquals(Arrays.asList(android.R.id.selectAll), recorder.edits);
        control(panel, "이모티콘").performClick(); assertNull(control(panel, "분할 전체선택"));
        control(panel, "이모티콘 검색").performClick();
        for (String name : new String[]{"분할 전체선택", "분할 복사", "분할 잘라내기", "분할 붙여넣기", "분할 커서 왼쪽"}) control(panel, name).performClick();
        assertEquals(1, recorder.edits.size()); assertTrue(recorder.moves.isEmpty()); assertEquals("", recorder.text.toString());
    }

    private void touch(View view, int action, float x, float y) {
        int[] origin = new int[2]; view.getLocationOnScreen(origin);
        android.view.MotionEvent event = android.view.MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), action, x + origin[0], y + origin[1], 0);
        event.offsetLocation(-origin[0], -origin[1]); view.dispatchTouchEvent(event); event.recycle();
    }
    @Test public void pressPopupIsPassiveAndLongHoldReplacesItWithoutCommitting() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.KEY_POPUP, true);
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder();
        KeyboardPanel panel = panel(recorder); View key = text(panel, "ㅂ");
        touch(key, android.view.MotionEvent.ACTION_DOWN, key.getWidth()/2f, key.getHeight()/2f);
        android.widget.PopupWindow preview = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        assertNotNull(preview); assertTrue(preview.isShowing()); assertFalse(preview.isFocusable()); assertFalse(preview.isTouchable());
        assertEquals("", recorder.text.toString());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        android.widget.PopupWindow choices = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        assertFalse(preview.isShowing()); assertNotSame(preview, choices); assertTrue(choices.isShowing());
        touch(key, android.view.MotionEvent.ACTION_CANCEL, 0, 0);
        assertFalse(choices.isShowing()); assertEquals("", recorder.text.toString());
    }
    @Test public void timeShortcutReadsPatternOnlyOnFinalReleaseWithPopupPreferenceOff() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.KEY_POPUP, false); preferences.setTimePattern("'before'");
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder();
        KeyboardPanel panel = panel(recorder); View key = text(panel, ",");
        touch(key, android.view.MotionEvent.ACTION_DOWN, key.getWidth()/2f, key.getHeight()/2f);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        android.widget.PopupWindow window = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        assertNotNull(window); assertNotNull(text(window.getContentView(), ".com")); assertNotNull(text(window.getContentView(), "현재날짜"));
        View time = text(window.getContentView(), "현재시각"); assertNotNull(time); assertEquals("", recorder.text.toString());
        preferences.setTimePattern("'after'");
        int[] target = new int[2], source = new int[2]; time.getLocationOnScreen(target); key.getLocationOnScreen(source);
        touch(key, android.view.MotionEvent.ACTION_UP, target[0]+time.getWidth()/2f-source[0], target[1]+time.getHeight()/2f-source[1]);
        assertEquals("after", recorder.text.toString());
    }

    @Test public void compactSearchUsesItsOwnEngineAndClearResetsMultiTapCycle() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setLayout(false, KoreanLayout.Type.CHEONJIIN);
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder();
        KeyboardPanel panel = panel(recorder);
        control(panel, "이모티콘").performClick(); control(panel, "이모티콘 검색").performClick();
        text(panel, "ㄱㅋ").performClick(); text(panel, "ㅣ").performClick(); text(panel, "ㆍ").performClick();
        assertEquals("가", ((TextView)control(panel, "이모티콘 검색어")).getText().toString());
        text(panel, ",").performClick(); text(panel, "ㄱㅋ").performClick();
        assertEquals("가,ㄱ", ((TextView)control(panel, "이모티콘 검색어")).getText().toString());
        control(panel, "검색어 지우기").performClick(); text(panel, "ㄱㅋ").performClick();
        assertEquals("ㄱ", ((TextView)control(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("", recorder.text.toString());
    }

    @Test public void compactEnterOverlapDoesNotSendAndLongHoldStillSelectsMacro() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setLayout(false, KoreanLayout.Type.CHEONJIIN);
        new MacroStore(RuntimeEnvironment.getApplication()).save(0, "compact phrase", "선택한 문구", "");
        int[] enters = {0};
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder() {
            @Override public void enter() { enters[0]++; }
            @Override public void macro(MacroStore.Slot slot) { text.append(slot.text); }
        };
        KeyboardPanel panel = panel(recorder);
        View enter = control(panel, "↵, 길게 누르면 매크로 12칸"), letter = text(panel, "ㄱㅋ");
        touch(enter, android.view.MotionEvent.ACTION_DOWN, enter.getWidth()/2f, enter.getHeight()/2f);
        touch(letter, android.view.MotionEvent.ACTION_DOWN, letter.getWidth()/2f, letter.getHeight()/2f);
        assertEquals("A second key DOWN must not send the pending compact Enter", 0, enters[0]);
        touch(letter, android.view.MotionEvent.ACTION_UP, letter.getWidth()/2f, letter.getHeight()/2f);
        touch(enter, android.view.MotionEvent.ACTION_UP, enter.getWidth()/2f, enter.getHeight()/2f);
        assertEquals("The superseded Enter gesture stays cancelled", 0, enters[0]);
        touch(enter, android.view.MotionEvent.ACTION_DOWN, enter.getWidth()/2f, enter.getHeight()/2f);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        android.widget.PopupWindow window = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        View phrase = text(window.getContentView(), "1 · compact phrase"); assertNotNull(phrase);
        assertEquals(0, enters[0]); assertEquals("", recorder.text.toString());
        int[] target = new int[2], source = new int[2]; phrase.getLocationOnScreen(target); enter.getLocationOnScreen(source);
        touch(enter, android.view.MotionEvent.ACTION_UP, target[0]+phrase.getWidth()/2f-source[0], target[1]+phrase.getHeight()/2f-source[1]);
        assertEquals("선택한 문구", recorder.text.toString()); assertEquals(0, enters[0]);
    }

    private android.graphics.Rect keyBounds(KeyboardPanel panel, View key) {
        assertNotNull(key);
        android.graphics.Rect bounds = new android.graphics.Rect(0, 0, key.getWidth(), key.getHeight());
        panel.offsetDescendantRectToMyCoords(key, bounds); return bounds;
    }
    private void panelPointers(KeyboardPanel panel, int action, int[] ids, android.graphics.Rect... keys) {
        android.view.MotionEvent.PointerProperties[] properties = new android.view.MotionEvent.PointerProperties[ids.length];
        android.view.MotionEvent.PointerCoords[] coordinates = new android.view.MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            properties[i] = new android.view.MotionEvent.PointerProperties(); properties[i].id = ids[i];
            properties[i].toolType = android.view.MotionEvent.TOOL_TYPE_FINGER;
            coordinates[i] = new android.view.MotionEvent.PointerCoords();
            coordinates[i].x = keys[i].exactCenterX(); coordinates[i].y = keys[i].exactCenterY();
            coordinates[i].pressure = 1; coordinates[i].size = 1;
        }
        android.view.MotionEvent event = android.view.MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), action,
                ids.length, properties, coordinates, 0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        panel.dispatchTouchEvent(event); event.recycle();
    }
    private void panelTap(KeyboardPanel panel, String value) {
        android.graphics.Rect key = keyBounds(panel, text(panel, value));
        panelPointers(panel, android.view.MotionEvent.ACTION_DOWN, new int[]{7}, key);
        panelPointers(panel, android.view.MotionEvent.ACTION_UP, new int[]{7}, key);
    }
    private void compactModeOverlap(String modeText, String freshText) {
        new KeyboardPreferences(RuntimeEnvironment.getApplication()).setLayout(false, KoreanLayout.Type.CHEONJIIN);
        List<String> tokens = new ArrayList<>(); int[] enters = {0};
        KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder() {
            @Override public void koreanKey(String token) { tokens.add(token); }
            @Override public void enter() { enters[0]++; }
        };
        KeyboardPanel panel = panel(recorder);
        android.graphics.Rect mode = keyBounds(panel, text(panel, modeText));
        android.graphics.Rect letter = keyBounds(panel, text(panel, "ㄱㅋ"));
        android.graphics.Rect enter = keyBounds(panel, control(panel, "↵, 길게 누르면 매크로 12칸"));
        panelPointers(panel, android.view.MotionEvent.ACTION_DOWN, new int[]{7}, mode);
        panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_DOWN | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, mode, letter);
        assertNotNull("The real panel defers compact geometry while fingers remain", text(panel, "ㄱㅋ"));
        panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_UP | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, mode, letter);
        assertTrue("Stale compact letters cannot type after the mode transition", tokens.isEmpty());
        panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_DOWN | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, mode, enter);
        panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_UP | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                new int[]{7, 19}, mode, enter);
        panelPointers(panel, android.view.MotionEvent.ACTION_UP, new int[]{7}, mode);
        assertEquals("Stale compact Enter must not send", 0, enters[0]);
        assertEquals("", recorder.text.toString()); assertTrue(tokens.isEmpty());
        measure(panel, 1080, 2193); panelTap(panel, freshText);
        assertEquals("A fresh key works after every pointer is released", freshText, recorder.text.toString());
    }
    @Test public void compactLanguageTransitionRejectsStaleOverlappingKeysThenTypesEnglish() {
        compactModeOverlap("한/영", "q");
    }
    @Test public void compactSymbolsTransitionRejectsStaleOverlappingKeysThenTypesSymbol() {
        compactModeOverlap("?123", "+");
    }
    @Test public void compactLettersPressedBeforeModeSwitchKeepTheirOriginalInput() {
        for (String modeText : new String[]{"한/영", "?123"}) {
            new KeyboardPreferences(RuntimeEnvironment.getApplication()).setLayout(false, KoreanLayout.Type.CHEONJIIN);
            List<String> tokens = new ArrayList<>();
            KeyboardPanel panel = panel(new KeyboardFeatureTest.Recorder() {
                @Override public void koreanKey(String token) { tokens.add(token); }
            });
            android.graphics.Rect letter = keyBounds(panel, text(panel, "ㄱㅋ"));
            android.graphics.Rect mode = keyBounds(panel, text(panel, modeText));
            panelPointers(panel, android.view.MotionEvent.ACTION_DOWN, new int[]{7}, letter);
            panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_DOWN | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    new int[]{7, 19}, letter, mode);
            assertEquals(Arrays.asList("ㄱㅋ"), tokens);
            panelPointers(panel, android.view.MotionEvent.ACTION_POINTER_UP | (1 << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    new int[]{7, 19}, letter, mode);
            panelPointers(panel, android.view.MotionEvent.ACTION_UP, new int[]{7}, letter);
            assertEquals(Arrays.asList("ㄱㅋ"), tokens);
        }
    }

}
