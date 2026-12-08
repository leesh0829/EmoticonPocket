package app.conpocket;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w731dp-h330dp-land-xxhdpi")
public class LandscapeKeyboardTest {
    private KeyboardPanel panel() {
        KeyboardPanel panel = new KeyboardPanel(RuntimeEnvironment.getApplication(), new KeyboardFeatureTest.Recorder());
        panel.configure(false, false, "↵");
        return panel;
    }
    private void measure(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }
    private View find(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), text); if (found != null) return found;
        }
        return null;
    }
    private View control(View view, String description) {
        if (description.equals(view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = control(group.getChildAt(i), description); if (found != null) return found;
        }
        return null;
    }

    @Test public void wrapContentRemeasurementKeepsLandscapeRowsAndFontsUsable() {
        KeyboardPanel panel = panel();
        measure(panel, 2192, 990);
        int height = panel.getMeasuredHeight();
        assertTrue("Use about 60% of the 990px landscape viewport", height >= 580 && height <= 630);
        for (int pass = 0; pass < 5; pass++) {
            measure(panel, 2192, height);
            assertEquals("A wrap-content result must be a measurement fixed point", height, panel.getMeasuredHeight());
        }
        TextView letter = (TextView) find(panel, "ㅂ");
        assertTrue("Landscape text should remain readable", letter.getTextSize() >= 36);
        assertTrue("Landscape keys need usable touch rows", letter.getHeight() >= 90);
    }

    @Test public void landscapeBodyIsCenteredWhileToolbarSpansTheWindow() {
        KeyboardPanel panel = panel(); measure(panel, 2192, 990);
        View numbers = (View) find(panel, "1").getParent();
        assertTrue("Match the compact Samsung landscape typing area", numbers.getWidth() >= 1300 && numbers.getWidth() <= 1450);
        assertEquals(1096, numbers.getLeft() + numbers.getWidth() / 2, 1);
        assertTrue("Toolbar remains full width", panel.getChildAt(0).getWidth() > 2100);
    }

    @Test public void landscapeHostAnchorsNormalAndExpandedSearchAtBottom() {
        KeyboardPanel panel = panel(); Context context = RuntimeEnvironment.getApplication();
        ImeGestureHost host = new ImeGestureHost(context, panel);
        measure(host, 2192, 990);
        assertEquals(990, host.getMeasuredHeight()); assertEquals(990, panel.getBottom());
        assertTrue(panel.getTop() >= 360 && panel.getTop() <= 410);
        control(panel, "이모티콘").performClick(); control(panel, "이모티콘 검색").performClick();
        measure(host, 2192, 990);
        assertEquals("Search retains its expanded result area", 990, panel.getHeight());
        assertEquals(990, panel.getBottom()); assertNotNull(control(panel, "이모티콘 검색 실행"));
        assertTrue(panel.closeSearch()); measure(host, 2192, 990);
        assertEquals(990, panel.getBottom()); assertTrue(panel.getHeight() >= 580);
    }

    @Test public void actualParentHeightIsHonoredWithoutCompoundingTheLandscapeFraction() {
        KeyboardPanel panel = panel(); measure(panel, 2192, 480);
        int height = panel.getMeasuredHeight();
        assertTrue(height <= 480); assertTrue("Use the available constrained space", height >= 470);
        measure(panel, 2192, height); assertEquals(height, panel.getMeasuredHeight());
    }

    @Test public void rotationBackToPortraitRestoresThe1080PixelReference() {
        RuntimeEnvironment.setQualifiers("w360dp-h731dp-port-xxhdpi");
        KeyboardPanel panel = panel(); measure(panel, 1080, 2193); assertEquals(882, panel.getHeight());
        RuntimeEnvironment.setQualifiers("w731dp-h330dp-land-xxhdpi");
        measure(panel, 2192, 990); assertTrue(panel.getHeight() >= 580 && panel.getHeight() <= 630);
        RuntimeEnvironment.setQualifiers("w360dp-h731dp-port-xxhdpi");
        measure(panel, 1080, 2193); assertEquals(882, panel.getHeight());
        assertEquals(150, find(panel, "ㅂ").getHeight());
    }
}
