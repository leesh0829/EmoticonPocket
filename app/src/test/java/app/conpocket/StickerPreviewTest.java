package app.conpocket;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w360dp-h731dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class StickerPreviewTest {
    private Activity activity;
    private FrameLayout host;

    @Before public void setup() {
        activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        host=new FrameLayout(activity);
        activity.setContentView(host);
    }

    private StickerStore.Sticker picture(String suffix,int color) throws Exception {
        File file=File.createTempFile("preview-",suffix,activity.getFilesDir());
        Bitmap bitmap=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        try(FileOutputStream out=new FileOutputStream(file)) {
            assertTrue(bitmap.compress(suffix.equals(".webp")?Bitmap.CompressFormat.WEBP:Bitmap.CompressFormat.PNG,100,out));
        }
        bitmap.recycle();
        return new StickerStore.Sticker(file,file.getName(),suffix.equals(".webp")?"image/webp":"image/png");
    }

    private StickerStore.Sticker gif() throws Exception {
        File file=File.createTempFile("preview-",".gif",activity.getFilesDir());
        Files.write(file.toPath(),Base64.getDecoder().decode("R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBCgABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7"));
        return new StickerStore.Sticker(file,"animated","image/gif");
    }

    private void await(String message,BooleanSupplier ready) {
        long end=System.nanoTime()+5_000_000_000L;
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if(ready.getAsBoolean())return;
            LockSupport.parkNanos(1_000_000);
        } while(System.nanoTime()<end);
        assertTrue(message,ready.getAsBoolean());
    }

    private ImageView attached() {
        ImageView image=new ImageView(activity);
        host.addView(image,new FrameLayout.LayoutParams(100,100));
        return image;
    }

    private void assertColor(ImageView image,int color) {
        assertTrue("Decoded image, not an error icon",image.getDrawable() instanceof BitmapDrawable);
        Bitmap copy=((BitmapDrawable)image.getDrawable()).getBitmap().copy(Bitmap.Config.ARGB_8888,false);
        int pixel=copy.getPixel(4,4);
        assertEquals(Color.red(color),Color.red(pixel),3);
        assertEquals(Color.green(color),Color.green(pixel),3);
        assertEquals(Color.blue(color),Color.blue(pixel),3);
        copy.recycle();
    }

    @Test public void measuringOrRebindingCompletedTileNeverClearsItsImage() throws Exception {
        StickerStore.Sticker sticker=picture(".png",Color.RED);
        ImageView image=attached();
        Ui.loadPreview(image,sticker);
        await("first preview completes",()->image.getDrawable()!=null);
        Drawable displayed=image.getDrawable();
        for(int measure=0;measure<20;measure++) {
            Ui.loadPreview(image,sticker);
            assertSame("GridView may bind a measured tile again before the next frame",displayed,image.getDrawable());
        }
        assertColor(image,Color.RED);
    }

    @Test public void decodedPreviewIsDeliveredWhileMeasuredTileIsDetached() throws Exception {
        ImageView measured=new ImageView(activity);
        Ui.loadPreview(measured,picture(".png",Color.GREEN));
        await("completion must not wait in a detached View.post queue",()->measured.getDrawable()!=null);
        assertColor(measured,Color.GREEN);
        host.addView(measured,new FrameLayout.LayoutParams(100,100));
        assertColor(measured,Color.GREEN);
    }

    @Test public void nativePngGifAndWebpDecodeWithoutChangingOriginalBytes() throws Exception {
        for(StickerStore.Sticker sticker:Arrays.asList(picture(".png",Color.RED),gif(),picture(".webp",Color.BLUE))) {
            byte[] original=Files.readAllBytes(sticker.file.toPath());
            ImageView image=attached();
            Ui.loadPreview(image,sticker);
            await(sticker.mime,()->image.getDrawable()!=null);
            assertEquals(8,image.getDrawable().getIntrinsicWidth());
            if(sticker.mime.equals("image/gif")) {
                assertTrue(image.getDrawable() instanceof AnimatedImageDrawable);
                assertTrue(((AnimatedImageDrawable)image.getDrawable()).isRunning());
            } else assertColor(image,sticker.mime.equals("image/png")?Color.RED:Color.BLUE);
            assertArrayEquals(original,Files.readAllBytes(sticker.file.toPath()));
        }
    }

    @Test public void recyclingDetachedTileOnlyDisplaysItsLatestRequest() throws Exception {
        ImageView image=new ImageView(activity);
        StickerStore.Sticker first=picture(".png",Color.RED),last=picture(".png",Color.BLUE);
        for(int bind=0;bind<40;bind++)Ui.loadPreview(image,bind%2==0?first:last);
        await("latest preview completes before attachment",()->image.getDrawable()!=null);
        host.addView(image,new FrameLayout.LayoutParams(100,100));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertColor(image,Color.BLUE);
    }

    @Test public void sameAnimatedFileUsesIndependentPlaybackForEachTile() throws Exception {
        StickerStore.Sticker sticker=gif();
        ImageView first=attached(),second=attached();
        Ui.loadPreview(first,sticker);Ui.loadPreview(second,sticker);
        await("both animations decode",()->first.getDrawable()!=null&&second.getDrawable()!=null);
        assertTrue(first.getDrawable() instanceof AnimatedImageDrawable);
        assertTrue(second.getDrawable() instanceof AnimatedImageDrawable);
        assertNotSame(first.getDrawable(),second.getDrawable());
        Ui.stop(first);
        assertFalse(((AnimatedImageDrawable)first.getDrawable()).isRunning());
        assertTrue(((AnimatedImageDrawable)second.getDrawable()).isRunning());
    }

    @Test public void unreadableDetachedPreviewShowsAnErrorInsteadOfStayingBlank() throws Exception {
        File missing=new File(activity.getFilesDir(),"missing.png");
        ImageView image=new ImageView(activity);
        Ui.loadPreview(image,new StickerStore.Sticker(missing,"missing","image/png"));
        await("failed decode has a visible fallback",()->image.getDrawable()!=null);
    }

    @Test public void imageOnlyAdapterPreservesReadyPreviewAndUnsupportedOpacity() throws Exception {
        StickerStore.Sticker sticker=picture(".png",Color.RED);
        StickerImageAdapter adapter=new StickerImageAdapter(activity,Arrays.asList(sticker),s->false,KeyboardTheme.ALL[0]);
        ImageView image=(ImageView)adapter.getView(0,null,host);
        host.addView(image);
        await("keyboard image loads",()->image.getDrawable()!=null);
        Drawable displayed=image.getDrawable();
        assertSame(image,adapter.getView(0,image,host));
        assertSame(displayed,image.getDrawable());
        assertEquals(0.4f,image.getAlpha(),0.001f);
        assertEquals(sticker.name,image.getContentDescription());
    }

    @Test public void scrollingThreeColumnGridRestoresFirstAndLastPreview() throws Exception {
        List<StickerStore.Sticker> stickers=new ArrayList<>();
        for(int i=0;i<18;i++)stickers.add(picture(".png",i%2==0?Color.RED:Color.BLUE));
        GridView grid=Ui.grid(activity);grid.setNumColumns(3);
        grid.setAdapter(new StickerImageAdapter(activity,stickers,s->true,KeyboardTheme.ALL[0]));
        host.addView(grid,new FrameLayout.LayoutParams(900,500));
        grid.measure(View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY));
        grid.layout(0,0,900,500);
        await("initial tile",()->grid.getChildCount()>0&&((ImageView)grid.getChildAt(0)).getDrawable()!=null);
        grid.setSelection(17);Shadows.shadowOf(Looper.getMainLooper()).idle();
        await("last tile after scrolling",()->grid.getLastVisiblePosition()==17&&((ImageView)grid.getChildAt(grid.getChildCount()-1)).getDrawable()!=null);
        assertColor((ImageView)grid.getChildAt(grid.getChildCount()-1),Color.BLUE);
        grid.setSelection(0);Shadows.shadowOf(Looper.getMainLooper()).idle();
        await("first tile restored",()->grid.getFirstVisiblePosition()==0&&((ImageView)grid.getChildAt(0)).getDrawable()!=null);
        ImageView first=(ImageView)grid.getChildAt(0);
        assertColor(first,Color.RED);
        Drawable displayed=first.getDrawable();
        grid.getAdapter().getView(0,first,grid);
        assertSame(displayed,first.getDrawable());
    }
}
