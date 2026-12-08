package app.conpocket;

import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethod;
import android.widget.FrameLayout;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Multi Control exposes a hardware keyboard even when the user taps the phone. */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w360dp-h731dp-port-xxhdpi")
public class HardwareKeyboardVisibilityTest {
    private StickerKeyboard service;
    @Before public void setup() {
        service=Robolectric.buildService(StickerKeyboard.class).create().get();
        Settings.Secure.putInt(service.getContentResolver(),"show_ime_with_hard_keyboard",0);
        // Deliver the settings observer before simulating a visible IME window.
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @After public void close() { service.onDestroy(); }
    private void hardware(boolean connected) {
        Configuration config=new Configuration(service.getResources().getConfiguration());
        config.keyboard=connected?Configuration.KEYBOARD_QWERTY:Configuration.KEYBOARD_NOKEYS;
        config.hardKeyboardHidden=connected?Configuration.HARDKEYBOARDHIDDEN_NO:Configuration.HARDKEYBOARDHIDDEN_YES;
        config.keyboardHidden=connected?Configuration.KEYBOARDHIDDEN_NO:Configuration.KEYBOARDHIDDEN_YES;
        service.getResources().updateConfiguration(config,service.getResources().getDisplayMetrics());
    }
    private void pause(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(220));}
    private void repeatOpen(){
        assertFalse(service.onShowInputRequested(0,false));pause();
        assertFalse(service.onShowInputRequested(0,false));pause();
        assertTrue(service.onShowInputRequested(0,false));
    }
    @Test public void singleEditorRequestStaysHiddenEvenWhenMarkedExplicit() {
        hardware(true);
        assertFalse("A PC mouse click can arrive as explicit; it must not open the phone keyboard",
                service.onShowInputRequested(InputMethod.SHOW_EXPLICIT,false));
        assertFalse(service.onEvaluateInputViewShown());
    }
    @Test public void repeatedRequestsOpenButChangingEditorAndHidingResetTheGesture() {
        hardware(true);
        repeatOpen();assertTrue(service.onEvaluateInputViewShown());
        service.onStartInput(new android.view.inputmethod.EditorInfo(),false);
        assertFalse(service.onShowInputRequested(0,false));
        service.onFinishInputView(false);service.onWindowHidden();repeatOpen();
        service.onFinishInput();assertFalse(service.onShowInputRequested(0,false));
    }
    @Test public void duplicateRequestsConfigurationAndSlowClicksCannotOpenKeyboard() {
        hardware(true);
        for(int i=0;i<6;i++)assertFalse(service.onShowInputRequested(0,false));
        for(int i=0;i<5;i++){pause();assertFalse(service.onShowInputRequested(0,true));}
        for(int i=0;i<4;i++){
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
            assertFalse(service.onShowInputRequested(0,false));
        }
    }
    @Test @Config(sdk=34) public void realApi34ToolInformationSeparatesMouseFromFinger() {
        hardware(true);
        android.view.inputmethod.EditorInfo info=new android.view.inputmethod.EditorInfo();
        info.setInitialToolType(android.view.MotionEvent.TOOL_TYPE_MOUSE);
        service.onStartInput(info,false);
        assertFalse(service.onShowInputRequested(InputMethod.SHOW_EXPLICIT,false));
        service.onUpdateEditorToolType(android.view.MotionEvent.TOOL_TYPE_FINGER);
        assertTrue(service.onShowInputRequested(0,false));
        assertTrue(service.onEvaluateInputViewShown());
        service.onFinishInputView(false);service.onWindowHidden();
        service.onUpdateEditorToolType(android.view.MotionEvent.TOOL_TYPE_MOUSE);
        repeatOpen();
    }
    @Test @Config(sdk=34) public void staleFingerToolCannotOpenLaterMouseOrFocusRequest() {
        hardware(true);
        android.view.inputmethod.EditorInfo oldInfo=new android.view.inputmethod.EditorInfo();
        oldInfo.setInitialToolType(android.view.MotionEvent.TOOL_TYPE_FINGER);
        service.onStartInput(oldInfo,false);
        assertFalse("Retained initial metadata is not a new touch",service.onShowInputRequested(0,false));
        service.onUpdateEditorToolType(android.view.MotionEvent.TOOL_TYPE_FINGER);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertFalse(service.onShowInputRequested(0,false));
        service.onUpdateEditorToolType(android.view.MotionEvent.TOOL_TYPE_FINGER);
        service.onUpdateEditorToolType(android.view.MotionEvent.TOOL_TYPE_MOUSE);
        assertFalse(service.onShowInputRequested(0,false));
    }
    @Test public void normalPhoneFocusStillOpensWithoutExternalKeyboard() {
        hardware(false);assertTrue(service.onShowInputRequested(0,false));
    }
    @Test public void openedSessionSurvivesConfigurationButHidingRevokesIt(){
        hardware(true);repeatOpen();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertTrue(service.onShowInputRequested(0,true));
        service.onFinishInputView(false); // Views may finish without the window hiding.
        assertTrue(service.onShowInputRequested(0,true));
        service.onWindowHidden();assertFalse(service.onShowInputRequested(0,false));
    }
    @Test public void physicalTypingClearsAnUnfinishedRepeatGesture(){
        hardware(true);assertFalse(service.onShowInputRequested(0,false));pause();
        assertFalse(service.onShowInputRequested(0,false));
        service.onKeyDown(android.view.KeyEvent.KEYCODE_A,new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_A));
        pause();repeatOpen();
    }
    @Test public void explicitForceAndSystemAlwaysShowPreferenceRemainAvailable(){
        hardware(true);assertTrue(service.onShowInputRequested(InputMethod.SHOW_FORCED,false));
        service.onWindowHidden();
        Settings.Secure.putInt(service.getContentResolver(),"show_ime_with_hard_keyboard",1);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(service.onShowInputRequested(0,false));
    }
    @Test public void connectHideAndReopenKeepRealKeyboardFrameVisibleOnlyWhileRequested() {
        ReflectionHelpers.setField(service,"mWindowVisible",true);
        for(boolean connected:new boolean[]{false,true,true,false,true}) {
            hardware(connected);
            if(connected)repeatOpen();
            ReflectionHelpers.setField(service,"mShowInputRequested",true);
            service.updateInputViewShown();
            FrameLayout input=ReflectionHelpers.getField(service,"mInputFrame");
            assertEquals("Requested input must contain a visible keyboard, not an empty IME area",View.VISIBLE,input.getVisibility());
            assertTrue(input.getChildCount()>0);
            android.view.inputmethod.EditorInfo info=new android.view.inputmethod.EditorInfo();
            info.inputType=android.text.InputType.TYPE_CLASS_TEXT;
            service.onStartInputView(info,false);
            View host=input.getChildAt(0);
            host.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2193,View.MeasureSpec.AT_MOST));
            host.layout(0,0,host.getMeasuredWidth(),host.getMeasuredHeight());
            KeyboardPanel panel=ReflectionHelpers.getField(service,"panel");
            assertEquals(882,panel.getHeight());assertEquals(host.getHeight(),panel.getBottom());
            if(connected){
                service.onStartInput(info,false);
                assertEquals("New mouse/unknown editor must not reuse an authorized visible frame",View.GONE,input.getVisibility());
            }
            ReflectionHelpers.setField(service,"mShowInputRequested",false);
            service.updateInputViewShown();assertEquals(View.GONE,input.getVisibility());
            service.onFinishInputView(false);
            service.onWindowHidden();
            View decor=service.getWindow().getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2193,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,1080,2193);
            InputMethodService.Insets insets=new InputMethodService.Insets();
            service.onComputeInsets(insets);
            assertEquals("A hidden keyboard must reserve no input area",2193,insets.contentTopInsets);
            assertEquals(2193,insets.visibleTopInsets);
            assertTrue(insets.touchableRegion.isEmpty());
        }
    }
}
