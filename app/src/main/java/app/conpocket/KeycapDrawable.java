package app.conpocket;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Appearance only: every style paints inside the same rectangular key bounds. */
final class KeycapDrawable extends Drawable {
    private final KeyboardTheme theme;
    private final int fill;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha = 255;

    KeycapDrawable(KeyboardTheme theme, int fill) {
        this.theme = theme;
        this.fill = fill;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty() || alpha == 0) return;
        int save = canvas.save();
        canvas.clipRect(bounds);
        // Apply Drawable alpha once to the finished key. Applying it to each
        // overlapping fill/stroke would make the border and marks too opaque.
        if (alpha != 255) canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom, alpha);
        // Work in logical units so narrow character keys and wide spacebars share
        // stroke thickness and decorations without changing their touch geometry.
        float scale = Math.min(bounds.width(), bounds.height()) / 48f;
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(scale, scale);
        float width = bounds.width() / scale, height = bounds.height() / scale;
        String style = theme.keycap;
        float inset = style.equals("flat") ? 0 : 1;
        RectF face = new RectF(inset, inset, width - inset, height - inset);
        float radius = style.equals("flat") ? 0 : style.equals("pill") ? height / 2 : style.equals("outline") ? 6 : 8;
        if (style.equals("raised")) {
            int shadow = canvas.save();
            canvas.clipRect(0, face.bottom - 3, width, height);
            fill(canvas, face, radius, theme.border);
            canvas.restoreToCount(shadow);
            face.bottom -= 3;
        }
        fill(canvas, face, radius, fill);
        if (!style.equals("flat")) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(style.equals("outline") ? 2.5f : 2);
            color(theme.border);
            // Keep even the thicker outline inside the full drawable bounds.
            if (style.equals("outline")) face.inset(.5f, .5f);
            canvas.drawRoundRect(face, radius, radius, paint);
        }
        if (style.equals("heart") || style.equals("cat")) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.1f); color(theme.border);
            Path mark = new Path();
            float x = width - 14, y = 5;
            if (style.equals("heart")) {
                mark.moveTo(x + 4, y + 8);
                mark.cubicTo(x - 3, y + 4, x + 1, y - 1, x + 4, y + 2);
                mark.cubicTo(x + 7, y - 1, x + 11, y + 4, x + 4, y + 8);
                mark.close();
            } else {
                mark.moveTo(x, y + 5); mark.lineTo(x, y); mark.lineTo(x + 3, y + 2);
                mark.quadTo(x + 4, y + 1.5f, x + 5, y + 2); mark.lineTo(x + 8, y); mark.lineTo(x + 8, y + 5);
                mark.quadTo(x + 8, y + 8, x + 4, y + 8); mark.quadTo(x, y + 8, x, y + 5); mark.close();
                mark.moveTo(x + 2, y + 4); mark.lineTo(x + 2, y + 4.5f);
                mark.moveTo(x + 6, y + 4); mark.lineTo(x + 6, y + 4.5f);
            }
            canvas.drawPath(mark, paint);
        }
        canvas.restoreToCount(save);
    }

    private void fill(Canvas canvas, RectF face, float radius, int color) {
        paint.setStyle(Paint.Style.FILL); color(color); canvas.drawRoundRect(face, radius, radius, paint);
    }
    private void color(int color) { paint.setColor(color); }
    @Override public void setAlpha(int alpha) { this.alpha = Math.max(0, Math.min(255, alpha)); invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public ColorFilter getColorFilter() { return paint.getColorFilter(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
