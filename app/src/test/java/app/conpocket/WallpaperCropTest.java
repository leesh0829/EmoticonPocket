package app.conpocket;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperCropTest {
    @Test public void coverClampAndAnchorKeepTheViewportCovered() {
        CropTransform crop = new CropTransform(2000, 1000, 1080, 882);
        assertEquals(.882f, crop.scale(), .0001f);
        assertEquals(-342f, crop.x(), .001f);
        crop.drag(99999, -99999);
        assertEquals(0f, crop.x(), .001f);
        assertEquals(0f, crop.y(), .001f);
        crop.reset();
        float imageX = (300 - crop.x()) / crop.scale();
        float imageY = (400 - crop.y()) / crop.scale();
        crop.zoomTo(2f, 300, 400);
        assertEquals(imageX, (300 - crop.x()) / crop.scale(), .001f);
        assertEquals(imageY, (400 - crop.y()) / crop.scale(), .001f);
        crop.zoomTo(99f, 540, 441);
        assertEquals(4f, crop.zoom(), .001f);
        crop.zoomTo(-4f, 540, 441);
        assertEquals(1f, crop.zoom(), .001f);
    }

    @Test public void dragAndResetChangeTheExportedCropWithFixedOutputDimensions() {
        WallpaperCropView view = new WallpaperCropView(RuntimeEnvironment.getApplication());
        Bitmap source = Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(source);
        canvas.drawColor(Color.BLUE);
        Paint paint = new Paint(); paint.setColor(Color.RED);
        canvas.drawRect(0, 0, 600, 1000, paint);
        view.setBitmap(source);
        view.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        assertEquals(441, view.getMeasuredHeight());
        Bitmap initial = view.exportCrop();
        assertEquals(1080, initial.getWidth()); assertEquals(882, initial.getHeight());
        assertEquals(Color.BLUE, initial.getPixel(400, 441));
        touch(view, MotionEvent.ACTION_DOWN, 100, 200);
        touch(view, MotionEvent.ACTION_MOVE, 400, 200);
        touch(view, MotionEvent.ACTION_UP, 400, 200);
        assertEquals(Color.RED, view.exportCrop().getPixel(400, 441));
        view.resetCrop();
        assertEquals(Color.BLUE, view.exportCrop().getPixel(400, 441));
    }

    @Test public void pinchChangesZoomAndRestoreKeepsTheCropAfterResizing() {
        WallpaperCropView view = new WallpaperCropView(RuntimeEnvironment.getApplication());
        view.setBitmap(Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888));
        view.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, 540, 441);
        touch(view, MotionEvent.ACTION_DOWN, 170, 200);
        pointers(view, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 170, 370);
        pointers(view, MotionEvent.ACTION_MOVE, 70, 470);
        assertTrue(view.cropState()[0] > 1.5f);
        float[] saved = view.cropState();
        WallpaperCropView recreated = new WallpaperCropView(RuntimeEnvironment.getApplication());
        recreated.setBitmap(Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888));
        recreated.restoreCrop(saved);
        recreated.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
        recreated.layout(0, 0, 720, 588);
        assertArrayEquals(saved, recreated.cropState(), .001f);
    }

    @Test public void privatePngSurvivesStoreRecreationWithoutMutatingThemePreferences() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("keyboard_settings", 0).edit().putString("theme", "dark").commit();
        WallpaperStore store = new WallpaperStore(context);
        Bitmap bitmap = Bitmap.createBitmap(1080, 882, Bitmap.Config.ARGB_8888); bitmap.eraseColor(Color.MAGENTA);
        String first = store.save(bitmap), second = store.save(bitmap);
        assertNotEquals(first, second);
        Bitmap restored = new WallpaperStore(context).read(first);
        assertNotNull(restored); assertEquals(1080, restored.getWidth()); assertEquals(882, restored.getHeight());
        assertEquals(Color.MAGENTA, restored.getPixel(100, 100));
        assertEquals("dark", context.getSharedPreferences("keyboard_settings", 0).getString("theme", ""));
        assertNull(store.read("")); assertNull(store.read("missing.png")); assertNull(store.read("../shared_prefs/keyboard_settings.xml"));
    }

    @Test public void oversizedImageIsDownsampledAndInvalidInputIsRejected() throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(4096, 1024, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        Bitmap decoded = WallpaperCropActivity.decodeImage(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(2048, decoded.getWidth()); assertEquals(512, decoded.getHeight());
        assertNotEquals(Bitmap.Config.HARDWARE, decoded.getConfig());
        try {
            WallpaperCropActivity.decodeImage(new ByteArrayInputStream(new byte[]{1, 2, 3}));
            fail("Invalid images must be rejected");
        } catch (java.io.IOException expected) { }
    }

    @Test public void applyReturnsANewPrivateCropAndCancelAfterLoadingLeavesFilesUnchanged() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File source = File.createTempFile("wallpaper-source-", ".png", context.getCacheDir());
        Bitmap image = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888); image.eraseColor(Color.GREEN);
        try (FileOutputStream output = new FileOutputStream(source)) { image.compress(Bitmap.CompressFormat.PNG, 100, output); }
        context.getSharedPreferences("keyboard_settings", 0).edit().putString("theme", "dark").commit();
        Intent intent = new Intent(context, WallpaperCropActivity.class).setData(Uri.fromFile(source));
        org.robolectric.android.controller.ActivityController<WallpaperCropActivity> controller =
                Robolectric.buildActivity(WallpaperCropActivity.class, intent).setup();
        WallpaperCropActivity activity = controller.get();
        Button apply = findButton(activity.getWindow().getDecorView(), "이 사진 사용");
        awaitEnabled(apply);
        apply.performClick();
        assertEquals(Activity.RESULT_OK, shadowOf(activity).getResultCode());
        String token = shadowOf(activity).getResultIntent().getStringExtra(WallpaperCropActivity.EXTRA_WALLPAPER);
        Bitmap result = new WallpaperStore(context).read(token);
        assertNotNull(result); assertEquals(1080, result.getWidth()); assertEquals(882, result.getHeight());
        assertEquals(Color.GREEN, result.getPixel(540, 441));
        assertEquals("dark", context.getSharedPreferences("keyboard_settings", 0).getString("theme", ""));
        controller.destroy();
        File directory = new File(context.getFilesDir(), "wallpapers");
        int filesBeforeCancel = directory.list().length;
        org.robolectric.android.controller.ActivityController<WallpaperCropActivity> cancelController =
                Robolectric.buildActivity(WallpaperCropActivity.class, intent).setup();
        WallpaperCropActivity cancelled = cancelController.get();
        awaitEnabled(findButton(cancelled.getWindow().getDecorView(), "이 사진 사용"));
        findButton(cancelled.getWindow().getDecorView(), "취소").performClick();
        assertEquals(Activity.RESULT_CANCELED, shadowOf(cancelled).getResultCode());
        assertEquals(filesBeforeCancel, directory.list().length);
        assertNotNull(new WallpaperStore(context).read(token));
        cancelController.destroy();
    }

    @Test public void cancellingNeverCreatesAFileOrChangesTheActiveTheme() {
        Context context = RuntimeEnvironment.getApplication();
        WallpaperStore store = new WallpaperStore(context);
        File directory = new File(context.getFilesDir(), "wallpapers");
        int before = directory.list() == null ? 0 : directory.list().length;
        context.getSharedPreferences("keyboard_settings", 0).edit().putString("theme", "dark").commit();
        WallpaperCropActivity activity = Robolectric.buildActivity(WallpaperCropActivity.class).setup().get();
        activity.onBackPressed();
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).getResultCode());
        assertEquals(before, directory.list() == null ? 0 : directory.list().length);
        assertEquals("dark", context.getSharedPreferences("keyboard_settings", 0).getString("theme", ""));
    }

    private Button findButton(View view, String text) {
        if (view instanceof Button button && text.contentEquals(button.getText())) return button;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            Button button = findButton(group.getChildAt(i), text); if (button != null) return button;
        }
        return null;
    }
    private void awaitEnabled(Button button) throws Exception {
        assertNotNull(button);
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!button.isEnabled() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("Imported image must become ready", button.isEnabled());
    }

    private void pointers(View view, int action, float firstX, float secondX) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            properties[i] = new MotionEvent.PointerProperties(); properties[i].id = i;
            properties[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords(); coords[i].x = i == 0 ? firstX : secondX;
            coords[i].y = 200; coords[i].pressure = 1; coords[i].size = 1;
        }
        MotionEvent event = MotionEvent.obtain(0, 20, action, 2, properties, coords,
                0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        view.dispatchTouchEvent(event); event.recycle();
    }

    private void touch(View view, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0, 10, action, x, y, 0);
        view.dispatchTouchEvent(event); event.recycle();
    }
}
