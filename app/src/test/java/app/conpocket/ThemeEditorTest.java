package app.conpocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w360dp-h731dp-xxhdpi")
public class ThemeEditorTest {
    private View desc(View root,String label){
        if(label.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View found=desc(group.getChildAt(i),label);if(found!=null)return found;}
        return null;
    }
    private View text(View root,String value){
        if(root instanceof TextView label && value.contentEquals(label.getText()))return root;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View found=text(group.getChildAt(i),value);if(found!=null)return found;}
        return null;
    }
    private TextView printed(View root,String symbol){
        if(root instanceof TextView label && symbol.contentEquals(label.getText())){
            if(!(label.getText() instanceof android.text.Spanned span)||span.getSpans(0,span.length(),android.text.style.ReplacementSpan.class).length==0)return label;
        }
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){TextView result=printed(group.getChildAt(i),symbol);if(result!=null)return result;}
        return null;
    }
    private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private View root(Activity activity){return activity.getWindow().getDecorView();}
    private void click(Activity activity,String label){View view=desc(root(activity),label);assertNotNull(label,view);view.performClick();idle();}
    private void save(Activity activity,String name){
        click(activity,"테마 저장");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);
        EditText input=(EditText)desc(dialog.getWindow().getDecorView(),"테마 이름");assertNotNull(input);input.setText(name);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();idle();
    }
    private void chooseColor(Activity activity,KeyboardTheme.Role role,String hex,boolean confirm){
        click(activity,role.title+" 색상");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);
        EditText code=(EditText)desc(dialog.getWindow().getDecorView(),"색상 코드");
        assertNotNull(code);code.setText(hex);idle();dialog.getButton(confirm?AlertDialog.BUTTON_POSITIVE:AlertDialog.BUTTON_NEGATIVE).performClick();idle();
    }
    @Test public void colorHotspotChangesDraftAndSavePersistsAlpha() {
        ThemeEditorActivity activity=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        int original=new ThemeStore(activity).current().key;
        chooseColor(activity,KeyboardTheme.Role.KEY,"7F123456",true);
        assertEquals(original,new ThemeStore(activity).current().key);
        save(activity,"테스트 테마");assertEquals(0x7F123456,new ThemeStore(activity).current().key);
    }
    @Test public void cancelledColorEditAndActivityBackPreserveActiveTheme() {
        ActivityController<ThemeEditorActivity> controller=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible();
        ThemeEditorActivity activity=controller.get();idle();int original=new ThemeStore(activity).current().ink;
        chooseColor(activity,KeyboardTheme.Role.KEY_TEXT,"FFAB1456",false);
        save(activity,"테스트 테마");assertEquals(original,new ThemeStore(activity).current().ink);
        controller=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible();activity=controller.get();idle();
        chooseColor(activity,KeyboardTheme.Role.KEY_TEXT,"FFAB1456",true);activity.onBackPressed();
        assertEquals(original,new ThemeStore(activity).current().ink);
    }
    @Test public void styleChoiceSurvivesRecreationWithoutPrematureSave() {
        ActivityController<ThemeEditorActivity> controller=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible();
        ThemeEditorActivity activity=controller.get();idle();click(activity,"키캡 스타일 탭");click(activity,"키캡 스타일: 캡슐");
        assertEquals("rounded",new ThemeStore(activity).current().keycap);
        controller.recreate();activity=controller.get();idle();save(activity,"테스트 테마");
        assertEquals("pill",new ThemeStore(activity).current().keycap);
    }
    @Test public void seedSelectionProvidesCoordinatedPaletteChoices() {
        ThemeEditorActivity activity=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        click(activity,"기준 색상 선택");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        ((EditText)desc(dialog.getWindow().getDecorView(),"색상 코드")).setText("FFB53A70");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();idle();click(activity,"추천 테마 2");save(activity,"테스트 테마");
        KeyboardTheme saved=new ThemeStore(activity).current();assertEquals(0xFFB53A70,saved.seed);assertNotEquals(0xFFFFFFFF,saved.key);
    }
    @Test public void croppedWallpaperResultStaysDraftUntilSave() throws Exception {
        ThemeEditorActivity activity=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        String token=new WallpaperStore(activity).save(Bitmap.createBitmap(1080,882,Bitmap.Config.ARGB_8888));
        activity.onActivityResult(ThemeEditorActivity.CROP_BACKGROUND,Activity.RESULT_OK,new Intent().putExtra(WallpaperCropActivity.EXTRA_WALLPAPER,token));idle();
        assertEquals("",new ThemeStore(activity).current().wallpaper);
        save(activity,"테스트 테마");assertEquals(token,new ThemeStore(activity).current().wallpaper);
    }
    @Test public void savedThemesCanBeNamedAndSelectedIndependently() {
        ThemeEditorActivity first=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        chooseColor(first,KeyboardTheme.Role.KEY,"FFB52C62",true);save(first,"장미");
        ThemeEditorActivity second=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        chooseColor(second,KeyboardTheme.Role.KEY,"FF276184",true);save(second,"바다");
        ThemeStore store=new ThemeStore(second);assertEquals(2,store.listSaved().size());
        ThemeGalleryActivity gallery=Robolectric.buildActivity(ThemeGalleryActivity.class).setup().visible().get();idle();
        click(gallery,"테마 적용: 장미");assertEquals(0xFFB52C62,new ThemeStore(gallery).current().key);
        assertNotNull(text(root(gallery),"바다"));
    }
    @Test public void savedCustomRoleCanResetToItsOriginalPalette() {
        ThemeEditorActivity first=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible().get();idle();
        chooseColor(first,KeyboardTheme.Role.KEY,"FFB52C62",true);save(first,"나의 색");
        String id=new ThemeStore(first).listSaved().get(0).id;
        ThemeEditorActivity reopened=Robolectric.buildActivity(ThemeEditorActivity.class,new Intent().putExtra(ThemeEditorActivity.EXTRA_THEME_ID,id)).setup().visible().get();idle();
        click(reopened,KeyboardTheme.Role.KEY.title+" 색상");AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();picker.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();idle();
        save(reopened,"나의 색");assertEquals(1,new ThemeStore(reopened).listSaved().size());assertEquals(0xFFFFFFFF,new ThemeStore(reopened).current().key);
    }
    @Test public void cancellingEditorReclaimsOnlyUnreferencedCroppedDrafts() throws Exception {
        ActivityController<ThemeEditorActivity> controller=Robolectric.buildActivity(ThemeEditorActivity.class).setup().visible();ThemeEditorActivity activity=controller.get();idle();
        WallpaperStore images=new WallpaperStore(activity);String kept=images.save(Bitmap.createBitmap(1080,882,Bitmap.Config.ARGB_8888));
        new ThemeStore(activity).saveNamed("사진 테마",KeyboardTheme.find("light").withWallpaper(kept));
        String discarded=images.save(Bitmap.createBitmap(1080,882,Bitmap.Config.ARGB_8888));
        activity.onActivityResult(ThemeEditorActivity.CROP_BACKGROUND,Activity.RESULT_OK,new Intent().putExtra(WallpaperCropActivity.EXTRA_WALLPAPER,discarded));
        activity.onBackPressed();controller.pause().stop().destroy();
        assertFalse(images.resolve(discarded).exists());assertNotNull(images.read(kept));
    }
    @Test public void updatingNamedThemeReclaimsReplacedWallpaper() throws Exception {
        android.content.Context context=org.robolectric.RuntimeEnvironment.getApplication();WallpaperStore images=new WallpaperStore(context);
        String old=images.save(Bitmap.createBitmap(1080,882,Bitmap.Config.ARGB_8888));ThemeStore themes=new ThemeStore(context);
        String id=themes.saveNamed("写真",KeyboardTheme.find("light").withWallpaper(old),KeyboardTheme.find("light"));
        ActivityController<ThemeEditorActivity> controller=Robolectric.buildActivity(ThemeEditorActivity.class,new Intent().putExtra(ThemeEditorActivity.EXTRA_THEME_ID,id)).setup().visible();
        ThemeEditorActivity activity=controller.get();idle();String replacement=images.save(Bitmap.createBitmap(1080,882,Bitmap.Config.ARGB_8888));
        activity.onActivityResult(ThemeEditorActivity.CROP_BACKGROUND,Activity.RESULT_OK,new Intent().putExtra(WallpaperCropActivity.EXTRA_WALLPAPER,replacement));
        save(activity,"사진");controller.pause().stop().destroy();assertFalse(images.resolve(old).exists());assertNotNull(images.read(replacement));
    }
    @Test public void printedSymbolKeysKeepTheirGlyphsAndInputValues() {
        Activity activity=Robolectric.buildActivity(Activity.class).setup().visible().get();KeyboardFeatureTest.Recorder output=new KeyboardFeatureTest.Recorder();
        KeyboardPanel panel=new KeyboardPanel(activity,output);activity.setContentView(panel);panel.configure(false,false,"↵");idle();text(panel,"!#1").performClick();idle();
        for(String symbol:new String[]{"<",">","×"}){TextView key=printed(panel,symbol);assertNotNull(key);
            if(key.getText() instanceof android.text.Spanned span)assertEquals(0,span.getSpans(0,span.length(),android.text.style.ReplacementSpan.class).length);
            key.performClick();}
        assertEquals("<>×",output.text.toString());
    }
    @Test public void runtimeUsesCustomFunctionToolbarAndOrdinaryLabelColors() {
        Activity activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        new ThemeStore(activity).save(KeyboardTheme.find("light").withColor(KeyboardTheme.Role.FUNCTION_TEXT,0xFFAF2255)
                .withColor(KeyboardTheme.Role.TOOLBAR_TEXT,0xFF116644).withColor(KeyboardTheme.Role.KEY_TEXT,0xFF2233BB));
        KeyboardPanel panel=new KeyboardPanel(activity,new KeyboardFeatureTest.Recorder());activity.setContentView(panel);panel.configure(false,false,"↵");idle();
        assertEquals(0xFFAF2255,((TextView)text(panel,"한/영")).getCurrentTextColor());
        assertEquals(0xFF2233BB,((TextView)text(panel,"ㅂ")).getCurrentTextColor());
        TextView clipboard=(TextView)desc(panel,"클립보드");assertEquals(0xFF116644,clipboard.getCurrentTextColor());
        assertTrue(clipboard.getText() instanceof android.text.Spanned);
        assertTrue(((android.text.Spanned)clipboard.getText()).getSpans(0,clipboard.length(),android.text.style.ReplacementSpan.class).length>0);
    }
}
