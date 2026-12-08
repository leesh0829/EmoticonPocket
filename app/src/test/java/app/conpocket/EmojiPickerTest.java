package app.conpocket;

import android.app.Activity;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.PopupWindow;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w360dp-h731dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EmojiPickerTest {
    private final KeyboardFeatureTest.Recorder recorder=new KeyboardFeatureTest.Recorder();
    private KeyboardPanel panel() {
        Activity activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        KeyboardPanel panel=new KeyboardPanel(activity,recorder);
        activity.setContentView(panel);panel.configure(false,false,"↵");
        measure(panel);return panel;
    }
    private void measure(View view){
        view.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2193,View.MeasureSpec.AT_MOST));
        view.layout(0,0,view.getMeasuredWidth(),view.getMeasuredHeight());
    }
    private View find(View root,String value){
        if(value.equals(root.getContentDescription()) || root instanceof TextView text && value.contentEquals(text.getText()))return root;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View child=find(group.getChildAt(i),value);if(child!=null)return child;
        }
        return null;
    }
    private void touch(View source,int action,float x,float y){
        int[] origin=new int[2];source.getLocationOnScreen(origin);
        MotionEvent event=MotionEvent.obtain(0,android.os.SystemClock.uptimeMillis(),action,x+origin[0],y+origin[1],0);
        event.offsetLocation(-origin[0],-origin[1]);
        source.dispatchTouchEvent(event);event.recycle();
    }
    private PopupWindow hold(View key){
        touch(key,MotionEvent.ACTION_DOWN,key.getWidth()/2f,key.getHeight()/2f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        PopupWindow window=Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        assertNotNull(window);assertTrue(window.isShowing());return window;
    }
    private void release(View source,View target){
        int[] a=new int[2],b=new int[2];source.getLocationOnScreen(a);target.getLocationOnScreen(b);
        touch(source,MotionEvent.ACTION_UP,b[0]+target.getWidth()/2f-a[0],b[1]+target.getHeight()/2f-a[1]);
    }
    private GridView openEmoji(KeyboardPanel panel){
        View key=find(panel,",");PopupWindow popup=hold(key);
        View smile=find(popup.getContentView(),"☺");assertNotNull(smile);
        assertEquals("",recorder.text.toString());release(key,smile);measure(panel);
        assertEquals("Opening the picker must not type a smile glyph", "",recorder.text.toString());
        GridView grid=(GridView)find(panel,"이모지 목록");assertNotNull(grid);return grid;
    }
    private void choose(GridView grid,String value){
        for(int i=0;i<grid.getAdapter().getCount();i++)if(value.equals(grid.getAdapter().getItem(i))){
            grid.performItemClick(grid.getAdapter().getView(i,null,grid),i,grid.getAdapter().getItemId(i));return;
        }
        fail("Missing emoji "+value);
    }
    private void save(View view,String file) throws Exception {
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(view.getWidth(),view.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        try(java.io.FileOutputStream output=new java.io.FileOutputStream(file)){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output);}
        bitmap.recycle();
    }
    @Test public void punctuationShortcutLabelsAreCompleteAndShareOneFooterRow() throws Exception {
        KeyboardPanel panel=panel();
        for(String punctuation:new String[]{",","."}){
            View key=find(panel,punctuation);PopupWindow popup=hold(key);int row=-1;
            for(String name:new String[]{".com","현재시각","현재날짜"}){
                TextView label=(TextView)find(popup.getContentView(),name);assertNotNull(label);
                assertNotNull(label.getLayout());
                for(int line=0;line<label.getLayout().getLineCount();line++)assertEquals(name,0,label.getLayout().getEllipsisCount(line));
                assertTrue(name,label.getPaint().measureText(name)<=label.getWidth()-label.getPaddingLeft()-label.getPaddingRight()+1);
                int[] point=new int[2];label.getLocationOnScreen(point);if(row<0)row=point[1];else assertEquals(row,point[1]);
            }
            if(punctuation.equals(","))save(popup.getContentView(),"/tmp/conpocket-popup-0.12.png");
            touch(key,MotionEvent.ACTION_CANCEL,0,0);
        }
        assertEquals("",recorder.text.toString());
    }
    @Test public void smileReleaseOpensCategoriesAndInsertsCompleteEmojiSequences() throws Exception {
        KeyboardPanel panel=panel();GridView grid=openEmoji(panel);save(panel,"/tmp/conpocket-emoji-0.12.png");choose(grid,"😀");
        assertEquals("😀",recorder.text.toString());
        find(panel,"이모지 분류: 기호").performClick();grid=(GridView)find(panel,"이모지 목록");choose(grid,"❤️");
        assertEquals("😀❤️",recorder.text.toString());
        find(panel,"이모지 분류: 최근").performClick();grid=(GridView)find(panel,"이모지 목록");
        assertEquals("❤️",grid.getAdapter().getItem(0));assertEquals("😀",grid.getAdapter().getItem(1));
        find(panel,"문자 입력").performClick();measure(panel);assertNotNull(find(panel,"ㅂ"));assertEquals(882,panel.getHeight());
    }
    @Test public void emojiOpenedFromSearchEditsOnlyLocalQuery(){
        KeyboardPanel panel=panel();find(panel,"이모티콘").performClick();find(panel,"이모티콘 검색").performClick();measure(panel);
        choose(openEmoji(panel),"😀");assertEquals("",recorder.text.toString());
        find(panel,"문자 입력").performClick();measure(panel);
        assertEquals("😀",((TextView)find(panel,"이모티콘 검색어")).getText().toString());
    }
    @Test public void cancellingSmileHoldDoesNotOpenPickerOrInsertText(){
        KeyboardPanel panel=panel();View key=find(panel,",");hold(key);
        touch(key,MotionEvent.ACTION_CANCEL,0,0);
        assertNull(find(panel,"이모지 목록"));assertEquals("",recorder.text.toString());
    }
}
