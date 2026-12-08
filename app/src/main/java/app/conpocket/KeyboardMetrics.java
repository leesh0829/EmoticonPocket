package app.conpocket;

/** Measured Samsung reference, 1080px wide and 882px above the navigation area. */
final class KeyboardMetrics {
    final int width, availableHeight;
    final float horizontal, vertical;
    KeyboardMetrics(int width, int availableHeight, boolean landscape) {
        this(width, availableHeight, landscape, 0, true, 100);
    }
    KeyboardMetrics(int width, int availableHeight, boolean landscape, int heightLimit) {
        this(width, availableHeight, landscape, heightLimit, true, 100);
    }
    KeyboardMetrics(int width, int availableHeight, boolean landscape, int heightLimit, boolean numberRow, int percent) {
        this.width = Math.max(1, width); this.availableHeight = availableHeight;
        horizontal = this.width / 1080f;
        // The landscape fraction belongs to the viewport, never to a previous
        // WRAP_CONTENT measurement. The parent's actual limit is a separate cap.
        float cap = availableHeight > 0 ? availableHeight * (landscape ? 0.60f : 1f) / 882f : horizontal;
        float scale = Math.min(horizontal, cap) * Math.max(70, Math.min(130, percent)) / 100f;
        if (heightLimit > 0 && normalHeight(scale, numberRow) > heightLimit) {
            // Independently rounded rows must also fit. Starting from the same
            // viewport each time makes the resulting height a fixed point.
            float low = 0, high = scale;
            for (int i = 0; i < 24; i++) {
                float mid = (low + high) / 2;
                if (normalHeight(mid, numberRow) <= heightLimit) low = mid;
                else high = mid;
            }
            scale = low;
        }
        vertical = scale;
    }
    private static int normalHeight(float scale, boolean numberRow) {
        return Math.round(132 * scale) + (numberRow ? Math.round(130 * scale) : 0)
                + 4 * Math.round(150 * scale) + Math.round(20 * scale);
    }
    int x(int reference) { return Math.max(reference == 0 ? 0 : 1, Math.round(reference * horizontal)); }
    int y(int reference) { return Math.max(reference == 0 ? 0 : 1, Math.round(reference * vertical)); }
    float font(int reference) { return Math.max(9, Math.min(reference * horizontal, reference * vertical * 1.25f)); }
}
