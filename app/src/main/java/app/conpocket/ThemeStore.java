package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Stores active appearance and independent named snapshots; editor drafts remain in memory. */
final class ThemeStore {
    private static final String CUSTOM = "custom";
    private static final String PREFIX = "custom_theme_";
    private static final String SAVED = "named_themes_v1";
    private static final String ACTIVE_NAMED = "active_named_theme";
    private final SharedPreferences preferences;

    static final class SavedTheme {
        final String id, name;
        final KeyboardTheme theme, baseline;
        SavedTheme(String id, String name, KeyboardTheme theme, KeyboardTheme baseline) {
            this.id = id; this.name = name; this.theme = theme; this.baseline = baseline;
        }
    }

    ThemeStore(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE);
    }

    KeyboardTheme current() {
        String id = preferences.getString("theme", "light");
        if (!CUSTOM.equals(id)) return KeyboardTheme.find(id);
        KeyboardTheme base = KeyboardTheme.find(preferences.getString(PREFIX + "base", "light"));
        KeyboardTheme colors = base;
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) {
            colors = colors.withColor(role, preferences.getInt(PREFIX + role.name(), base.color(role)));
        }
        return appearance(colors, preferences.getInt(PREFIX + "selection", colors.selection),
                preferences.getString(PREFIX + "style", "rounded"),
                preferences.getString(PREFIX + "wallpaper", ""), preferences.getInt(PREFIX + "seed", base.seed));
    }

    void save(KeyboardTheme theme) {
        requireTheme(theme);
        SharedPreferences.Editor edit = preferences.edit().remove(ACTIVE_NAMED);
        writeCurrent(edit, theme);
        edit.apply();
    }

    void selectPreset(String id) {
        preferences.edit().putString("theme", KeyboardTheme.find(id).id).remove(ACTIVE_NAMED).apply();
    }

    List<SavedTheme> listSaved() {
        List<SavedTheme> result = new ArrayList<>();
        try {
            JSONArray profiles = new JSONArray(preferences.getString(SAVED, "[]"));
            for (int i = 0; i < profiles.length(); i++) {
                try {
                    JSONObject profile = profiles.getJSONObject(i);
                    String id = profile.getString("id"), name = validName(profile.getString("name"));
                    if (id.isEmpty() || findSaved(result, id) != null) continue;
                    KeyboardTheme theme = decodeTheme(profile.getJSONObject("theme"));
                    JSONObject baseline = profile.optJSONObject("baseline");
                    result.add(new SavedTheme(id, name, theme, baseline == null ? theme : decodeTheme(baseline)));
                } catch (JSONException | IllegalArgumentException invalidProfile) {
                    // A damaged entry must not prevent opening other saved themes.
                }
            }
        } catch (JSONException invalidCollection) {
            // Legacy installations have no collection; a damaged one also starts empty.
        }
        return Collections.unmodifiableList(result);
    }

    String saveNamed(String name, KeyboardTheme theme) {
        return saveNamed(name, theme, theme);
    }

    String saveNamed(String name, KeyboardTheme theme, KeyboardTheme baseline) {
        String trimmed = validName(name);
        requireTheme(theme); requireTheme(baseline);
        String id = UUID.randomUUID().toString();
        List<SavedTheme> profiles = new ArrayList<>(listSaved());
        profiles.add(new SavedTheme(id, trimmed, theme, baseline));
        writeNamed(profiles, id, theme);
        return id;
    }

    void updateNamed(String id, String name, KeyboardTheme theme) {
        updateNamed(id, name, theme, theme);
    }

    void updateNamed(String id, String name, KeyboardTheme theme, KeyboardTheme baseline) {
        String trimmed = validName(name);
        requireTheme(theme); requireTheme(baseline);
        List<SavedTheme> profiles = new ArrayList<>(listSaved());
        SavedTheme previous = findSaved(profiles, id);
        if (previous == null) throw new IllegalArgumentException("Unknown saved theme");
        profiles.set(profiles.indexOf(previous), new SavedTheme(id, trimmed, theme, baseline));
        writeNamed(profiles, id, theme);
    }

    void activateNamed(String id) {
        SavedTheme profile = findSaved(listSaved(), id);
        if (profile == null) throw new IllegalArgumentException("Unknown saved theme");
        SharedPreferences.Editor edit = preferences.edit().putString(ACTIVE_NAMED, profile.id);
        writeCurrent(edit, profile.theme);
        edit.apply();
    }

    void deleteNamed(String id) {
        List<SavedTheme> profiles = new ArrayList<>(listSaved());
        SavedTheme profile = findSaved(profiles, id);
        if (profile == null) return;
        profiles.remove(profile);
        SharedPreferences.Editor edit = preferences.edit().putString(SAVED, encodeSaved(profiles));
        if (profile.id.equals(preferences.getString(ACTIVE_NAMED, ""))) edit.remove(ACTIVE_NAMED);
        // The active appearance and shared private wallpaper files remain intact.
        edit.apply();
    }

    String activeNamedId() {
        String id = preferences.getString(ACTIVE_NAMED, "");
        return findSaved(listSaved(), id) == null ? "" : id;
    }

    private void writeNamed(List<SavedTheme> profiles, String activeId, KeyboardTheme theme) {
        SharedPreferences.Editor edit = preferences.edit().putString(SAVED, encodeSaved(profiles))
                .putString(ACTIVE_NAMED, activeId);
        writeCurrent(edit, theme);
        edit.apply();
    }

    private void writeCurrent(SharedPreferences.Editor edit, KeyboardTheme theme) {
        edit.putString("theme", CUSTOM).putString(PREFIX + "base", KeyboardTheme.find(theme.id).id)
                .putString(PREFIX + "style", theme.keycap).putString(PREFIX + "wallpaper", theme.wallpaper)
                .putInt(PREFIX + "seed", theme.seed).putInt(PREFIX + "selection", theme.selection);
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) edit.putInt(PREFIX + role.name(), theme.color(role));
    }

    private static String encodeSaved(List<SavedTheme> profiles) {
        JSONArray array = new JSONArray();
        try {
            for (SavedTheme profile : profiles) {
                array.put(new JSONObject().put("id", profile.id).put("name", profile.name)
                        .put("theme", encodeTheme(profile.theme)).put("baseline", encodeTheme(profile.baseline)));
            }
        } catch (JSONException impossible) {
            throw new IllegalStateException("Cannot encode saved themes", impossible);
        }
        return array.toString();
    }

    private static JSONObject encodeTheme(KeyboardTheme theme) throws JSONException {
        JSONObject encoded = new JSONObject().put("base", KeyboardTheme.find(theme.id).id)
                .put("style", theme.keycap).put("wallpaper", theme.wallpaper)
                .put("seed", theme.seed).put("selection", theme.selection);
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) encoded.put(role.name(), theme.color(role));
        return encoded;
    }

    private static KeyboardTheme decodeTheme(JSONObject encoded) {
        KeyboardTheme base = KeyboardTheme.find(encoded.optString("base", "light"));
        KeyboardTheme colors = base;
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) {
            colors = colors.withColor(role, encoded.optInt(role.name(), base.color(role)));
        }
        return appearance(colors, encoded.optInt("selection", colors.selection),
                encoded.optString("style", "rounded"), encoded.optString("wallpaper", ""),
                encoded.optInt("seed", base.seed));
    }

    private static KeyboardTheme appearance(KeyboardTheme colors, int selection, String style, String wallpaper, int seed) {
        return new KeyboardTheme(CUSTOM, "내 테마", colors.surface, colors.key, colors.special, colors.ink,
                colors.accent, colors.popup, selection, colors.specialInk, colors.toolbar, colors.toolbarInk,
                colors.popupInk, colors.border, style, wallpaper, seed);
    }

    private static SavedTheme findSaved(List<SavedTheme> profiles, String id) {
        for (SavedTheme profile : profiles) if (profile.id.equals(id)) return profile;
        return null;
    }

    private static String validName(String name) {
        if (name == null || name.trim().isEmpty() || name.trim().length() > 40) {
            throw new IllegalArgumentException("Theme name must contain 1 to 40 characters");
        }
        return name.trim();
    }

    private static void requireTheme(KeyboardTheme theme) {
        if (theme == null) throw new IllegalArgumentException("Theme is required");
    }
}
