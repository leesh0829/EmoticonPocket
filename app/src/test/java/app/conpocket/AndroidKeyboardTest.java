package app.conpocket;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AndroidKeyboardTest {
    @Test public void legacyImeHostFillsDragAreaAndKeepsKeyboardBottomAligned() {
        android.widget.TextView keyboard = new android.widget.TextView(RuntimeEnvironment.getApplication());
        keyboard.setHeight(200);
        ImeGestureHost host = new ImeGestureHost(RuntimeEnvironment.getApplication(), keyboard);
        host.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST));
        host.layout(0, 0, host.getMeasuredWidth(), host.getMeasuredHeight());
        assertEquals(800, host.getMeasuredHeight());
        assertEquals(600, keyboard.getTop()); assertEquals(800, keyboard.getBottom());
    }
    @Test public void nativePopupUsesFinalCellAndDoesNotInsertWhileMoving() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        FrameLayout root = new FrameLayout(activity);
        View anchor = new View(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(80, 60);
        params.leftMargin = 150; params.topMargin = 600;
        root.addView(anchor, params); activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        java.util.List<String> inserted = new java.util.ArrayList<>();
        java.util.List<GesturePopup.Choice> choices = java.util.List.of(
                new GesturePopup.Choice("a", () -> inserted.add("a")),
                new GesturePopup.Choice("A", () -> inserted.add("A")));
        GesturePopup popup = new GesturePopup();
        assertTrue(popup.show(anchor, new GesturePopup.Options(choices, 2, 0, false), KeyboardTheme.find("sky")));
        android.widget.PopupWindow window = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        View content = window.getContentView();
        // Complete WindowManager's scheduled attach/layout before using screen coordinates.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View decor = content.getRootView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(window.getHeight(), View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, window.getWidth(), window.getHeight());
        assertTrue(content.isAttachedToWindow());
        content.measure(View.MeasureSpec.makeMeasureSpec(window.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(window.getHeight(), View.MeasureSpec.EXACTLY));
        content.layout(0, 0, window.getWidth(), window.getHeight());
        View low = findText(content, "a"), high = findText(content, "A");
        assertNotNull(low); assertNotNull(high);
        int[] a = new int[2], b = new int[2]; low.getLocationOnScreen(a); high.getLocationOnScreen(b);
        popup.move(a[0] + low.getWidth() / 2f, a[1] + low.getHeight() / 2f);
        assertTrue(inserted.isEmpty());
        popup.release(b[0] + high.getWidth() / 2f, b[1] + high.getHeight() / 2f);
        assertEquals(java.util.List.of("A"), inserted);
        popup.release(b[0], b[1]); assertEquals(1, inserted.size());
    }
    private View findText(View view, String text) {
        if (view instanceof android.widget.TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findText(group.getChildAt(i), text); if (found != null) return found;
            }
        }
        return null;
    }
    @Test public void failedEnterPopupDoesNotFallThroughToSend() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        FrameLayout root = new FrameLayout(activity);
        HoldKey enter = new HoldKey(activity, new GesturePopup(), KeyboardTheme.find("light"));
        int[] sends = {0}; enter.setOnClickListener(view -> sends[0]++);
        enter.setChoices(() -> null); // Editor/window can disappear before the hold timer fires.
        root.addView(enter, new FrameLayout.LayoutParams(100, 60)); activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        touch(enter, MotionEvent.ACTION_DOWN);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        touch(enter, MotionEvent.ACTION_UP);
        assertEquals("A long hold must never become a short Enter/send", 0, sends[0]);
    }
    @Test public void shortKeyTapCommitsOnceAndCancelCommitsNothing() {
        HoldKey key = new HoldKey(RuntimeEnvironment.getApplication(), new GesturePopup(), KeyboardTheme.find("light"));
        key.layout(0, 0, 100, 60);
        int[] inputs = {0}; key.setOnClickListener(view -> inputs[0]++);
        touch(key, MotionEvent.ACTION_DOWN); touch(key, MotionEvent.ACTION_UP);
        assertEquals(1, inputs[0]);
        touch(key, MotionEvent.ACTION_DOWN); touch(key, MotionEvent.ACTION_CANCEL); touch(key, MotionEvent.ACTION_UP);
        assertEquals(1, inputs[0]);
    }
    private void touch(HoldKey key, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 40, 30, 0);
        key.onTouchEvent(event); event.recycle();
    }
    @Test public void macrosPreserveExactTextAndAllTwelveSlotsAcrossInstances() {
        MacroStore store = new MacroStore(RuntimeEnvironment.getApplication());
        store.save(11, "인사", "  안녕\nhello  ", "");
        MacroStore other = new MacroStore(RuntimeEnvironment.getApplication());
        assertEquals("  안녕\nhello  ", other.get(11).text);
        for (int i = 0; i < 12; i++) assertEquals(i, other.get(i).index);
        store.save(0, "짤", "old text", "00000000-0000-0000-0000-000000000000.gif");
        assertTrue(other.get(0).isImage()); assertEquals("", other.get(0).text);
        store.setTheme("sky"); assertEquals("sky", other.theme().id);
    }
    @Test public void unreadableClipboardItemDoesNotDiscardReadableText() {
        BrokenImageProvider provider = new BrokenImageProvider();
        ProviderInfo info = new ProviderInfo(); info.authority = "broken.images";
        provider.attachInfo(RuntimeEnvironment.getApplication(), info);
        ShadowContentResolver.registerProviderInternal(info.authority, provider);
        ClipData data = new ClipData(new ClipDescription("mixed", new String[]{"text/plain", "image/png"}),
                new ClipData.Item("keep this"));
        data.addItem(new ClipData.Item(Uri.parse("content://broken.images/image.png")));
        ClipboardStore store = new ClipboardStore(RuntimeEnvironment.getApplication());
        boolean failed = false;
        try { store.capture(data); } catch (Exception exception) { failed = true; }
        assertFalse("One expired URI must not abort a multi-item clipboard", failed);
        assertEquals("keep this", store.list().get(0).text);
    }
    @Test public void markedSensitiveClipboardIsNotStored() throws Exception {
        ClipDescription description = new ClipDescription("sensitive", new String[]{"text/plain"});
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true); description.setExtras(extras);
        ClipboardStore store = new ClipboardStore(RuntimeEnvironment.getApplication());
        store.capture(new ClipData(description, new ClipData.Item("secret")));
        assertTrue(store.list().isEmpty());
    }
    public static class BrokenImageProvider extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { throw new SecurityException("expired image grant"); }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
    }
}
