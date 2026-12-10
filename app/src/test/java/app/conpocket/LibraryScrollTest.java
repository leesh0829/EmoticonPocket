package app.conpocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LibraryScrollTest {
    @Before public void preventUnrelatedNetworkChecks() {
        RuntimeEnvironment.getApplication().getSharedPreferences("update_checks", Context.MODE_PRIVATE)
                .edit().putLong("last_attempt", System.currentTimeMillis()).commit();
    }

    @Test public void draggingAHeaderButtonScrollsTheWholePageWithoutLaunchingItsAction() throws Exception {
        pictures(40);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        View title = findText(activity.getWindow().getDecorView(), "이모티콘포켓");
        ListView list = scrollingAncestor(title);
        assertNotNull("The title and controls must share the collection's scroll container", list);
        assertTrue(title.getGlobalVisibleRect(new Rect()));
        View folder = findText(activity.getWindow().getDecorView(), "폴더로 묶음 등록");
        swipeUpFrom(list, folder);
        assertFalse("Dragging over the upper controls should move the title off screen", title.getGlobalVisibleRect(new Rect()));
        assertNull("Scrolling over a button must not open the folder picker", Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test public void fourHundredImagesUseRecycledRowsAndTheFooterIsReachable() throws Exception {
        pictures(400);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ListView list = scrollingAncestor(findText(activity.getWindow().getDecorView(), "이모티콘포켓"));
        assertNotNull("A single full-window list must own all app items", list);
        assertEquals(1, list.getHeaderViewsCount()); assertEquals(1, list.getFooterViewsCount());
        assertTrue("Only visible rows should be created for a 400-image pack", list.getChildCount() < 30);
        list.setSelection(list.getCount() - 1); Shadows.shadowOf(Looper.getMainLooper()).idle();
        View footer = findDescription(list, "앱 버전 및 업데이트 확인");
        assertNotNull(footer); assertTrue(footer.getGlobalVisibleRect(new Rect()));
        assertEquals(list.getCount() - 1, list.getLastVisiblePosition());
    }

    @Test public void draggingOverAnAttachedImageScrollsWithoutOpeningItsPreview() throws Exception {
        pictures(60);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ListView list = activity.findViewById(android.R.id.list);
        list.setSelection(1); Shadows.shadowOf(Looper.getMainLooper()).idle();
        int before = list.getFirstVisiblePosition();
        View image = firstStickerCell(list); assertNotNull(image);
        swipeUpFrom(list, image);
        assertTrue(list.getFirstVisiblePosition() > before);
        assertNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
    }

    @Test public void tappingAnAttachedCellAfterRecyclingOpensItsCurrentSticker() throws Exception {
        pictures(60);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ListView list = activity.findViewById(android.R.id.list);
        list.setSelection(10); Shadows.shadowOf(Looper.getMainLooper()).idle();
        View cell = firstStickerCell(list); assertNotNull(cell);
        StickerStore.Sticker sticker = (StickerStore.Sticker) cell.getTag();
        int[] start = new int[2], offset = new int[2];
        cell.getLocationOnScreen(start); list.getLocationOnScreen(offset);
        float x = start[0] - offset[0] + cell.getWidth() / 2f;
        float y = start[1] - offset[1] + cell.getHeight() / 2f;
        long down = SystemClock.uptimeMillis();
        touch(list, down, down, MotionEvent.ACTION_DOWN, x, y);
        touch(list, down, down + 50, MotionEvent.ACTION_UP, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(dialog); assertTrue(dialog.isShowing());
        assertNotNull(findDescription(dialog.getWindow().getDecorView(), "이모티콘 미리보기: " + sticker.name));
        dialog.dismiss();
    }

    @Test public void longPressOnAnAttachedCellAfterScrollingOpensItsManagementActions() throws Exception {
        pictures(60);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        ListView list = activity.findViewById(android.R.id.list);
        list.setSelection(10); Shadows.shadowOf(Looper.getMainLooper()).idle();
        View cell = firstStickerCell(list); assertNotNull(cell);
        StickerStore.Sticker sticker = (StickerStore.Sticker) cell.getTag();
        int[] start = new int[2], offset = new int[2];
        cell.getLocationOnScreen(start); list.getLocationOnScreen(offset);
        float x = start[0] - offset[0] + cell.getWidth() / 2f;
        float y = start[1] - offset[1] + cell.getHeight() / 2f;
        long down = SystemClock.uptimeMillis();
        touch(list, down, down, MotionEvent.ACTION_DOWN, x, y);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(
                android.view.ViewConfiguration.getLongPressTimeout() + 100));
        android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog); assertTrue(dialog.isShowing());
        assertNotNull(findText(dialog.getWindow().getDecorView(), sticker.name));
        assertEquals(4, dialog.getListView().getCount());
        touch(list, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y);
        dialog.dismiss();
    }

    private View firstStickerCell(View view) {
        if (view.getTag() instanceof StickerStore.Sticker) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = firstStickerCell(group.getChildAt(i)); if (found != null) return found;
        }
        return null;
    }

    @Test @Config(qualifiers = "w731dp-h360dp-land-xxhdpi")
    public void landscapeAndEmptyCollectionCanScrollPastTallControlsToTheFooter() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        View title = findText(activity.getWindow().getDecorView(), "이모티콘포켓");
        ListView list = scrollingAncestor(title);
        assertNotNull("Short landscape screens must not clip the collection below fixed controls", list);
        list.setSelection(list.getCount() - 1); Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(findDescription(list, "앱 버전 및 업데이트 확인").getGlobalVisibleRect(new Rect()));
        list.setSelection(0); Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(title.getGlobalVisibleRect(new Rect()));
    }

    private void pictures(int count) throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File directory = new File(context.getFilesDir(), "stickers"); directory.mkdirs();
        Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes); bitmap.recycle();
        var names = context.getSharedPreferences("sticker_names", Context.MODE_PRIVATE).edit();
        for (int i = 0; i < count; i++) {
            String fileName = UUID.randomUUID() + ".png";
            Files.write(new File(directory, fileName).toPath(), bytes.toByteArray());
            names.putString(fileName, "이모티콘 " + i);
        }
        names.commit();
    }

    private ListView scrollingAncestor(View view) {
        while (view != null) {
            if (view instanceof ListView list) return list;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return null;
    }
    private void swipeUpFrom(ListView list, View button) {
        int[] start = new int[2], offset = new int[2];
        button.getLocationOnScreen(start); list.getLocationOnScreen(offset);
        float x = start[0] - offset[0] + button.getWidth() / 2f;
        float y = start[1] - offset[1] + button.getHeight() / 2f;
        long down = SystemClock.uptimeMillis();
        touch(list, down, down, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 10; i++) touch(list, down, down + i * 30L,
                MotionEvent.ACTION_MOVE, x, y - Ui.dp(list.getContext(), 220) * i / 10f);
        touch(list, down, down + 800, MotionEvent.ACTION_UP, x, y - Ui.dp(list.getContext(), 220));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void touch(ListView list, long down, long time, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, time, action, x, y, 0);
        list.dispatchTouchEvent(event); event.recycle();
    }
    private View findText(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = findText(group.getChildAt(i), text); if (found != null) return found;
        }
        return null;
    }
    private View findDescription(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = findDescription(group.getChildAt(i), description); if (found != null) return found;
        }
        return null;
    }
}
