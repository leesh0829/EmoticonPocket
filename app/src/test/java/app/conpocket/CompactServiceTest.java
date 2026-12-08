package app.conpocket;

import android.app.Activity;
import android.text.InputType;
import android.view.inputmethod.*;
import android.widget.EditText;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class CompactServiceTest {
    private StickerKeyboard service;private EditText editor;private KeyboardPanel.Listener keys;
    private final List<String> sent=new ArrayList<>();
    private void setup(KoreanLayout.Type type){
        Activity activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        new KeyboardPreferences(activity).setLayout(false,type);
        editor=new EditText(activity);editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);activity.setContentView(editor);editor.requestFocus();
        InputConnection nativeConnection=editor.onCreateInputConnection(new EditorInfo());
        service=Robolectric.buildService(StickerKeyboard.class).create().get();
        InputConnection connection=new InputConnectionWrapper(nativeConnection,false){
            @Override public boolean performEditorAction(int action){sent.add(editor.getText().toString());editor.setText("");return true;}
        };
        EditorInfo info=new EditorInfo();info.inputType=InputType.TYPE_CLASS_TEXT;info.imeOptions=EditorInfo.IME_ACTION_SEND;
        ReflectionHelpers.setField(service,"mStartedInputConnection",connection);ReflectionHelpers.setField(service,"mInputEditorInfo",info);
        service.onCreateInputView();KeyboardPanel panel=ReflectionHelpers.getField(service,"panel");panel.configure(false,false,"전송");
        keys=ReflectionHelpers.getField(panel,"listener");
    }
    private void press(String... tokens){for(String token:tokens)keys.koreanKey(token);}
    @After public void close(){if(service!=null)service.onDestroy();}
    @Test public void cheonjiinEngineEditsAreAppliedAtomicallyToNativeEditor(){
        setup(KoreanLayout.Type.CHEONJIIN);press("ㅅㅎ","ㅅㅎ","ㅣ","ㆍ","ㄴㄹ","ㄱㅋ","ㅡ","ㄴㄹ","ㄴㄹ");
        assertEquals("한글",editor.getText().toString());keys.enter();press("ㄱㅋ","ㅣ","ㆍ");
        assertEquals(Collections.singletonList("한글"),sent);assertEquals("가",editor.getText().toString());
    }
    @Test public void externalClearInvalidatesThePendingCycleBeforeTheNextCompactTap(){
        setup(KoreanLayout.Type.CHEONJIIN);press("ㄱㅋ");assertEquals("ㄱ",editor.getText().toString());
        editor.setText("");press("ㄱㅋ","ㅣ","ㆍ");assertEquals("가",editor.getText().toString());
    }
    @Test public void naratgeulStrokeAndTenseNeverBecomeLiteralText(){
        setup(KoreanLayout.Type.NARATGEUL);press("ㅇ","@stroke","ㅏㅓ","ㄴ","ㄱ","ㅡ","ㄹ");assertEquals("한글",editor.getText().toString());
    }
    @Test public void ordinarySpaceAndDeleteResetPendingCompactReplacement(){
        setup(KoreanLayout.Type.DANMOEUM);press("ㄱ");keys.input(' ',false);press("ㄱ");assertEquals("ㄱ ㄱ",editor.getText().toString());
        keys.backspace();press("ㄱ");assertEquals("ㄱ ㄱ",editor.getText().toString());
    }
    @Test public void compactSearchEditsCannotRewriteCommittedQueryPrefix(){
        SearchQuery query=new SearchQuery();query.append("tag ");KoreanKeyEngine engine=new KoreanKeyEngine(KoreanLayout.Type.CHEONJIIN);
        long time=1;for(String token:new String[]{"ㄱㅋ","ㄱㅋ","ㄱㅋ","ㅣ","ㆍ"})query.applyEdit(engine.press(token,time++));
        assertEquals("tag 까",query.text());query.finishComposition();engine.reset();query.applyEdit(engine.press("ㄴㄹ",++time));
        assertEquals("tag 까ㄴ",query.text());
    }
    @Test public void cheonjiinDeleteReversesOneStrokeAndCanContinueTheVowel(){
        setup(KoreanLayout.Type.CHEONJIIN);press("ㄱㅋ","ㅣ","ㆍ","ㆍ");
        assertEquals("갸",editor.getText().toString());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        keys.backspace();
        assertEquals("가",editor.getText().toString());press("ㆍ");
        assertEquals("갸",editor.getText().toString());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        press("ㄴㄹ");assertEquals("갼",editor.getText().toString());keys.backspace();
        assertEquals("갸",editor.getText().toString());keys.backspace();assertEquals("가",editor.getText().toString());
    }
    private android.view.View find(android.view.View root,String label){
        if(label.equals(root.getContentDescription()) || root instanceof android.widget.TextView text && label.contentEquals(text.getText()))return root;
        if(root instanceof android.view.ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            android.view.View found=find(group.getChildAt(i),label);if(found!=null)return found;
        }
        return null;
    }
    @Test public void localSearchDeletesAndContinuesCheonjiinStrokesWithoutEditingChat(){
        setup(KoreanLayout.Type.CHEONJIIN);
        KeyboardPanel panel=ReflectionHelpers.getField(service,"panel");
        find(panel,"이모티콘").performClick();find(panel,"이모티콘 검색").performClick();
        for(String token:new String[]{"ㄱㅋ","ㅣ","ㆍ","ㆍ"})find(panel,token).performClick();
        assertEquals("갸",((android.widget.TextView)find(panel,"이모티콘 검색어")).getText().toString());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        find(panel,"지우기, 길게 누르면 연속 삭제").performClick();
        assertEquals("가",((android.widget.TextView)find(panel,"이모티콘 검색어")).getText().toString());
        find(panel,"ㆍ").performClick();
        assertEquals("갸",((android.widget.TextView)find(panel,"이모티콘 검색어")).getText().toString());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        find(panel,"ㄴㄹ").performClick();
        assertEquals("갼",((android.widget.TextView)find(panel,"이모티콘 검색어")).getText().toString());
        find(panel,"지우기, 길게 누르면 연속 삭제").performClick();find(panel,"지우기, 길게 누르면 연속 삭제").performClick();
        assertEquals("가",((android.widget.TextView)find(panel,"이모티콘 검색어")).getText().toString());
        assertEquals("",editor.getText().toString());
    }
}
