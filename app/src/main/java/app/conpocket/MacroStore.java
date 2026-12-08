package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.IOException;

final class MacroStore {
    static final int COUNT = 12;
    static final int PER_NUMBER = 3;
    private final SharedPreferences preferences;
    private final Context context;
    static final class Slot {
        final int index;
        final String label, text, file;
        Slot(int index, String label, String text, String file) {
            this.index = index; this.label = label; this.text = text; this.file = file;
        }
        boolean isImage() { return !file.isEmpty(); }
        boolean isEmpty() { return text.isEmpty() && file.isEmpty(); }
        String title() { return label.isEmpty() ? "매크로 " + (index + 1) : label; }
    }
    MacroStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE);
    }
    Slot get(int index) {
        if (index < 0 || index >= COUNT) throw new IllegalArgumentException("Invalid macro slot");
        return new Slot(index, preferences.getString("label_" + index, ""),
                preferences.getString("text_" + index, ""), preferences.getString("image_" + index, ""));
    }
    void save(int index, String label, String text, String file) {
        get(index);
        preferences.edit().putString("label_" + index, label.trim())
                .putString("text_" + index, file.isEmpty() ? text : "")
                .putString("image_" + index, file).apply();
    }
    StickerStore.Sticker image(Slot slot) throws IOException {
        return new StickerStore(context).resolve(new Uri.Builder().scheme("content")
                .authority(StickerStore.AUTHORITY).appendPath("stickers").appendPath(slot.file).build());
    }
    KeyboardTheme theme() { return new ThemeStore(context).current(); }
    void setTheme(String id) { new ThemeStore(context).selectPreset(id); }
    Slot getNumber(char digit, int index) {
        checkNumber(digit, index);
        String prefix = "digit_" + digit + "_" + index;
        return new Slot(index, preferences.getString(prefix + "_label", ""),
                preferences.getString(prefix + "_text", ""), "");
    }
    void saveNumber(char digit, int index, String label, String text) {
        checkNumber(digit, index);
        String prefix = "digit_" + digit + "_" + index;
        preferences.edit().putString(prefix + "_label", label.trim()).putString(prefix + "_text", text).apply();
    }
    private void checkNumber(char digit, int index) {
        if (digit < '0' || digit > '9' || index < 0 || index >= PER_NUMBER) throw new IllegalArgumentException("Invalid numeric macro");
    }
}
