package app.conpocket;

import android.app.Activity;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class SendCompositionTest {
    private StickerKeyboard service;private KeyboardPanel panel;private EditText editor;
    private final List<String> sent=new ArrayList<>();
    private void setup(int options){
        Activity activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        editor=new EditText(activity);editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);activity.setContentView(editor);editor.requestFocus();
        InputConnection nativeEditor=editor.onCreateInputConnection(new EditorInfo());assertNotNull(nativeEditor);
        service=Robolectric.buildService(StickerKeyboard.class).create().get();
        InputConnection connection=new InputConnectionWrapper(nativeEditor,false){
            @Override public boolean performEditorAction(int action){sent.add(editor.getText().toString());editor.setText("");return true;}
        };
        ReflectionHelpers.setField(service,"mStartedInputConnection",connection);
        EditorInfo info=new EditorInfo();info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;info.imeOptions=options;
        ReflectionHelpers.setField(service,"mInputEditorInfo",info);service.onCreateInputView();
        panel=ReflectionHelpers.getField(service,"panel");panel.configure(false,false,(options&EditorInfo.IME_FLAG_NO_ENTER_ACTION)!=0?"↵":"전송");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private View find(View view,String value){
        if(view instanceof TextView label&&value.contentEquals(label.getText()))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),value);if(result!=null)return result;}return null;
    }
    private void type(String keys){for(char key:keys.toCharArray()){String label=key==' '?"한국어   ␣":String.valueOf(key);View button=find(panel,label);assertNotNull(label,button);button.performClick();}}
    private void enter(){View button=find(panel,"전송");if(button==null)button=find(panel,"↵");assertNotNull(button);button.performClick();}
    @After public void finish(){if(service!=null)service.onDestroy();}
    @Test public void ownEnterThenImmediateNextMessageDoesNotReusePreviousWord(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㅊㅓㅅㅁㅜㄴㅈㅏㅇ ㅁㅏㅈㅣㅁㅏㄱ");assertEquals("첫문장 마지막",editor.getText().toString());
        enter();type("ㄴㅏ");assertEquals(Collections.singletonList("첫문장 마지막"),sent);assertEquals("나",editor.getText().toString());
        enter();type("ㄷㅏ");assertEquals(Arrays.asList("첫문장 마지막","나"),sent);assertEquals("다",editor.getText().toString());
    }
    @Test public void editorSendClearBeforeSelectionCallbackDoesNotResurrectTheOldWord(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㅁㅏㅈㅣㅁㅏㄱ");assertEquals("마지막",editor.getText().toString());
        // Chat editors can clear their native text before delivering selection/restart events.
        editor.setText("");type("ㄴㅏ");assertEquals("나",editor.getText().toString());
    }
    @Test public void staleSelectionAfterEnterDoesNotBreakTheNextKoreanSyllable(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㅁㅏㅈㅣㅁㅏㄱ");enter();type("ㄴ");
        // The empty-editor callback for the submitted message arrives after the next key.
        service.onUpdateSelection(3,3,0,0,-1,-1);type("ㅏ");assertEquals("나",editor.getText().toString());
    }
    @Test public void staleSelectionWithSameCursorAfterEnterDoesNotBreakNewComposition(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㄱㅏ");enter();type("ㄴ");
        service.onUpdateSelection(1,1,1,1,-1,-1);type("ㅏ");assertEquals("나",editor.getText().toString());
    }
    @Test public void nativeFinishNotificationDoesNotDuplicateCommittedPrefix(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㄱㅏ");service.getCurrentInputConnection().finishComposingText();
        service.onUpdateSelection(1,1,1,1,-1,-1);type("ㄴㅏ");assertEquals("가나",editor.getText().toString());
    }
    @Test public void newlineFlagKeepsTextAndStartsFreshCompositionWithoutSending(){
        setup(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_ENTER_ACTION);type("ㄱㅏ");enter();type("ㄴㅏ");
        assertTrue(sent.isEmpty());assertEquals("가\n나",editor.getText().toString());
    }
    @Test public void deletingAfterAnExternalClearDoesNotRestoreOldComposition(){
        setup(EditorInfo.IME_ACTION_SEND);type("ㅁㅏㅈㅣㅁㅏㄱ");editor.setText("");find(panel,"⌫").performClick();assertEquals("",editor.getText().toString());
    }
}
