package app.conpocket;

import android.app.Activity;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-port-xxhdpi")
public class SearchImeInsetsTest {
    private StickerKeyboard service;
    private Activity activity;
    private KeyboardPanel panel;
    private FrameLayout root;
    private EditText editor;
    private EditorInfo info;
    private int width = 1080, height = 2193;

    private void setup() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        root = new FrameLayout(activity);
        editor = new EditText(activity); editor.setInputType(InputType.TYPE_CLASS_TEXT);
        editor.setText("초안"); editor.setSelection(editor.length());
        root.addView(editor, new FrameLayout.LayoutParams(-1, -1)); activity.setContentView(root); editor.requestFocus();
        service = Robolectric.buildService(StickerKeyboard.class).create().get();
        info = new EditorInfo(); info.inputType = InputType.TYPE_CLASS_TEXT; info.imeOptions = EditorInfo.IME_ACTION_SEND;
        info.initialSelStart = info.initialSelEnd = editor.length(); info.contentMimeTypes = new String[]{"image/png"};
        ReflectionHelpers.setField(service, "mStartedInputConnection", editor.onCreateInputConnection(new EditorInfo()));
        ReflectionHelpers.setField(service, "mInputEditorInfo", info); service.onStartInput(info, false);
        root.addView(service.onCreateInputView(), new FrameLayout.LayoutParams(-1, -1));
        panel = ReflectionHelpers.getField(service, "panel"); service.onStartInputView(info, false);
        measure(); click("이모티콘"); measure();
        assertTrue(panel.isShown()); assertTrue(editor.hasFocus());
    }
    private void measure() {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }
    private InputMethodService.Insets insets() {
        InputMethodService.Insets value = new InputMethodService.Insets(); service.onComputeInsets(value); return value;
    }
    private void click(String label) { View view = find(panel, label); assertNotNull(label, view); view.performClick(); }
    private View find(View view, String value) {
        if (value.equals(view.getContentDescription()) || view instanceof TextView label && value.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), value); if (found != null) return found;
        }
        return null;
    }
    @After public void close() {
        if (service != null) service.onDestroy();
        if (activity != null) activity.finish();
    }

    @Test public void expandedSearchDoesNotCollapseTheResizedChatOrChangeItsDraft() {
        setup(); InputMethodService.Insets before = insets(); assertTrue(before.contentTopInsets > 0);
        click("이모티콘 검색"); measure(); assertEquals(height, panel.getHeight());
        InputMethodService.Insets expanded = insets();
        assertEquals("Only the ordinary keyboard footprint should resize the host", before.contentTopInsets, expanded.contentTopInsets);
        assertEquals(before.visibleTopInsets, expanded.visibleTopInsets);
        editor.setLayoutParams(new FrameLayout.LayoutParams(-1, expanded.contentTopInsets)); measure();
        assertTrue(editor.getHeight() > 0); assertTrue(editor.hasFocus());
        click("ㄱ"); click("ㅏ");
        assertEquals("가", ((TextView)find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("초안", editor.getText().toString());
    }

    @Test public void expandedSearchIsTouchableAboveTheOrdinaryKeyboardFootprint() {
        setup(); click("이모티콘 검색"); measure(); InputMethodService.Insets expanded = insets();
        assertTrue("The host must retain a nonzero visible frame", expanded.visibleTopInsets > 0);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION, expanded.touchableInsets);
        View query = find(panel, "이모티콘 검색어"); int[] origin = new int[2]; query.getLocationInWindow(origin);
        assertTrue(expanded.touchableRegion.contains(origin[0] + query.getWidth() / 2, origin[1] + query.getHeight() / 2));
        assertTrue(expanded.touchableRegion.contains(width / 2, panel.getBottom() - 1));
    }

    @Test public void closingSearchCannotTemporarilyReserveTheWholeScreenBeforeRelayout() {
        setup(); int collapsedTop = insets().contentTopInsets;
        click("이모티콘 검색"); measure(); assertTrue(panel.closeSearch());
        assertEquals(collapsedTop, insets().contentTopInsets);
        measure(); InputMethodService.Insets closed = insets(); assertEquals(collapsedTop, closed.contentTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_VISIBLE, closed.touchableInsets);
        assertTrue(closed.touchableRegion.isEmpty());
    }

    @Test public void rotationRecomputesTheCollapsedFootprintWhileSearchStaysExpanded() {
        setup(); click("이모티콘 검색"); measure();
        RuntimeEnvironment.setQualifiers("w731dp-h330dp-land-xxhdpi"); width = 2192; height = 990; measure();
        InputMethodService.Insets expanded = insets();
        assertTrue(expanded.contentTopInsets > 0); assertTrue(expanded.contentTopInsets < height);
        assertTrue(panel.hasLocalSearch()); assertTrue(panel.closeSearch()); measure();
        assertEquals(insets().contentTopInsets, expanded.contentTopInsets);
    }

    @Test public void numberRowOffAndCustomKeyHeightDoNotChangeTheHostFootprintOnSearch() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.NUMBER_ROW, false);
        preferences.setHeightPercent(false, 130);
        setup(); int before = insets().contentTopInsets;
        click("이모티콘 검색"); measure();
        assertEquals(before, insets().contentTopInsets); assertTrue(before > 0);
        assertTrue(panel.closeSearch()); measure(); assertEquals(before, insets().contentTopInsets);
    }

    @Test @Config(qualifiers = "w1600dp-h1000dp-land-mdpi")
    public void wideSplitSearchUsesTheCollapsedStickerWidthForItsHostFootprint() {
        KeyboardPreferences preferences = new KeyboardPreferences(RuntimeEnvironment.getApplication());
        preferences.setEnabled(KeyboardPreferences.Toggle.LANDSCAPE_SPLIT, true);
        width = 1600; height = 1000; setup(); int before = insets().contentTopInsets;
        click("이모티콘 검색"); measure();
        assertEquals(before, insets().contentTopInsets); assertTrue(before > 0);
        assertTrue(panel.closeSearch()); measure(); assertEquals(before, insets().contentTopInsets);
    }

    @Test public void constrainedHostUsesWindowCoordinatesAndLeavesUncoveredAppAreaUntouchable() {
        setup(); View host = (View) panel.getParent();
        host.setLayoutParams(new FrameLayout.LayoutParams(-1, 1000, android.view.Gravity.BOTTOM));
        measure(); int before = insets().contentTopInsets;
        click("이모티콘 검색"); measure(); InputMethodService.Insets expanded = insets();
        assertEquals(1000, panel.getHeight()); assertEquals(before, expanded.contentTopInsets);
        int[] location = new int[2]; panel.getLocationInWindow(location); assertTrue(location[1] > 0);
        assertTrue(expanded.touchableRegion.contains(width / 2, location[1] + 1));
        assertFalse(expanded.touchableRegion.contains(width / 2, location[1] - 1));
        assertTrue(panel.closeSearch()); measure(); assertEquals(before, insets().contentTopInsets);
    }

    @Test public void sameEditorRestartPreservesTheLocalQueryAndSearchKeyboard() {
        setup(); click("이모티콘 검색"); measure(); click("ㄱ"); click("ㅏ");
        service.onStartInput(info, true); service.onStartInputView(info, true); measure();
        assertTrue("A same-editor restart must not close local search", panel.hasLocalSearch());
        assertEquals("가", ((TextView)find(panel, "이모티콘 검색어")).getText().toString());
        click("ㄴ"); click("ㅏ"); assertEquals("가나", ((TextView)find(panel, "이모티콘 검색어")).getText().toString());
        assertEquals("초안", editor.getText().toString());
    }

    @Test public void newEditorOrPasswordRestartStillClearsLocalSearch() {
        setup(); click("이모티콘 검색"); measure(); service.onStartInputView(info, false); measure();
        assertFalse(panel.hasLocalSearch()); click("이모티콘"); click("이모티콘 검색"); measure();
        EditorInfo password = new EditorInfo(); password.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        service.onStartInputView(password, true); measure();
        assertFalse(panel.hasLocalSearch()); assertNull(find(panel, "이모티콘 검색어"));
    }
}
