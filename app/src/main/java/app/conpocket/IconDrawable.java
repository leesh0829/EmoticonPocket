package app.conpocket;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Original, font-independent controls drawn on one consistent 24-unit grid. */
final class IconDrawable extends Drawable {
    enum Symbol {
        KEYBOARD, STICKERS, CLIPBOARD, TRASH, PIN, CHECK, SELECT_ALL, COPY, CUT, PASTE,
        SEARCH, SETTINGS, GLOBE, UP, DOWN, LEFT, RIGHT, CHEVRON_UP, CHEVRON_DOWN, CHEVRON_LEFT, CHEVRON_RIGHT, HIDE, BACKSPACE, SHIFT, ENTER,
        CLOSE, IMAGE, SAVE, RESET, SUN, PALETTE, STYLE, SMILE
    }

    private final int originalColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path;
    private int color, alpha = 255;
    private ColorStateList tint;

    IconDrawable(Symbol symbol, int color) {
        if (symbol == null) throw new IllegalArgumentException("Icon symbol is required");
        this.originalColor = color;
        this.color = color;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        path = geometry(symbol);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty() || alpha == 0) return;
        int save = canvas.save();
        canvas.clipRect(bounds);
        float side = Math.min(bounds.width(), bounds.height());
        canvas.translate(bounds.exactCenterX() - side / 2, bounds.exactCenterY() - side / 2);
        canvas.scale(side / 24, side / 24);
        paint.setColor(color);
        paint.setAlpha(Color.alpha(color) * alpha / 255);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) {
        this.alpha = Math.max(0, Math.min(255, alpha)); invalidateSelf();
    }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public ColorFilter getColorFilter() { return paint.getColorFilter(); }
    @Override public void setTint(int color) { setTintList(ColorStateList.valueOf(color)); }
    @Override public void setTintList(ColorStateList tint) {
        this.tint = tint;
        color = tint == null ? originalColor : tint.getColorForState(getState(), tint.getDefaultColor());
        invalidateSelf();
    }
    @Override protected boolean onStateChange(int[] state) {
        if (tint == null) return false;
        int next = tint.getColorForState(state, tint.getDefaultColor());
        if (next == color) return false;
        color = next; invalidateSelf(); return true;
    }
    @Override public boolean isStateful() { return tint != null && tint.isStateful(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 24; }
    @Override public int getIntrinsicHeight() { return 24; }

    private static Path geometry(Symbol symbol) {
        Path p = new Path();
        switch (symbol) {
            case SMILE:
                circle(p, 12, 12, 9); circle(p, 8.5f, 9, .5f); circle(p, 15.5f, 9, .5f);
                p.moveTo(7.5f, 14); p.quadTo(12, 20, 16.5f, 14); break;
            case KEYBOARD:
                round(p, 3, 5, 21, 19, 2);
                for (int y : new int[]{9, 12}) for (int x : new int[]{7, 10, 14, 17}) line(p, x, y, x + .2f, y);
                line(p, 7, 15.5f, 17, 15.5f); break;
            case STICKERS:
                p.moveTo(5, 3.5f); p.lineTo(19, 3.5f); p.quadTo(20.5f, 3.5f, 20.5f, 5);
                p.lineTo(20.5f, 14); p.lineTo(14, 20.5f); p.lineTo(5, 20.5f);
                p.quadTo(3.5f, 20.5f, 3.5f, 19); p.lineTo(3.5f, 5); p.quadTo(3.5f, 3.5f, 5, 3.5f); p.close();
                p.moveTo(14, 20.5f); p.lineTo(14, 15.5f); p.quadTo(14, 14, 15.5f, 14); p.lineTo(20.5f, 14);
                circle(p, 8, 9, .4f); circle(p, 14, 9, .4f);
                p.moveTo(7.5f, 12); p.quadTo(10.5f, 15, 13.5f, 12); break;
            case CLIPBOARD:
                p.moveTo(8, 5); p.lineTo(5.5f, 5); p.quadTo(4, 5, 4, 6.5f); p.lineTo(4, 19.5f);
                p.quadTo(4, 21, 5.5f, 21); p.lineTo(18.5f, 21); p.quadTo(20, 21, 20, 19.5f);
                p.lineTo(20, 6.5f); p.quadTo(20, 5, 18.5f, 5); p.lineTo(16, 5);
                round(p, 8, 3, 16, 7, 1.2f); line(p, 8, 11, 16, 11); line(p, 8, 15, 14, 15); break;
            case TRASH:
                line(p, 4, 6, 20, 6); p.moveTo(9, 6); p.lineTo(9, 3.5f); p.lineTo(15, 3.5f); p.lineTo(15, 6);
                p.moveTo(6, 6); p.lineTo(7, 19); p.quadTo(7, 20.5f, 8.5f, 20.5f); p.lineTo(15.5f, 20.5f);
                p.quadTo(17, 20.5f, 17, 19); p.lineTo(18, 6);
                line(p, 10, 10, 10.5f, 17); line(p, 14, 10, 13.5f, 17); break;
            case PIN:
                p.moveTo(8, 3.5f); p.lineTo(16, 3.5f); p.lineTo(15, 9); p.lineTo(18, 13);
                p.lineTo(6, 13); p.lineTo(9, 9); p.close(); line(p, 12, 13, 12, 21); break;
            case CHECK:
                p.moveTo(4, 12); p.lineTo(9, 17); p.lineTo(20, 6); break;
            case SELECT_ALL:
                p.moveTo(8, 3.5f); p.lineTo(3.5f, 3.5f); p.lineTo(3.5f, 8);
                p.moveTo(16, 3.5f); p.lineTo(20.5f, 3.5f); p.lineTo(20.5f, 8);
                p.moveTo(3.5f, 16); p.lineTo(3.5f, 20.5f); p.lineTo(8, 20.5f);
                p.moveTo(16, 20.5f); p.lineTo(20.5f, 20.5f); p.lineTo(20.5f, 16);
                round(p, 7, 7, 17, 17, 1); line(p, 10, 10, 14, 10); line(p, 10, 14, 14, 14); break;
            case COPY:
                round(p, 8, 7, 20.5f, 20.5f, 1.8f);
                p.moveTo(16, 7); p.lineTo(16, 3.5f); p.lineTo(3.5f, 3.5f); p.lineTo(3.5f, 16); p.lineTo(8, 16); break;
            case CUT:
                circle(p, 6.5f, 17.5f, 3); circle(p, 6.5f, 6.5f, 3);
                line(p, 8.8f, 8.5f, 20.5f, 20); line(p, 8.8f, 15.5f, 20.5f, 4); break;
            case PASTE:
                p.moveTo(8, 5); p.lineTo(4, 5); p.lineTo(4, 20); p.lineTo(11, 20);
                round(p, 8, 3, 16, 7, 1);
                p.moveTo(16, 5); p.lineTo(19, 5); p.lineTo(19, 11);
                round(p, 12, 12, 21, 21, 1.2f); line(p, 15, 15.5f, 18, 15.5f); line(p, 15, 18, 18, 18); break;
            case SEARCH:
                circle(p, 10.3f, 10.3f, 6.8f); line(p, 15.2f, 15.2f, 20.5f, 20.5f); break;
            case SETTINGS:
                for (int i = 0; i < 32; i++) {
                    double angle = Math.PI * 2 * i / 32 - Math.PI / 2;
                    float radius = i % 4 == 0 || i % 4 == 3 ? 9 : 7.3f;
                    float x = 12 + (float) Math.cos(angle) * radius, y = 12 + (float) Math.sin(angle) * radius;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.close(); circle(p, 12, 12, 3); break;
            case GLOBE:
                circle(p, 12, 12, 8.5f); p.addOval(new RectF(8, 3.5f, 16, 20.5f), Path.Direction.CW);
                line(p, 3.5f, 12, 20.5f, 12); break;
            case UP:
                line(p, 12, 20, 12, 4); p.moveTo(5, 11); p.lineTo(12, 4); p.lineTo(19, 11); break;
            case DOWN:
                line(p, 12, 4, 12, 20); p.moveTo(5, 13); p.lineTo(12, 20); p.lineTo(19, 13); break;
            case LEFT:
                line(p, 20, 12, 4, 12); p.moveTo(11, 5); p.lineTo(4, 12); p.lineTo(11, 19); break;
            case RIGHT:
                line(p, 4, 12, 20, 12); p.moveTo(13, 5); p.lineTo(20, 12); p.lineTo(13, 19); break;
            case CHEVRON_UP:
                p.moveTo(5, 15.5f); p.lineTo(12, 8.5f); p.lineTo(19, 15.5f); break;
            case CHEVRON_DOWN:
                p.moveTo(5, 8.5f); p.lineTo(12, 15.5f); p.lineTo(19, 8.5f); break;
            case CHEVRON_LEFT:
                p.moveTo(15.5f, 5); p.lineTo(8.5f, 12); p.lineTo(15.5f, 19); break;
            case CHEVRON_RIGHT:
                p.moveTo(8.5f, 5); p.lineTo(15.5f, 12); p.lineTo(8.5f, 19); break;
            case HIDE:
                round(p, 3.5f, 3.5f, 20.5f, 14, 1.7f);
                line(p, 7, 7.5f, 8, 7.5f); line(p, 11.5f, 7.5f, 12.5f, 7.5f); line(p, 16, 7.5f, 17, 7.5f);
                line(p, 8, 10.5f, 16, 10.5f); p.moveTo(8, 17); p.lineTo(12, 21); p.lineTo(16, 17); break;
            case BACKSPACE:
                p.moveTo(8, 5); p.lineTo(20.5f, 5); p.lineTo(20.5f, 19); p.lineTo(8, 19); p.lineTo(2.5f, 12); p.close();
                line(p, 11, 9, 17, 15); line(p, 17, 9, 11, 15); break;
            case SHIFT:
                p.moveTo(12, 3.5f); p.lineTo(21, 12); p.lineTo(16, 12); p.lineTo(16, 20);
                p.lineTo(8, 20); p.lineTo(8, 12); p.lineTo(3, 12); p.close(); break;
            case ENTER:
                p.moveTo(20, 5); p.lineTo(20, 14); p.lineTo(4, 14);
                p.moveTo(10, 8); p.lineTo(4, 14); p.lineTo(10, 20); break;
            case CLOSE:
                line(p, 5, 5, 19, 19); line(p, 19, 5, 5, 19); break;
            case IMAGE:
                round(p, 3.5f, 3.5f, 20.5f, 20.5f, 2); circle(p, 8, 8, 1.6f);
                p.moveTo(3.5f, 17); p.lineTo(10, 11); p.lineTo(14, 15); p.lineTo(16, 13); p.lineTo(20.5f, 17.5f); break;
            case SAVE:
                p.moveTo(4, 3.5f); p.lineTo(17, 3.5f); p.lineTo(20.5f, 7); p.lineTo(20.5f, 20.5f);
                p.lineTo(3.5f, 20.5f); p.lineTo(3.5f, 4); p.close();
                p.moveTo(8, 3.5f); p.lineTo(8, 9); p.lineTo(16, 9); p.lineTo(16, 3.5f);
                round(p, 7.5f, 13, 16.5f, 20.5f, .5f); break;
            case RESET:
                p.moveTo(5, 8); p.cubicTo(8, 2, 17, 2, 20, 8); p.cubicTo(24, 17, 12, 25, 5, 17);
                p.moveTo(5, 3.5f); p.lineTo(5, 8); p.lineTo(10, 8); break;
            case SUN:
                circle(p, 12, 12, 4);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    line(p, 12 + (float)Math.cos(a) * 7, 12 + (float)Math.sin(a) * 7,
                            12 + (float)Math.cos(a) * 9.5f, 12 + (float)Math.sin(a) * 9.5f);
                }
                break;
            case PALETTE:
                p.moveTo(12, 3.5f); p.cubicTo(2, 3.5f, 1, 14, 6, 18.5f); p.cubicTo(8.5f, 21, 13, 21.5f, 14, 19);
                p.cubicTo(15, 17, 11, 15.5f, 14.5f, 14); p.cubicTo(17, 13, 21, 15, 21, 10.5f);
                p.cubicTo(21, 6, 17, 3.5f, 12, 3.5f); p.close();
                circle(p, 7, 11, .8f); circle(p, 10, 7.5f, .8f); circle(p, 15, 7.5f, .8f); break;
            case STYLE:
                round(p, 3.5f, 5.5f, 20.5f, 20.5f, 4);
                p.moveTo(6, 16); p.quadTo(6, 18, 8, 18); p.lineTo(16, 18); p.quadTo(18, 18, 18, 16);
                p.moveTo(9, 3); p.lineTo(15, 3); break;
        }
        return p;
    }

    private static void line(Path path, float x1, float y1, float x2, float y2) {
        path.moveTo(x1, y1); path.lineTo(x2, y2);
    }
    private static void round(Path path, float left, float top, float right, float bottom, float radius) {
        path.addRoundRect(new RectF(left, top, right, bottom), radius, radius, Path.Direction.CW);
    }
    private static void circle(Path path, float x, float y, float radius) {
        path.addCircle(x, y, radius, Path.Direction.CW);
    }
}
