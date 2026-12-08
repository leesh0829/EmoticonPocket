package app.conpocket;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w360dp-h731dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ThemeEditorRenderTest {
    private View find(View root,String description){
        if(description.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),description);if(result!=null)return result;}
        return null;
    }
    @Test public void portraitHotspotsAndBottomChoicesAreVisibleAndPreviewRenders() throws Exception {
        ThemeEditorActivity activity=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();View root=activity.getWindow().getDecorView();
        View preview=find(root,"키보드 테마 미리보기");Rect area=new Rect();assertTrue(preview.getGlobalVisibleRect(area));
        assertTrue("Preview needs room above the color tray",area.height()>700);
        for(KeyboardTheme.Role role:KeyboardTheme.Role.values()){
            View target=find(root,role.title+" 색상");assertNotNull(role.title,target);Rect bounds=new Rect();
            assertTrue(role.title,target.getGlobalVisibleRect(bounds));assertTrue(role.title,area.contains(bounds));
            assertTrue(role.title,bounds.width()>=120);assertTrue(role.title,bounds.height()>=120);
        }
        for(String label:new String[]{"테마 저장","기준 색상 선택","색상 탭","키캡 스타일 탭","키보드 배경 이미지"}){
            Rect visible=new Rect();assertTrue(label,find(root,label).getGlobalVisibleRect(visible));assertFalse(visible.isEmpty());
        }
        Bitmap bitmap=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(bitmap));
        assertNotEquals("Preview and tray have visible different surfaces",bitmap.getPixel(20,area.centerY()),bitmap.getPixel(root.getWidth()/2,root.getHeight()-100));
        try(FileOutputStream output=new FileOutputStream("/tmp/conpocket-theme-editor-0.7.png")){bitmap.compress(Bitmap.CompressFormat.PNG,100,output);}
    }
}
