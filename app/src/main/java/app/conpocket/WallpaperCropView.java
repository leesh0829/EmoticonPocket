package app.conpocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Fixed keyboard-aspect viewport. All crop coordinates use the exported pixel size. */
public final class WallpaperCropView extends View {
    public static final int OUTPUT_WIDTH = 1080, OUTPUT_HEIGHT = 882;
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap bitmap;
    private CropTransform transform;
    private float[] pendingState;
    private Runnable changeListener;
    private int dragPointer = -1;
    private float lastX, lastY, span, focusX, focusY;
    private boolean pinching;

    public WallpaperCropView(Context context) {
        super(context);
        setContentDescription("배경 사진 자르기 · 한 손가락으로 이동, 두 손가락으로 확대");
        setHapticFeedbackEnabled(false);
        setFocusable(true);
        borderPaint.setColor(Color.WHITE); borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(3f);
    }
    public void setBitmap(Bitmap value) {
        bitmap = value;
        transform = value == null ? null : new CropTransform(value.getWidth(), value.getHeight(), OUTPUT_WIDTH, OUTPUT_HEIGHT);
        if (transform != null && pendingState != null) { transform.restore(pendingState); pendingState = null; }
        changed();
    }
    public void setOnCropChangeListener(Runnable listener) { changeListener = listener; }
    public float[] cropState() {
        return transform == null ? pendingState : new float[]{transform.zoom(), transform.x(), transform.y()};
    }
    public void restoreCrop(float[] state) {
        if (transform == null) pendingState = state == null ? null : state.clone();
        else transform.restore(state);
        changed();
    }
    public void setZoom(float zoom) {
        if (transform == null) return;
        transform.zoomTo(zoom, OUTPUT_WIDTH / 2f, OUTPUT_HEIGHT / 2f); changed();
    }
    public void resetCrop() { if (transform != null) { transform.reset(); changed(); } }
    public Bitmap exportCrop() {
        if (bitmap == null || transform == null) throw new IllegalStateException("No image loaded");
        Bitmap output = Bitmap.createBitmap(OUTPUT_WIDTH, OUTPUT_HEIGHT, Bitmap.Config.ARGB_8888);
        drawImage(new Canvas(output));
        return output;
    }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) width = OUTPUT_WIDTH;
        int height = Math.round(width * (float) OUTPUT_HEIGHT / OUTPUT_WIDTH);
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && height > MeasureSpec.getSize(heightSpec)) {
            height = MeasureSpec.getSize(heightSpec);
            if (MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY) width = Math.round(height * (float) OUTPUT_WIDTH / OUTPUT_HEIGHT);
        }
        setMeasuredDimension(width, height);
    }
    private float viewScale() { return Math.min(getWidth() / (float) OUTPUT_WIDTH, getHeight() / (float) OUTPUT_HEIGHT); }
    private float offsetX() { return (getWidth() - OUTPUT_WIDTH * viewScale()) / 2f; }
    private float offsetY() { return (getHeight() - OUTPUT_HEIGHT * viewScale()) / 2f; }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.rgb(32, 37, 35));
        float scale = viewScale(); if (scale <= 0) return;
        canvas.save(); canvas.translate(offsetX(), offsetY()); canvas.scale(scale, scale);
        canvas.clipRect(0, 0, OUTPUT_WIDTH, OUTPUT_HEIGHT); drawImage(canvas);
        canvas.drawRect(1.5f, 1.5f, OUTPUT_WIDTH - 1.5f, OUTPUT_HEIGHT - 1.5f, borderPaint);
        canvas.restore();
    }
    private void drawImage(Canvas canvas) {
        if (bitmap == null || transform == null) return;
        canvas.drawBitmap(bitmap, null, new RectF(transform.x(), transform.y(),
                transform.x() + bitmap.getWidth() * transform.scale(),
                transform.y() + bitmap.getHeight() * transform.scale()), imagePaint);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (transform == null || viewScale() <= 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            dragPointer = event.getPointerId(0); lastX = event.getX(); lastY = event.getY(); pinching = false;
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() >= 2) {
            rememberPinch(event); return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (event.getPointerCount() >= 2) {
                float x = (event.getX(0) + event.getX(1)) / 2f, y = (event.getY(0) + event.getY(1)) / 2f;
                float nextSpan = (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
                if (pinching && span > 0) {
                    transform.zoomTo(transform.zoom() * nextSpan / span,
                            (focusX - offsetX()) / viewScale(), (focusY - offsetY()) / viewScale());
                    transform.drag((x - focusX) / viewScale(), (y - focusY) / viewScale());
                }
                rememberPinch(event);
            } else {
                int index = event.findPointerIndex(dragPointer);
                if (index >= 0) {
                    transform.drag((event.getX(index) - lastX) / viewScale(), (event.getY(index) - lastY) / viewScale());
                    lastX = event.getX(index); lastY = event.getY(index);
                }
            }
            changed(); return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            int survivor = event.getActionIndex() == 0 ? 1 : 0;
            dragPointer = event.getPointerId(survivor); lastX = event.getX(survivor); lastY = event.getY(survivor);
            pinching = false; return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragPointer = -1; pinching = false;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            if (action == MotionEvent.ACTION_UP) performClick();
            return true;
        }
        return true;
    }
    private void rememberPinch(MotionEvent event) {
        pinching = true;
        span = (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
        focusX = (event.getX(0) + event.getX(1)) / 2f; focusY = (event.getY(0) + event.getY(1)) / 2f;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
    private void changed() { invalidate(); if (changeListener != null) changeListener.run(); }
}
