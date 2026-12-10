package app.conpocket;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w360dp-h731dp-xxhdpi")
public class StickerBrowserTest {
    private final Recorder recorder = new Recorder();
    private Activity activity;
    private KeyboardPanel panel;
    private List<StickerStore.Sticker> stickers;
    private void setup() throws Exception {
        activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        panel=new KeyboardPanel(activity,recorder);
        FrameLayout host=new FrameLayout(activity);
        host.addView(panel,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.BOTTOM));
        activity.setContentView(host); panel.configure(false,false,"↵");
        File directory=new File(activity.getFilesDir(),"stickers"); directory.mkdirs();
        stickers=new ArrayList<>();
        String[] names={"가나다","웃음","other"};
        for(int i=0;i<3;i++) {
            File file=new File(directory,String.format("%08d-1111-1111-1111-111111111111.png",i+1));
            try(FileOutputStream stream=new FileOutputStream(file)) {
                Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG,100,stream);
            }
            StickerStore.Sticker sticker=new StickerStore.Sticker(file,names[i],"image/png");
            new StickerStore(activity).rename(sticker,names[i]); stickers.add(sticker);
        }
        panel.setStickers(stickers,s->true); idle();
    }
    private void idle(){ Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)); }
    private View description(View view,String label){
        if(label.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View found=description(group.getChildAt(i),label); if(found!=null)return found;
        }
        return null;
    }
    private View text(View view,String value){
        if(view instanceof TextView label && value.contentEquals(label.getText()))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View found=text(group.getChildAt(i),value);if(found!=null)return found;
        }
        return null;
    }
    private GridView grid(View view){
        if(view instanceof GridView found)return found;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            GridView found=grid(group.getChildAt(i));if(found!=null)return found;
        }
        return null;
    }
    private void click(String label){View view=description(panel,label);assertNotNull(label,view);view.performClick();idle();}
    @Test public void toolbarUsesIconControlsAndSmartArrowActions() throws Exception {
        setup(); click("위: 줄 처음 또는 윗줄");click("아래: 줄 끝 또는 아랫줄");
        assertEquals(Arrays.asList(CursorNavigator.Direction.SMART_UP,CursorNavigator.Direction.SMART_DOWN),recorder.moves);
        click("클립보드");
        for(String label:new String[]{"문자 입력","전체선택","복사","잘라내기","붙여넣기","삭제","고정"}){
            View control=description(panel,label);assertNotNull(label,control);
            if(control instanceof TextView value)assertNotEquals(label,value.getText().toString());
        }
    }
    @Test public void toolbarOmitsCurrentTabAndSystemButtonsButKeepsOtherTabsReachable() throws Exception {
        setup();
        assertNull(description(panel,"문자 입력"));
        assertNotNull(description(panel,"이모티콘"));assertNotNull(description(panel,"클립보드"));
        assertNull(description(panel,"기존 키보드로 전환"));assertNull(description(panel,"키보드 닫기"));
        click("이모티콘");
        assertNull(description(panel,"이모티콘"));assertNotNull(description(panel,"문자 입력"));assertNotNull(description(panel,"클립보드"));
        assertNull(description(panel,"기존 키보드로 전환"));assertNull(description(panel,"키보드 닫기"));
        click("클립보드");
        assertNull(description(panel,"클립보드"));assertNotNull(description(panel,"문자 입력"));assertNotNull(description(panel,"이모티콘"));
        click("이모티콘");click("문자 입력");
        assertNotNull(text(panel,"ㅂ"));assertNull(description(panel,"문자 입력"));
    }
    @Test public void packTabsFilterImageOnlyGridAndAllTabRestoresAllItems() throws Exception {
        setup(); StickerPackStore packs=new StickerPackStore(activity);
        String id=packs.create("알파벳 이모티콘");
        packs.assign(id,Arrays.asList(stickers.get(0).file.getName(),stickers.get(1).file.getName()));
        click("이모티콘"); click("이모티콘 묶음: 알파벳 이모티콘");
        GridView grid=grid(panel);assertNotNull(grid);assertEquals(3,grid.getNumColumns());assertEquals(2,grid.getCount());
        assertNotNull(text(panel,"알파벳 이모티콘")); assertNull(text(grid,"가나다"));assertNull(text(grid,"웃음"));
        grid.performItemClick(grid.getChildAt(1),1,1);
        assertEquals(stickers.get(1).file,recorder.attached.get(0).file);
        click("모든 이모티콘");assertEquals(3,grid(panel).getCount());
    }
    @Test public void searchExpandsAndKoreanTypingNeverTouchesChat() throws Exception {
        setup();int collapsed=panel.getHeight();click("이모티콘");click("이모티콘 검색");
        assertTrue(panel.getHeight()>collapsed);
        text(panel,"ㄱ").performClick();text(panel,"ㅏ").performClick();idle();
        assertEquals("가",((TextView)description(panel,"이모티콘 검색어")).getText().toString());
        assertEquals(1,grid(panel).getCount());assertEquals("",recorder.text.toString());
        description(panel,"지우기, 길게 누르면 연속 삭제").performClick();idle();
        assertEquals("ㄱ",((TextView)description(panel,"이모티콘 검색어")).getText().toString());
        assertTrue(panel.closeSearch());idle();assertEquals(collapsed,panel.getHeight());
        assertFalse(panel.closeSearch());
    }
    @Test public void packSearchResultSelectsPackAndImageResultAttachesCorrectItem() throws Exception {
        setup();StickerPackStore packs=new StickerPackStore(activity);String id=packs.create("가방 이모티콘");
        packs.assign(id,Collections.singletonList(stickers.get(1).file.getName()));
        click("이모티콘");click("이모티콘 검색");
        text(panel,"ㄱ").performClick();text(panel,"ㅏ").performClick();idle();
        click("묶음 열기: 가방 이모티콘");assertNotNull(text(panel,"가방 이모티콘"));assertEquals(1,grid(panel).getCount());
        click("이모티콘 검색");text(panel,"ㄱ").performClick();text(panel,"ㅏ").performClick();idle();
        GridView grid=grid(panel);assertEquals(1,grid.getCount());grid.performItemClick(grid.getChildAt(0),0,0);idle();
        assertEquals(stickers.get(0).file,recorder.attached.get(0).file);
        assertEquals("",recorder.text.toString());assertFalse(panel.closeSearch());
    }
    @Test public void closingSearchWhileKeyIsHeldDoesNotLeakReleaseIntoChat() throws Exception {
        setup();int normalHeight=panel.getHeight();click("이모티콘");click("이모티콘 검색");
        View key=text(panel,"ㄱ");int[] point=new int[2],origin=new int[2];
        key.getLocationOnScreen(point);panel.getLocationOnScreen(origin);
        float x=point[0]+key.getWidth()/2f-origin[0],y=point[1]+key.getHeight()/2f-origin[1];
        android.view.MotionEvent down=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,x,y,0);
        panel.dispatchTouchEvent(down);down.recycle();
        assertTrue(panel.closeSearch());
        android.view.MotionEvent up=android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_UP,x,y,0);
        panel.dispatchTouchEvent(up);up.recycle();idle();
        assertEquals("",recorder.text.toString());assertEquals(normalHeight,panel.getHeight());
    }
    @Test public void localSearchCompositionSupportsMixedTextAndUnicodeBackspace() {
        SearchQuery query=new SearchQuery(); query.input('ㄱ',true);query.input('ㅏ',true);assertEquals("가",query.text());
        query.delete();assertEquals("ㄱ",query.text());query.input('ㅏ',true);query.append(" A😀");
        assertEquals("가 A😀",query.text());query.delete();assertEquals("가 A",query.text());
        query.clear();assertEquals("",query.text());
    }
    private static class Recorder extends KeyboardFeatureTest.Recorder {
        final List<StickerStore.Sticker> attached=new ArrayList<>();
        @Override public void attach(StickerStore.Sticker sticker){attached.add(sticker);}
    }
}
