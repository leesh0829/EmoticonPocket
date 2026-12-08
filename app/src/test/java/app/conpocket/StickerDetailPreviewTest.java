package app.conpocket;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ListAdapter;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h731dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class StickerDetailPreviewTest {
    @org.junit.Before public void keepUpdateCacheFreshForUnrelatedUiTests(){
        RuntimeEnvironment.getApplication().getSharedPreferences("update_checks",Context.MODE_PRIVATE)
                .edit().putLong("last_attempt",System.currentTimeMillis()).commit();
    }

    @Test public void tappingShowsCenteredDimmedFullerResolutionPreviewWithoutSharing() throws Exception {
        StickerStore.Sticker sticker = picture(1600, 800, ".png");
        byte[] original = Files.readAllBytes(sticker.file.toPath());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        GridView grid = findType(activity.getWindow().getDecorView(), GridView.class);
        ListAdapter adapter = grid.getAdapter();
        int firstVisible = grid.getFirstVisiblePosition();

        Dialog dialog = tap(activity, sticker);
        assertNull("A tap must stay in the current activity", Shadows.shadowOf(activity).getNextStartedActivity());
        assertSame(activity, dialog.getOwnerActivity());
        assertTrue((dialog.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0);
        assertTrue(dialog.getWindow().getAttributes().dimAmount >= 0.5f);
        ImageView image = findType(dialog.getWindow().getDecorView(), ImageView.class);
        assertNotNull(image);
        assertEquals(ImageView.ScaleType.FIT_CENTER, image.getScaleType());
        await("The detail image should decode", () -> image.getDrawable() instanceof BitmapDrawable);
        assertEquals(1024, image.getDrawable().getIntrinsicWidth());
        assertEquals(512, image.getDrawable().getIntrinsicHeight());
        await("The decoded image should be laid out", () -> image.getWidth() > 0 && image.getHeight() > 0);
        View parent = (View) image.getParent();
        assertEquals(parent.getWidth() / 2f, image.getLeft() + image.getWidth() / 2f, 1f);
        assertEquals(parent.getHeight() / 2f, image.getTop() + image.getHeight() / 2f, 1f);
        View close = findDescription(dialog.getWindow().getDecorView(), "미리보기 닫기");
        assertNotNull(close);
        close.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertSame(adapter, grid.getAdapter());
        assertEquals(firstVisible, grid.getFirstVisiblePosition());
        StickerStore.Sticker unchanged = new StickerStore(activity).resolve(sticker.uri());
        assertEquals(sticker.uri(), unchanged.uri());
        assertArrayEquals(original, Files.readAllBytes(unchanged.file.toPath()));
    }

    @Test public void gifPlaysAndStopsWhenThePreviewCloses() throws Exception {
        StickerStore.Sticker sticker = gif();
        byte[] original = Files.readAllBytes(sticker.file.toPath());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        Dialog dialog = tap(activity, sticker);
        ImageView image = findType(dialog.getWindow().getDecorView(), ImageView.class);
        assertNotNull(image);
        await("Original GIF should animate", () -> image.getDrawable() instanceof AnimatedImageDrawable);
        AnimatedImageDrawable animation = (AnimatedImageDrawable) image.getDrawable();
        assertTrue(animation.isRunning());
        findDescription(dialog.getWindow().getDecorView(), "미리보기 닫기").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(animation.isRunning());
        assertArrayEquals(original, Files.readAllBytes(sticker.file.toPath()));
    }

    @Test public void outsideAndBackDismissWithoutFinishingTheCollection() throws Exception {
        StickerStore.Sticker sticker = picture(16, 8, ".webp");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        Dialog first = tap(activity, sticker);
        View outside = findDescription(first.getWindow().getDecorView(), "미리보기 배경");
        assertNotNull(outside);
        outside.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(first.isShowing());
        assertFalse(activity.isFinishing());
        Dialog second = tap(activity, sticker);
        ImageView image = findType(second.getWindow().getDecorView(), ImageView.class);
        await("WebP should decode", () -> image.getDrawable() instanceof BitmapDrawable);
        second.onBackPressed();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(second.isShowing());
        assertFalse(activity.isFinishing());
    }

    @Test public void closedPreviewCannotReceiveAStaleDecodeOrAffectTheNextPreview() throws Exception {
        StickerStore.Sticker firstSticker = picture(1600, 800, ".png");
        StickerStore.Sticker nextSticker = gif();
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        Dialog first = tap(activity, firstSticker);
        ImageView closedImage = findType(first.getWindow().getDecorView(), ImageView.class);
        assertNotNull(closedImage);
        findDescription(first.getWindow().getDecorView(), "미리보기 닫기").performClick();
        Dialog next = tap(activity, nextSticker);
        ImageView nextImage = findType(next.getWindow().getDecorView(), ImageView.class);
        await("The next preview owns its GIF", () -> nextImage.getDrawable() instanceof AnimatedImageDrawable);
        assertNull("A closed preview releases its drawable and ignores pending decode results", closedImage.getDrawable());
        assertTrue(((AnimatedImageDrawable) nextImage.getDrawable()).isRunning());
        next.dismiss();
    }

    @Test public void closingThePreviewPreservesAScrolledCollection() throws Exception {
        for (int i = 0; i < 30; i++) picture(8, 8, ".png");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        GridView grid = findType(activity.getWindow().getDecorView(), GridView.class);
        grid.setSelection(24);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue("The fixture must scroll before opening a preview", grid.getFirstVisiblePosition() > 0);
        int firstVisible = grid.getFirstVisiblePosition();
        ListAdapter adapter = grid.getAdapter();
        StickerStore.Sticker sticker = (StickerStore.Sticker) grid.getItemAtPosition(24);
        Dialog dialog = tap(activity, sticker);
        findDescription(dialog.getWindow().getDecorView(), "미리보기 닫기").performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(adapter, grid.getAdapter());
        assertEquals(firstVisible, grid.getFirstVisiblePosition());
        assertFalse(activity.isFinishing());
    }

    private Dialog tap(MainActivity activity, StickerStore.Sticker sticker) {
        GridView grid = findType(activity.getWindow().getDecorView(), GridView.class);
        assertNotNull(grid);
        int position = -1;
        for (int i = 0; i < grid.getCount(); i++) {
            if (((StickerStore.Sticker) grid.getItemAtPosition(i)).file.equals(sticker.file)) position = i;
        }
        assertTrue(position >= 0);
        grid.performItemClick(null, position, position);
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull("A sticker tap opens a floating preview", dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private StickerStore.Sticker picture(int width, int height, String suffix) throws Exception {
        File file = file(suffix);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLUE);
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(suffix.equals(".webp") ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.PNG, 100, out));
        }
        bitmap.recycle();
        return new StickerStore.Sticker(file, "미리보기" + suffix, suffix.equals(".webp") ? "image/webp" : "image/png");
    }

    private StickerStore.Sticker gif() throws Exception {
        File file = file(".gif");
        Files.write(file.toPath(), Base64.getDecoder().decode("R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBCgABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7"));
        return new StickerStore.Sticker(file, "움직이는 이모티콘.gif", "image/gif");
    }

    private File file(String suffix) {
        Context context = RuntimeEnvironment.getApplication();
        File directory = new File(context.getFilesDir(), "stickers");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        return new File(directory, UUID.randomUUID() + suffix);
    }

    private void await(String message, BooleanSupplier ready) {
        long end = System.nanoTime() + 5_000_000_000L;
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (ready.getAsBoolean()) return;
            LockSupport.parkNanos(1_000_000);
        } while (System.nanoTime() < end);
        assertTrue(message, ready.getAsBoolean());
    }

    private View findDescription(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = findDescription(group.getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }

    private <T extends View> T findType(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            T found = findType(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }
}
