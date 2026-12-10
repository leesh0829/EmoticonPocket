package app.conpocket;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.DataSetObserver;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ListAdapter;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SearchTypingPerformanceTest {
    private Activity activity;
    private KeyboardPanel panel;
    private FrameLayout root;
    private int packReads;
    private final List<StickerStore.Sticker> items = new ArrayList<>();
    private final List<StickerStore.Sticker> attached = new ArrayList<>();
    private final KeyboardFeatureTest.Recorder recorder = new KeyboardFeatureTest.Recorder() {
        @Override public void attach(StickerStore.Sticker item) { attached.add(item); }
    };

    private void setup() throws Exception {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Context context = new ContextWrapper(activity) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                if (name.equals("sticker_packs")) packReads++;
                return super.getSharedPreferences(name, mode);
            }
        };
        File directory = new File(context.getFilesDir(), "stickers"); directory.mkdirs();
        Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes); bitmap.recycle();
        for (int i = 0; i < 400; i++) {
            File file = new File(directory, UUID.randomUUID() + ".png"); Files.write(file.toPath(), bytes.toByteArray());
            items.add(new StickerStore.Sticker(file, (i < 200 ? "가나 " : "가라 ") + i, "image/png"));
        }
        new StickerPackStore(context).rename(StickerPackStore.DEFAULT, "가나 묶음");
        panel = new KeyboardPanel(context, recorder); root = new FrameLayout(activity);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
        activity.setContentView(root); panel.configure(false, false, "↵"); panel.setStickers(items, item -> true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        control(panel, "이모티콘").performClick(); Shadows.shadowOf(Looper.getMainLooper()).idle();
        control(panel, "이모티콘 검색").performClick(); Shadows.shadowOf(Looper.getMainLooper()).idle();
        packReads = 0;
    }
    private void type(String text) { for (char key : text.toCharArray()) panel.inputCharacter(key, true); }
    private void settle() { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); }
    private String echo() { return ((TextView) control(panel, "이모티콘 검색어")).getText().toString(); }
    @After public void close() { if (panel != null) panel.closeSearch(); if (activity != null) activity.finish(); }

    @Test public void everyKeyEchoesImmediatelyWithoutReopeningPackPreferences() throws Exception {
        setup(); type("ㄱㅏㄴㅏ");
        assertEquals("가나", echo()); assertEquals("Typing must not reload pack metadata", 0, packReads);
        settle(); assertEquals(0, packReads); assertEquals("", recorder.text.toString());
    }

    @Test public void unchangedMatchesKeepTheirGridAdapterAndImageBindings() throws Exception {
        setup(); GridView original = grid(panel); ListAdapter adapter = original.getAdapter(); Counter changes = new Counter();
        adapter.registerDataSetObserver(changes); type("ㄱㅏ");
        assertEquals("가", echo()); assertSame(original, grid(panel)); settle();
        assertSame(original, grid(panel)); assertSame(adapter, original.getAdapter()); assertEquals(400, original.getCount());
        assertEquals("Intermediate jamo must not recreate/rebind the same 400 results", 0, changes.value);
    }

    @Test public void rapidSyllableInputUpdatesResultsOnceForTheLatestQuery() throws Exception {
        setup(); GridView original = grid(panel); Counter changes = new Counter();
        original.getAdapter().registerDataSetObserver(changes); type("ㄱㅏㄴㅏ");
        assertEquals("가나", echo()); assertSame(original, grid(panel)); assertEquals(0, changes.value);
        settle(); assertEquals(1, changes.value); assertEquals(200, original.getCount());
        for (int i = 0; i < original.getCount(); i++) assertTrue(((StickerStore.Sticker)original.getItemAtPosition(i)).name.startsWith("가나"));
    }

    @Test public void staleVisibleImagesCannotAttachOrCloseSearchBeforeResultsCatchUp() throws Exception {
        setup(); GridView original = grid(panel); panel.insertTextMacro("없는 검색어");
        assertSame(original, grid(panel)); original.performItemClick(null, 0, 0);
        assertTrue(attached.isEmpty()); assertTrue(panel.hasLocalSearch()); settle();
        assertEquals(0, grid(panel).getCount()); assertNotNull(control(panel, "검색 결과가 없어요."));
    }

    @Test public void closingSearchCancelsDelayedResultsAndDoesNotWriteTheQueryToChat() throws Exception {
        setup(); type("ㄱㅏㄴㅏ"); assertTrue(panel.closeSearch()); settle();
        assertFalse(panel.hasLocalSearch()); assertNull(control(panel, "이모티콘 검색어"));
        assertEquals("", recorder.text.toString()); assertTrue(attached.isEmpty());
    }

    @Test public void replacingTheDatasetInvalidatesCachedNamesAndOldQueuedResults() throws Exception {
        setup(); type("ㄱㅏㄴㅏ"); List<StickerStore.Sticker> renamed = new ArrayList<>();
        for (StickerStore.Sticker item : items) renamed.add(new StickerStore.Sticker(item.file, "다른 이름", item.mime));
        panel.setStickers(renamed, item -> true); settle();
        assertEquals("가나", echo()); assertEquals(0, grid(panel).getCount());
        assertTrue(attached.isEmpty()); assertEquals("", recorder.text.toString());
    }

    @Test public void resultRowsDoNotChangeWhileAFingerOwnsAnActiveGesture() throws Exception {
        setup(); GridView original = grid(panel); View space = control(panel, "스페이스");
        int[] point = new int[2], offset = new int[2]; space.getLocationOnScreen(point); panel.getLocationOnScreen(offset);
        float x = point[0] - offset[0] + space.getWidth() / 2f, y = point[1] - offset[1] + space.getHeight() / 2f;
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0); panel.dispatchTouchEvent(down); down.recycle();
        type("ㄱㅏㄴㅏ"); settle(); assertEquals("가나", echo());
        assertSame(original, grid(panel)); assertEquals(400, original.getCount());
        MotionEvent cancel = MotionEvent.obtain(0, 200, MotionEvent.ACTION_CANCEL, x, y, 0); panel.dispatchTouchEvent(cancel); cancel.recycle();
        settle(); assertEquals(200, original.getCount()); assertEquals("", recorder.text.toString());
    }

    @Test public void detachedSearchCancelsWorkAndRefreshesLatestQueryOnReattach() throws Exception {
        setup(); GridView original = grid(panel); type("ㄱㅏㄴㅏ");
        root.removeView(panel); settle(); assertEquals(400, original.getCount());
        root.addView(panel); settle(); assertEquals("가나", echo()); assertEquals(200, grid(panel).getCount());
        assertEquals("", recorder.text.toString());
    }

    @Test public void indexedSearchPreservesUnicodeCaseAndSessionSnapshot() {
        StickerStore.Sticker item = new StickerStore.Sticker(new File("unused.png"), "가나 CAFÉ", "image/png");
        List<StickerStore.Sticker> source = new ArrayList<>(List.of(item));
        EmoticonSearchIndex index = new EmoticonSearchIndex(List.of(new StickerPackStore.Pack("a", "가나 CAFÉ", "")), source);
        source.clear();
        assertEquals(List.of(item), index.find(EmoticonSearchIndex.key("  CAFE\u0301  ")));
        assertTrue(index.packMatches(0, EmoticonSearchIndex.key("가나")));
        assertTrue(index.find(EmoticonSearchIndex.key("없는 이름")).isEmpty());
    }

    private static final class Counter extends DataSetObserver { int value; @Override public void onChanged() { value++; } }
    private View control(View view, String value) {
        if (value.equals(view.getContentDescription()) || view instanceof TextView label && value.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = control(group.getChildAt(i), value); if (found != null) return found;
        }
        return null;
    }
    private GridView grid(View view) {
        if (view instanceof GridView grid) return grid;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            GridView found = grid(group.getChildAt(i)); if (found != null) return found;
        }
        return null;
    }
}
