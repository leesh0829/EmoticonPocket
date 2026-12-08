package app.conpocket;

import android.content.Context;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardPreferencesTest {
    private Context context;
    @Before public void reset() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void freshPreferencesPreserveKeyboardAndDisableOptionalFeedback() {
        KeyboardPreferences preferences = new KeyboardPreferences(context);
        assertEquals(KoreanLayout.Type.DUBEOL, preferences.layout(false));
        assertEquals(KoreanLayout.Type.DUBEOL, preferences.layout(true));
        for (KeyboardPreferences.Toggle toggle : new KeyboardPreferences.Toggle[]{
                KeyboardPreferences.Toggle.NUMBER_ROW, KeyboardPreferences.Toggle.CURSOR_KEYS,
                KeyboardPreferences.Toggle.CLIPBOARD_TAB, KeyboardPreferences.Toggle.STICKER_TAB}) {
            assertTrue(toggle.name(), preferences.enabled(toggle));
        }
        for (KeyboardPreferences.Toggle toggle : new KeyboardPreferences.Toggle[]{
                KeyboardPreferences.Toggle.VIBRATION, KeyboardPreferences.Toggle.SOUND,
                KeyboardPreferences.Toggle.KEY_POPUP, KeyboardPreferences.Toggle.LANDSCAPE_SPLIT}) {
            assertFalse(toggle.name(), preferences.enabled(toggle));
        }
        assertEquals(100, preferences.heightPercent(false));
        assertEquals(100, preferences.heightPercent(true));
    }

    @Test public void orientationChoicesAndTogglesSurviveRecreationIndependently() {
        KeyboardPreferences preferences = new KeyboardPreferences(context);
        preferences.setLayout(false, KoreanLayout.Type.CHEONJIIN_PLUS_CENTER);
        preferences.setLayout(true, KoreanLayout.Type.DANMOEUM);
        preferences.setHeightPercent(false, 85);
        preferences.setHeightPercent(true, 115);
        preferences.setEnabled(KeyboardPreferences.Toggle.NUMBER_ROW, false);
        preferences.setEnabled(KeyboardPreferences.Toggle.SOUND, true);
        KeyboardPreferences restored = new KeyboardPreferences(context);
        assertEquals(KoreanLayout.Type.CHEONJIIN_PLUS_CENTER, restored.layout(false));
        assertEquals(KoreanLayout.Type.DANMOEUM, restored.layout(true));
        assertEquals(85, restored.heightPercent(false));
        assertEquals(115, restored.heightPercent(true));
        assertFalse(restored.enabled(KeyboardPreferences.Toggle.NUMBER_ROW));
        assertTrue(restored.enabled(KeyboardPreferences.Toggle.SOUND));
        assertTrue(restored.enabled(KeyboardPreferences.Toggle.CURSOR_KEYS));
    }

    @Test public void heightIsClampedToUsableRange() {
        KeyboardPreferences preferences = new KeyboardPreferences(context);
        preferences.setHeightPercent(false, -100);
        preferences.setHeightPercent(true, 500);
        assertEquals(70, preferences.heightPercent(false));
        assertEquals(130, preferences.heightPercent(true));
    }

    @Test public void invalidPatternsCannotReplaceSavedPatterns() {
        KeyboardPreferences preferences = new KeyboardPreferences(context);
        preferences.setTimePattern("HH:mm:ss");
        preferences.setDatePattern("yyyy-MM-dd E");
        for (String bad : new String[]{"", "   ", "invalid[", "'unclosed", null}) {
            assertFalse(DateTimeShortcuts.valid(bad));
            try { preferences.setTimePattern(bad); fail("invalid time pattern accepted"); }
            catch (IllegalArgumentException expected) { }
            try { preferences.setDatePattern(bad); fail("invalid date pattern accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        KeyboardPreferences restored = new KeyboardPreferences(context);
        assertEquals("HH:mm:ss", restored.timePattern());
        assertEquals("yyyy-MM-dd E", restored.datePattern());
    }

    @Test public void koreanFormatsUseSuppliedInstantForAmPmAndNewYear() {
        ZonedDateTime evening = ZonedDateTime.of(2026, 12, 31, 23, 59, 58, 0, ZoneId.of("Asia/Seoul"));
        ZonedDateTime morning = evening.plusSeconds(2);
        assertEquals("오후 11시 59분 58초", DateTimeShortcuts.time(DateTimeShortcuts.DEFAULT_TIME, evening));
        assertEquals("오전 12시 00분 00초", DateTimeShortcuts.time(DateTimeShortcuts.DEFAULT_TIME, morning));
        assertEquals("2026년 12월 31일 목요일", DateTimeShortcuts.date(DateTimeShortcuts.DEFAULT_DATE, evening));
        assertEquals("2027년 01월 01일 금요일", DateTimeShortcuts.date(DateTimeShortcuts.DEFAULT_DATE, morning));
        assertEquals("2027-01-01 00:00", DateTimeShortcuts.date("yyyy-MM-dd HH:mm", morning));
        assertEquals("오전 12시 00분 00초", DateTimeShortcuts.time("'", morning));
        assertEquals("2027년 01월 01일 금요일", DateTimeShortcuts.date(null, morning));
    }

    @Test public void corruptSavedLayoutAndPatternsFallBackSafely() {
        context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE).edit()
                .putString("layout_portrait", "REMOVED_TYPE")
                .putString("time_pattern", "'").putString("date_pattern", "'").commit();
        KeyboardPreferences preferences = new KeyboardPreferences(context);
        assertEquals(KoreanLayout.Type.DUBEOL, preferences.layout(false));
        assertEquals(DateTimeShortcuts.DEFAULT_TIME, preferences.timePattern());
        assertEquals(DateTimeShortcuts.DEFAULT_DATE, preferences.datePattern());
    }

    @Test public void settingsControlsPersistChoicesAndRejectInvalidLivePattern() {
        KeyboardSettingsActivity activity = Robolectric.buildActivity(KeyboardSettingsActivity.class).setup().visible().get();
        View root = activity.findViewById(android.R.id.content);
        for (KeyboardPreferences.Toggle toggle : KeyboardPreferences.Toggle.values()) {
            CompoundButton control = root.findViewWithTag("keyboard.toggle." + toggle.name());
            assertNotNull(toggle.name(), control);
            boolean desired = !control.isChecked();
            control.setChecked(desired);
            assertEquals(desired, new KeyboardPreferences(context).enabled(toggle));
        }
        Spinner portrait = root.findViewWithTag("keyboard.layout.portrait");
        Spinner landscape = root.findViewWithTag("keyboard.layout.landscape");
        assertEquals(9, portrait.getCount()); assertEquals(9, landscape.getCount());
        portrait.setSelection(KoreanLayout.Type.NARATGEUL.ordinal());
        landscape.setSelection(KoreanLayout.Type.DANMOEUM.ordinal());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(KoreanLayout.Type.NARATGEUL, new KeyboardPreferences(context).layout(false));
        assertEquals(KoreanLayout.Type.DANMOEUM, new KeyboardPreferences(context).layout(true));
        SeekBar height = root.findViewWithTag("keyboard.height.portrait");
        height.setProgress(20);
        assertEquals(90, new KeyboardPreferences(context).heightPercent(false));
        EditText pattern = root.findViewWithTag("keyboard.pattern.time");
        pattern.setText("HH:mm:ss");
        assertNull(pattern.getError());
        assertEquals("HH:mm:ss", new KeyboardPreferences(context).timePattern());
        pattern.setText("'");
        assertNotNull(pattern.getError());
        assertEquals("HH:mm:ss", new KeyboardPreferences(context).timePattern());
    }
}
