package app.conpocket;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Same wallpaper aspect placement for the editor and the live keyboard. */
final class KeyboardSurfaceDrawable extends Drawable {
    private final int color;private final Bitmap image;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private int alpha=255;
    KeyboardSurfaceDrawable(KeyboardTheme theme,Bitmap image){this.color=theme.surface;this.image=image;}
    @Override public void draw(Canvas canvas){
        paint.setColor(color);paint.setAlpha(android.graphics.Color.alpha(color)*alpha/255);canvas.drawRect(getBounds(),paint);
        if(image==null||image.isRecycled()||getBounds().isEmpty())return;
        float scale=Math.max(getBounds().width()/(float)image.getWidth(),getBounds().height()/(float)image.getHeight());
        float width=image.getWidth()*scale,height=image.getHeight()*scale;
        RectF target=new RectF(getBounds().exactCenterX()-width/2,getBounds().exactCenterY()-height/2,
                getBounds().exactCenterX()+width/2,getBounds().exactCenterY()+height/2);
        paint.setAlpha(alpha);canvas.save();canvas.clipRect(getBounds());canvas.drawBitmap(image,null,target,paint);canvas.restore();
    }
    @Override public void setAlpha(int value){alpha=Math.max(0,Math.min(255,value));invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
