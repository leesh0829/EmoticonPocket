package app.conpocket;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.content.res.ColorStateList;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.PopupWindow;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VectorStyleTest {
    @Test public void eachOriginalIconDrawsItsOwnTintedGeometryWithinBounds() {
        Set<Integer> fingerprints = new HashSet<>();
        for (IconDrawable.Symbol symbol : IconDrawable.Symbol.values()) {
            IconDrawable icon = new IconDrawable(symbol, 0xFFDA2648);
            Bitmap image = render(icon, 12, 8, 72, 60);
            assertInside(image, 12, 8, 72, 60);
            assertTrue(symbol + " must contain visible paths", visible(image) > 30);
            assertEquals(symbol + " must use the requested tint", 0xFFDA2648, strongest(image));
            assertTrue(symbol + " must have distinct geometry", fingerprints.add(fingerprint(image)));
        }
    }

    @Test public void iconAlphaAndColorFilterApplyWithoutLosingTheOriginalTint() {
        IconDrawable icon = new IconDrawable(IconDrawable.Symbol.KEYBOARD, 0x8028A4E0);
        icon.setAlpha(128);
        Bitmap faded = render(icon, 8, 8, 80, 56);
        assertEquals(64, Color.alpha(strongest(faded)));
        icon.setColorFilter(new PorterDuffColorFilter(Color.GREEN, PorterDuff.Mode.SRC_IN));
        Bitmap filtered = render(icon, 8, 8, 80, 56);
        assertEquals(Color.GREEN & 0xFFFFFF, strongest(filtered) & 0xFFFFFF);
        icon.setColorFilter(null);
        // Compare the same native premultiplied rendering before/after the
        // filter: transparent bitmap channels legitimately round by one unit.
        assertEquals(strongest(faded), strongest(render(icon, 8, 8, 80, 56)));
        icon.setAlpha(0);
        assertEquals(0, visible(render(icon, 8, 8, 80, 56)));
    }

    @Test public void iconTintChangesPathsAndClearingItRestoresTheConstructorColor() {
        IconDrawable icon = new IconDrawable(IconDrawable.Symbol.PIN, Color.RED);
        icon.setTint(Color.BLUE);
        assertEquals(Color.BLUE, strongest(render(icon, 8, 8, 80, 56)));
        icon.setTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_pressed}, new int[]{}},
                new int[]{Color.GREEN, Color.BLUE}));
        icon.setState(new int[]{android.R.attr.state_pressed});
        assertEquals(Color.GREEN, strongest(render(icon, 8, 8, 80, 56)));
        icon.setTintList(null);
        assertEquals(Color.RED, strongest(render(icon, 8, 8, 80, 56)));
    }

    @Test public void allKeycapStylesStayInsideTheSameBoundsAndLookDifferent() {
        Set<Integer> fingerprints = new HashSet<>();
        for (String style : List.of("flat", "rounded", "raised", "outline", "pill", "heart", "cat")) {
            KeyboardTheme theme = KeyboardTheme.find("light").withStyle(style).withColor(KeyboardTheme.Role.BORDER, 0xFFB020E0);
            KeycapDrawable key = new KeycapDrawable(theme, 0xFF35B085);
            Bitmap image = render(key, 8, 8, 80, 56);
            assertInside(image, 8, 8, 80, 56);
            assertTrue(style + " must keep a visible key", visible(image) > 200);
            assertTrue(style + " must change the appearance", fingerprints.add(fingerprint(image)));
            assertEquals(style + " fill remains the requested role", 0xFF35B085, image.getPixel(44, 32));
            if (!style.equals("flat")) assertTrue(style + " must use the border role", contains(image, 0xFFB020E0));
        }
    }

    @Test public void keycapTransparencyAndColorFilterReachFillBorderAndDecorations() {
        for (String style : List.of("flat", "rounded", "raised", "outline", "pill", "heart", "cat")) {
            KeyboardTheme theme = KeyboardTheme.find("light").withStyle(style).withColor(KeyboardTheme.Role.BORDER, 0xFFB020E0);
            KeycapDrawable key = new KeycapDrawable(theme, 0x8035B085);
            key.setAlpha(0);
            assertEquals(style, 0, visible(render(key, 8, 8, 80, 56)));
            key.setAlpha(128);
            Bitmap faded = render(key, 8, 8, 80, 56);
            assertEquals(style + " fill alpha multiplies drawable alpha", 64, Color.alpha(faded.getPixel(44, 32)));
            assertTrue(style + " overlapping border/decorations respect drawable alpha", Color.alpha(strongest(faded)) <= 128);
            key.setColorFilter(new PorterDuffColorFilter(Color.BLUE, PorterDuff.Mode.SRC_IN));
            Bitmap filtered = render(key, 8, 8, 80, 56);
            for (int y = 0; y < filtered.getHeight(); y++) for (int x = 0; x < filtered.getWidth(); x++) {
                int pixel = filtered.getPixel(x, y);
                if (Color.alpha(pixel) > 0) assertEquals(style, Color.BLUE & 0xFFFFFF, pixel & 0xFFFFFF);
            }
        }
    }

    @Test public void emptyAndTinyBoundsAreSafeForEveryIconAndStyle() {
        for (IconDrawable.Symbol symbol : IconDrawable.Symbol.values()) {
            assertEquals(0, visible(render(new IconDrawable(symbol, Color.BLACK), 8, 8, 8, 8)));
            assertInside(render(new IconDrawable(symbol, Color.BLACK), 8, 8, 9, 9), 8, 8, 9, 9);
        }
        for (String style : List.of("flat", "rounded", "raised", "outline", "pill", "heart", "cat")) {
            KeycapDrawable key = new KeycapDrawable(KeyboardTheme.find("light").withStyle(style), Color.BLACK);
            assertEquals(0, visible(render(key, 8, 8, 8, 8)));
            assertInside(render(key, 8, 8, 9, 9), 8, 8, 9, 9);
        }
    }

    @Test public void clipboardUsesAccessibleVectorFootersAndKeepsPinAndDeleteActions() {
        int[] deletes = {0}, toggles = {0};
        KeyboardPanel.Listener listener = (KeyboardPanel.Listener) Proxy.newProxyInstance(
                KeyboardPanel.Listener.class.getClassLoader(), new Class<?>[]{KeyboardPanel.Listener.class},
                (proxy, method, args) -> { if (method.getName().equals("clipboardDelete")) deletes[0]++; return null; });
        ClipboardStore.Entry loose = new ClipboardStore.Entry("loose", "text", "");
        ClipboardStore.Entry pinned = new ClipboardStore.Entry("pinned", "text", "", true);
        for (boolean pinMode : new boolean[]{false, true}) {
            ClipboardAdapter adapter = new ClipboardAdapter(RuntimeEnvironment.getApplication(), List.of(loose, pinned),
                    KeyboardTheme.find("light"), listener, pinMode, Map.of(), entry -> toggles[0]++);
            for (int i = 0; i < 2; i++) {
                LinearLayout card = (LinearLayout) adapter.getView(i, null, null);
                View footer = card.getChildAt(card.getChildCount() - 1);
                assertTrue(footer instanceof ImageView);
                assertTrue(((ImageView) footer).getDrawable() instanceof IconDrawable);
                assertNotNull(footer.getContentDescription());
                footer.performClick();
            }
        }
        assertEquals(1, deletes[0]);
        assertEquals(2, toggles[0]);
    }

    @Test public void popupUsesItsOwnTextRoleRatherThanOrdinaryKeyInk() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        FrameLayout root = new FrameLayout(activity);
        View anchor = new View(activity);
        root.addView(anchor, new FrameLayout.LayoutParams(80, 60)); activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        GesturePopup popup = new GesturePopup();
        KeyboardTheme theme = KeyboardTheme.find("light").withColor(KeyboardTheme.Role.KEY_TEXT, Color.RED).withColor(KeyboardTheme.Role.POPUP_TEXT, Color.BLUE);
        assertTrue(popup.show(anchor, new GesturePopup.Options(
                List.of(new GesturePopup.Choice("a", () -> {})), 1, 0, false), theme));
        PopupWindow window = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        TextView text = findText(window.getContentView());
        assertNotNull(text); assertEquals(Color.BLUE, text.getCurrentTextColor());
        popup.cancel();
    }

    private static TextView findText(View view) {
        if (view instanceof TextView text) return text;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            TextView text = findText(group.getChildAt(i)); if (text != null) return text;
        }
        return null;
    }

    private static Bitmap render(Drawable drawable, int left, int top, int right, int bottom) {
        Bitmap image = Bitmap.createBitmap(96, 72, Bitmap.Config.ARGB_8888);
        drawable.setBounds(left, top, right, bottom);
        drawable.draw(new Canvas(image));
        return image;
    }
    private static void assertInside(Bitmap image, int left, int top, int right, int bottom) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if (x < left || x >= right || y < top || y >= bottom) assertEquals("Overflow at " + x + "," + y, 0, image.getPixel(x, y));
        }
    }
    private static int visible(Bitmap image) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if (Color.alpha(image.getPixel(x, y)) > 0) count++;
        return count;
    }
    private static int strongest(Bitmap image) {
        int result = 0;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int value = image.getPixel(x, y); if (Color.alpha(value) > Color.alpha(result)) result = value;
        }
        return result;
    }
    private static boolean contains(Bitmap image, int color) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if (image.getPixel(x, y) == color) return true;
        return false;
    }
    private static int fingerprint(Bitmap image) {
        int[] pixels = new int[image.getWidth() * image.getHeight()];
        image.getPixels(pixels, 0, image.getWidth(), 0, 0, image.getWidth(), image.getHeight());
        return java.util.Arrays.hashCode(pixels);
    }
}
