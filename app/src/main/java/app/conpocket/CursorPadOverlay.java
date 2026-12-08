package app.conpocket;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Drawing-only overlay leaves the original Space pointer captured by its key. */
final class CursorPadOverlay extends Drawable {
    private final KeyboardTheme theme;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    CursorPadOverlay(KeyboardTheme theme) { this.theme = theme; }
    @Override public void draw(Canvas canvas) {
        paint.setColor(theme.surface); paint.setAlpha(225); canvas.drawRect(getBounds(), paint);
        paint.setColor(theme.ink); paint.setAlpha(255); paint.setTextAlign(Paint.Align.CENTER);
        float scale = getBounds().width() / 1080f;
        paint.setTextSize(48 * scale);
        float x = getBounds().exactCenterX(), y = getBounds().exactCenterY();
        canvas.drawText("↔  커서 이동  ↕", x, y + 22 * scale, paint);
        paint.setTextSize(30 * scale);
        canvas.drawText("손가락을 움직이고 떼면 종료", x, y + 80 * scale, paint);
    }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
