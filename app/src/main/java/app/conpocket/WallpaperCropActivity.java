package app.conpocket;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Imports a private crop into an editor draft; it never selects an active theme. */
public final class WallpaperCropActivity extends Activity {
    public static final String EXTRA_WALLPAPER = "wallpaper";
    private static final String STATE_URI = "crop_uri", STATE_CROP = "crop_transform";
    private static final int MAX_ENCODED_BYTES = 32 * 1024 * 1024;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private WallpaperCropView crop;
    private Button apply;
    private TextView status;
    private Uri uri;
    private Bitmap loaded;
    private boolean destroyed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        String restoredUri = state == null ? null : state.getString(STATE_URI);
        uri = restoredUri == null ? getIntent().getData() : Uri.parse(restoredUri);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout column = Ui.column(this, 20); scroll.addView(column);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        column.addView(Ui.text(this, "배경 사진 자르기", 24, true));
        column.addView(Ui.text(this, "사진을 움직이거나 두 손가락으로 확대하세요. 키보드에 보일 영역만 저장해요.", 14, false));
        crop = new WallpaperCropView(this); crop.setTag("wallpaper_crop");
        if (state != null) crop.restoreCrop(state.getFloatArray(STATE_CROP));
        column.addView(crop, new LinearLayout.LayoutParams(-1, -2));
        status = Ui.text(this, "사진을 불러오는 중…", 13, false); column.addView(status);
        TextView zoomLabel = Ui.text(this, "확대 · 100%", 14, true); column.addView(zoomLabel);
        SeekBar zoom = new SeekBar(this); zoom.setMax(300); zoom.setContentDescription("배경 사진 확대");
        zoom.setHapticFeedbackEnabled(false); column.addView(zoom);
        crop.setOnCropChangeListener(() -> {
            float[] values = crop.cropState();
            int progress = values == null ? 0 : Math.round((values[0] - 1f) * 100f);
            zoom.setProgress(progress); zoomLabel.setText("확대 · " + (progress + 100) + "%");
        });
        zoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) crop.setZoom(1f + progress / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        column.addView(Ui.button(this, "위치·확대 초기화", false, view -> crop.resetCrop()));
        apply = Ui.button(this, "이 사진 사용", true, view -> applyCrop());
        apply.setEnabled(false); column.addView(apply);
        column.addView(Ui.button(this, "취소", false, view -> cancel()));
        setContentView(scroll); scroll.requestApplyInsets();
        if (uri == null) { showError("선택한 사진이 없어요. 돌아가서 사진을 다시 선택하세요."); return; }
        loader.execute(() -> {
            try {
                Bitmap bitmap;
                try (InputStream input = getContentResolver().openInputStream(uri)) { bitmap = decodeImage(input); }
                runOnUiThread(() -> {
                    if (destroyed || isFinishing()) { bitmap.recycle(); return; }
                    loaded = bitmap; crop.setBitmap(bitmap); apply.setEnabled(true);
                    status.setText("1080 × 882 영역 · 사용 후 테마를 저장하면 적용돼요.");
                });
            } catch (IOException | RuntimeException exception) {
                runOnUiThread(() -> { if (!destroyed && !isFinishing()) showError("사진을 열 수 없어요. 다른 사진을 선택해 주세요."); });
            } catch (OutOfMemoryError error) {
                runOnUiThread(() -> { if (!destroyed && !isFinishing()) showError("사진이 너무 커서 열 수 없어요. 작은 사진을 선택해 주세요."); });
            }
        });
    }

    static Bitmap decodeImage(InputStream input) throws IOException {
        if (input == null) throw new IOException("Cannot open image");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Image load cancelled");
            if (bytes.size() + count > MAX_ENCODED_BYTES) throw new IOException("Image file too large");
            bytes.write(buffer, 0, count);
        }
        if (bytes.size() == 0) throw new IOException("Empty image");
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes.toByteArray())),
                    (decoder, info, source) -> {
                        int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                        if (width <= 0 || height <= 0 || width > 65535 || height > 65535
                                || (long) width * height > 200_000_000L) throw new IllegalArgumentException("Image dimensions too large");
                        float scale = Math.min(1f, 2048f / Math.max(width, height));
                        decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setOnPartialImageListener(exception -> false);
                    });
        } catch (RuntimeException exception) { throw new IOException("Invalid image", exception); }
    }
    private void applyCrop() {
        if (loaded == null || !apply.isEnabled()) return;
        apply.setEnabled(false);
        Bitmap output = null;
        try {
            output = crop.exportCrop();
            String filename = new WallpaperStore(this).save(output);
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_WALLPAPER, filename)); finish();
        } catch (IOException | RuntimeException exception) {
            status.setText("사진을 저장하지 못했어요. 저장 공간을 확인하고 다시 시도하세요."); apply.setEnabled(true);
        } finally { if (output != null) output.recycle(); }
    }
    private void showError(String message) { status.setText(message); apply.setEnabled(false); }
    private void cancel() { setResult(RESULT_CANCELED); finish(); }
    @Override public void onBackPressed() { cancel(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (uri != null) state.putString(STATE_URI, uri.toString());
        state.putFloatArray(STATE_CROP, crop.cropState());
    }
    @Override protected void onDestroy() {
        destroyed = true; loader.shutdownNow();
        crop.setBitmap(null);
        if (loaded != null) { loaded.recycle(); loaded = null; }
        super.onDestroy();
    }
}
