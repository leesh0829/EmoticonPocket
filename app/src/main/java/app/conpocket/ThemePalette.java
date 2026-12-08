package app.conpocket;

import android.graphics.Color;
import java.util.ArrayList;
import java.util.List;

/** Tonal palettes retain the chosen hue while varying the keyboard's depth and contrast. */
final class ThemePalette {
    private ThemePalette() { }

    static List<KeyboardTheme> recommend(int seed) {
        float[] hsv = new float[3];
        Color.colorToHSV(seed, hsv);
        float hue = hsv[0], saturation = Math.max(.18f, Math.min(.8f, hsv[1]));
        List<KeyboardTheme> themes = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            boolean dark = i >= 3;
            int position = i % 3;
            float tint = saturation * (position == 0 ? .18f : position == 1 ? .36f : .62f);
            int surface = tone(hue, tint, dark ? .13f + position * .035f : .94f - position * .025f);
            int key = tone(hue, dark ? tint + .08f : tint, dark ? .27f + position * .055f : 1f - position * .04f);
            int special = tone(hue, dark ? saturation * .65f : tint * .45f, dark ? .21f : .97f);
            int accent = tone(hue, saturation * .65f, dark ? .48f : .79f);
            int popup = tone((hue + 24f) % 360f, tint, dark ? .32f : .97f);
            int ink = textFor(key);
            int border = tone(hue, saturation * .4f, dark ? .55f : .65f);
            themes.add(new KeyboardTheme("palette_" + i, dark ? "깊은 색 " + (position + 1) : "밝은 색 " + (position + 1),
                    surface, key, special, ink, accent, popup, accent,
                    textFor(special), surface, textFor(surface), textFor(popup),
                    (border & 0x00FFFFFF) | 0x70000000, "rounded", "", seed));
        }
        return themes;
    }

    private static int tone(float hue, float saturation, float value) {
        return Color.HSVToColor(new float[]{hue, Math.min(1f, saturation), value});
    }

    private static int textFor(int fill) {
        double luminance = .2126 * linear(Color.red(fill)) + .7152 * linear(Color.green(fill)) + .0722 * linear(Color.blue(fill));
        return (1.05 / (luminance + .05)) > ((luminance + .05) / .05) ? Color.WHITE : Color.BLACK;
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= .04045 ? value / 12.92 : Math.pow((value + .055) / 1.055, 2.4);
    }
}
