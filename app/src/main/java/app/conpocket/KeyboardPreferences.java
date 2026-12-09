package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;

/** Keyboard behavior settings are separate from themes and saved macro content. */
public final class KeyboardPreferences {
    public enum Toggle {
        NUMBER_ROW, CURSOR_KEYS, CLIPBOARD_TAB, STICKER_TAB,
        VIBRATION, SOUND, KEY_POPUP, LANDSCAPE_SPLIT
    }

    private final SharedPreferences preferences;

    public KeyboardPreferences(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE);
    }

    public KoreanLayout.Type layout(boolean landscape) {
        try {
            return KoreanLayout.Type.valueOf(preferences.getString(orientation("layout", landscape), "DUBEOL"));
        } catch (IllegalArgumentException | ClassCastException invalid) {
            return KoreanLayout.Type.DUBEOL;
        }
    }

    public void setLayout(boolean landscape, KoreanLayout.Type type) {
        if (type == null) throw new IllegalArgumentException("자판 종류를 선택해 주세요.");
        preferences.edit().putString(orientation("layout", landscape), type.name()).apply();
    }

    public boolean enabled(Toggle toggle) {
        boolean defaultValue = toggle == Toggle.NUMBER_ROW || toggle == Toggle.CURSOR_KEYS
                || toggle == Toggle.CLIPBOARD_TAB || toggle == Toggle.STICKER_TAB;
        return preferences.getBoolean("toggle_" + toggle.name(), defaultValue);
    }

    public void setEnabled(Toggle toggle, boolean enabled) {
        preferences.edit().putBoolean("toggle_" + toggle.name(), enabled).apply();
    }

    boolean hardwareKorean() { return preferences.getBoolean("hardware_korean", true); }
    void setHardwareKorean(boolean value) { preferences.edit().putBoolean("hardware_korean", value).apply(); }

    public int heightPercent(boolean landscape) {
        return clampHeight(preferences.getInt(orientation("height", landscape), 100));
    }

    public void setHeightPercent(boolean landscape, int percent) {
        preferences.edit().putInt(orientation("height", landscape), clampHeight(percent)).apply();
    }

    public String timePattern() { return pattern("time_pattern", DateTimeShortcuts.DEFAULT_TIME); }
    public String datePattern() { return pattern("date_pattern", DateTimeShortcuts.DEFAULT_DATE); }

    public void setTimePattern(String pattern) { setPattern("time_pattern", pattern); }
    public void setDatePattern(String pattern) { setPattern("date_pattern", pattern); }

    private String pattern(String key, String fallback) {
        try {
            String stored = preferences.getString(key, fallback);
            return DateTimeShortcuts.valid(stored) ? stored : fallback;
        } catch (ClassCastException invalid) { return fallback; }
    }

    private void setPattern(String key, String pattern) {
        if (!DateTimeShortcuts.valid(pattern)) throw new IllegalArgumentException("날짜·시간 형식을 확인해 주세요.");
        preferences.edit().putString(key, pattern).apply();
    }

    private static int clampHeight(int percent) { return Math.max(70, Math.min(130, percent)); }
    private static String orientation(String key, boolean landscape) {
        return key + (landscape ? "_landscape" : "_portrait");
    }
}
