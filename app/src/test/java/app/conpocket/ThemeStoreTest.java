package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ThemeStoreTest {
    private Context context;
    private SharedPreferences preferences;

    @Before public void resetPreferences() {
        context = RuntimeEnvironment.getApplication();
        preferences = context.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
    }

    @Test public void legacyPresetMigratesWithoutChangingOtherSettings() {
        preferences.edit().putString("theme", "sky").putString("text_0", "내 매크로")
                .putString("digit_1_0_text", "숫자 문구").putBoolean("unrelated", true).commit();
        KeyboardTheme theme = new ThemeStore(context).current();
        assertEquals("sky", theme.id);
        assertEquals(0xFFF8B8CA, theme.popup);
        assertEquals("rounded", theme.keycap);
        assertEquals("", theme.wallpaper);
        assertEquals("내 매크로", new MacroStore(context).get(0).text);
        assertEquals("숫자 문구", new MacroStore(context).getNumber('1', 0).text);
        assertTrue(preferences.getBoolean("unrelated", false));
    }

    @Test public void draftsRemainIsolatedUntilExplicitSaveAndRetainEveryColorAndOpacity() {
        ThemeStore store = new ThemeStore(context);
        KeyboardTheme original = store.current();
        KeyboardTheme draft = ThemePalette.recommend(0xFF568A74).get(2);
        int color = 0x306181A2;
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) draft = draft.withColor(role, color++);
        draft = draft.withStyle("cat").withWallpaper("theme_1733668200.png");
        assertEquals("light", new ThemeStore(context).current().id);
        assertEquals(0xFFE8EAED, original.surface);
        store.save(draft);
        KeyboardTheme restored = new ThemeStore(context).current();
        color = 0x306181A2;
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) assertEquals(role.name(), color++, restored.color(role));
        assertEquals(draft.seed, restored.seed);
        assertEquals(draft.selection, restored.selection);
        assertEquals("cat", restored.keycap);
        assertEquals("theme_1733668200.png", restored.wallpaper);
        assertEquals(restored.key, new MacroStore(context).theme().key);
        assertEquals("custom", restored.id);
    }

    @Test public void editingOneRoleDoesNotModifyOtherRolesOrPreset() {
        KeyboardTheme base = KeyboardTheme.find("mint");
        KeyboardTheme changed = base.withColor(KeyboardTheme.Role.FUNCTION_TEXT, 0x80123456);
        assertEquals(0x80123456, changed.specialInk);
        assertEquals(base.ink, base.specialInk);
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) {
            if (role != KeyboardTheme.Role.FUNCTION_TEXT) assertEquals(role.name(), base.color(role), changed.color(role));
        }
        KeyboardTheme pressed = changed.withColor(KeyboardTheme.Role.PRESSED, 0x44112233);
        assertEquals(0x44112233, pressed.accent);
        assertEquals(0x44112233, pressed.selection);
    }

    @Test public void selectingPresetReplacesCustomThemeAndPreservesMacros() {
        MacroStore macros = new MacroStore(context);
        macros.save(0, "인사", "안녕하세요", "");
        new ThemeStore(context).save(KeyboardTheme.find("dark").withStyle("heart")
                .withColor(KeyboardTheme.Role.KEY, 0x70123456).withWallpaper("wall.png"));
        macros.setTheme("lavender");
        KeyboardTheme restored = new ThemeStore(context).current();
        assertEquals("lavender", restored.id);
        assertEquals(0xFFCBBCE5, restored.key);
        assertEquals("rounded", restored.keycap);
        assertEquals("", restored.wallpaper);
        assertEquals("안녕하세요", macros.get(0).text);
        macros.setTheme("unknown");
        assertEquals("light", new ThemeStore(context).current().id);
    }

    @Test public void stylesAndWallpaperTokensRejectUnsafeOrUnknownValues() {
        KeyboardTheme base = KeyboardTheme.find("light");
        assertEquals("rounded", base.withStyle("not-a-style").keycap);
        assertEquals("rounded", base.withStyle(null).keycap);
        for (String style : KeyboardTheme.STYLES) {
            assertEquals(style, base.withStyle(style).keycap);
            assertFalse(KeyboardTheme.styleTitle(style).isEmpty());
        }
        for (String invalid : new String[]{"../secret.png", "/tmp/pic.png", "folder/pic.png", "folder\\pic.png", ".", "..", "content://images/1", null}) {
            assertEquals("", base.withWallpaper(invalid).wallpaper);
        }
        assertEquals("private-wallpaper.png", base.withWallpaper("private-wallpaper.png").wallpaper);
    }

    @Test public void recommendationsDependOnSeedAndUseReadableCoordinatedColors() {
        List<KeyboardTheme> green = ThemePalette.recommend(0xFF1A9A75);
        List<KeyboardTheme> red = ThemePalette.recommend(0xFFC14562);
        assertEquals(6, green.size());
        Set<Integer> alternatives = new HashSet<>();
        for (int i = 0; i < green.size(); i++) {
            KeyboardTheme theme = green.get(i);
            assertEquals(0xFF1A9A75, theme.seed);
            assertEquals(theme.key, ThemePalette.recommend(0xFF1A9A75).get(i).key);
            assertNotEquals(theme.key, red.get(i).key);
            alternatives.add(theme.key);
            assertTrue("ordinary label contrast", contrast(theme.key, theme.ink) >= 4.5);
            assertTrue("function label contrast", contrast(theme.special, theme.specialInk) >= 4.5);
            assertTrue("toolbar label contrast", contrast(theme.toolbar, theme.toolbarInk) >= 4.5);
            assertTrue("popup label contrast", contrast(theme.popup, theme.popupInk) >= 4.5);
        }
        assertEquals(6, alternatives.size());
    }

    @Test public void namedThemesKeepIndependentIdsAndAllAppearanceWhenReopened() {
        ThemeStore store = new ThemeStore(context);
        KeyboardTheme draft = KeyboardTheme.find("sky").withStyle("heart").withWallpaper("shared-wall.png");
        String first = store.saveNamed("  하늘 정원  ", draft);
        String second = store.saveNamed("하늘 정원", KeyboardTheme.find("dark"));
        assertNotEquals(first, second);
        assertEquals(first, java.util.UUID.fromString(first).toString());
        ThemeStore reopened = new ThemeStore(context);
        assertEquals(2, reopened.listSaved().size());
        assertEquals("하늘 정원", reopened.listSaved().get(0).name);
        assertEquals(first, reopened.listSaved().get(0).id);
        assertEquals(second, reopened.activeNamedId());
        reopened.activateNamed(first);
        KeyboardTheme restored = new ThemeStore(context).current();
        assertEquals(first, new ThemeStore(context).activeNamedId());
        assertThemeAppearance(draft, restored);
        assertNotEquals(restored.accent, restored.selection);
        assertEquals("shared-wall.png", reopened.listSaved().get(0).theme.wallpaper);
    }

    @Test public void updatingNamedThemeKeepsIdAndOtherProfilesWhileActivatingReplacement() {
        ThemeStore store = new ThemeStore(context);
        String first = store.saveNamed("첫 번째", KeyboardTheme.find("light"));
        String other = store.saveNamed("다른 테마", KeyboardTheme.find("mint"));
        KeyboardTheme replacement = ThemePalette.recommend(0x806A4791).get(4).withStyle("cat");
        int color = 0x40506170;
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) replacement = replacement.withColor(role, color++);
        store.updateNamed(first, "  새 이름  ", replacement);
        ThemeStore reopened = new ThemeStore(context);
        assertEquals(2, reopened.listSaved().size());
        assertEquals(first, reopened.listSaved().get(0).id);
        assertEquals("새 이름", reopened.listSaved().get(0).name);
        assertEquals(other, reopened.listSaved().get(1).id);
        assertEquals("다른 테마", reopened.listSaved().get(1).name);
        assertEquals(0xFFB4D9CB, reopened.listSaved().get(1).theme.key);
        assertEquals(first, reopened.activeNamedId());
        assertThemeAppearance(replacement, reopened.current());
        assertThemeAppearance(replacement, reopened.listSaved().get(0).theme);
    }

    @Test public void deletingNamedThemePreservesCurrentAppearanceAndSharedWallpaperFile() throws Exception {
        ThemeStore store = new ThemeStore(context);
        java.io.File wallpaper = new java.io.File(context.getFilesDir(), "shared-wall.png");
        assertTrue(wallpaper.createNewFile() || wallpaper.isFile());
        try {
            KeyboardTheme look = KeyboardTheme.find("lavender").withStyle("pill").withWallpaper(wallpaper.getName());
            String first = store.saveNamed("지울 테마", look);
            String other = store.saveNamed("남길 테마", look);
            store.activateNamed(first);
            store.deleteNamed(other);
            assertEquals(first, store.activeNamedId());
            assertThemeAppearance(look, store.current());
            store.deleteNamed(first);
            ThemeStore reopened = new ThemeStore(context);
            assertEquals("", reopened.activeNamedId());
            assertTrue(reopened.listSaved().isEmpty());
            assertThemeAppearance(look, reopened.current());
            assertTrue(wallpaper.isFile());
        } finally { wallpaper.delete(); }
    }

    @Test public void presetsAndLegacyCustomSaveClearNamedSelectionWithoutRemovingProfiles() {
        ThemeStore store = new ThemeStore(context);
        String id = store.saveNamed("보관함", KeyboardTheme.find("sky"));
        store.selectPreset("mint");
        assertEquals("", store.activeNamedId());
        assertEquals(1, store.listSaved().size());
        store.activateNamed(id);
        store.save(KeyboardTheme.find("dark").withStyle("flat"));
        assertEquals("", new ThemeStore(context).activeNamedId());
        assertEquals(id, new ThemeStore(context).listSaved().get(0).id);
        assertEquals("flat", new ThemeStore(context).current().keycap);
    }

    @Test public void invalidNamedThemeWritesLeaveProfilesAndActiveAppearanceUntouched() {
        ThemeStore store = new ThemeStore(context);
        String id = store.saveNamed("기존", KeyboardTheme.find("mint"));
        for (String invalid : new String[]{null, "", "  ", "a".repeat(41)}) {
            assertThrows(IllegalArgumentException.class, () -> store.saveNamed(invalid, KeyboardTheme.find("dark")));
            assertThrows(IllegalArgumentException.class, () -> store.updateNamed(id, invalid, KeyboardTheme.find("dark")));
        }
        assertThrows(IllegalArgumentException.class, () -> store.saveNamed("이름", null));
        assertThrows(IllegalArgumentException.class, () -> store.updateNamed("missing", "이름", KeyboardTheme.find("dark")));
        assertThrows(IllegalArgumentException.class, () -> store.activateNamed("missing"));
        assertEquals(id, store.activeNamedId());
        assertEquals(1, store.listSaved().size());
        assertEquals("기존", store.listSaved().get(0).name);
        assertEquals(0xFFB4D9CB, store.current().key);
        String boundary = store.saveNamed("  " + "가".repeat(40) + "  ", KeyboardTheme.find("light"));
        assertEquals(boundary, store.activeNamedId());
        assertEquals(40, store.listSaved().get(1).name.length());
    }

    @Test public void namedThemesKeepEditableResetBaselineAcrossSavesAndUpdates() {
        ThemeStore store = new ThemeStore(context);
        KeyboardTheme baseline = ThemePalette.recommend(0xFF429870).get(1).withStyle("raised");
        KeyboardTheme customized = baseline.withColor(KeyboardTheme.Role.KEY, 0x85112233).withWallpaper("custom-wall.png");
        String id = store.saveNamed("맞춤 정원", customized, baseline);
        ThemeStore.SavedTheme saved = new ThemeStore(context).listSaved().get(0);
        assertThemeAppearance(customized, saved.theme);
        assertThemeAppearance(baseline, saved.baseline);
        assertNotEquals(saved.theme.key, saved.baseline.key);
        KeyboardTheme nextBaseline = KeyboardTheme.find("sky");
        KeyboardTheme nextCustom = nextBaseline.withColor(KeyboardTheme.Role.POPUP_TEXT, 0x90998877);
        store.updateNamed(id, "하늘 정원", nextCustom, nextBaseline);
        ThemeStore.SavedTheme updated = new ThemeStore(context).listSaved().get(0);
        assertEquals(id, updated.id);
        assertThemeAppearance(nextBaseline, updated.baseline);
        assertThemeAppearance(nextCustom, updated.theme);
        assertThemeAppearance(nextCustom, new ThemeStore(context).current());
        String convenient = store.saveNamed("간편 저장", KeyboardTheme.find("mint"));
        assertThemeAppearance(store.listSaved().get(1).theme, store.listSaved().get(1).baseline);
        store.updateNamed(convenient, "간편 수정", KeyboardTheme.find("dark"));
        assertThemeAppearance(store.listSaved().get(1).theme, store.listSaved().get(1).baseline);
    }

    private static void assertThemeAppearance(KeyboardTheme expected, KeyboardTheme actual) {
        for (KeyboardTheme.Role role : KeyboardTheme.Role.values()) assertEquals(role.name(), expected.color(role), actual.color(role));
        assertEquals(expected.selection, actual.selection);
        assertEquals(expected.seed, actual.seed);
        assertEquals(expected.keycap, actual.keycap);
        assertEquals(expected.wallpaper, actual.wallpaper);
    }

    private static double contrast(int fill, int ink) {
        double a = luminance(fill), b = luminance(ink);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }
    private static double luminance(int color) {
        return .2126 * linear(Color.red(color)) + .7152 * linear(Color.green(color)) + .0722 * linear(Color.blue(color));
    }
    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= .04045 ? value / 12.92 : Math.pow((value + .055) / 1.055, 2.4);
    }
}
