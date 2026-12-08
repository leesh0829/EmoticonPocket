package app.conpocket;

/** Image-to-viewport geometry, independent of Android and screen density. */
final class CropTransform {
    private final float imageWidth, imageHeight, width, height, cover;
    private float zoom = 1f, x, y;

    CropTransform(float imageWidth, float imageHeight, float width, float height) {
        if (!(imageWidth > 0 && imageHeight > 0 && width > 0 && height > 0)
                || !Float.isFinite(imageWidth + imageHeight + width + height)) {
            throw new IllegalArgumentException("Invalid crop dimensions");
        }
        this.imageWidth = imageWidth; this.imageHeight = imageHeight;
        this.width = width; this.height = height;
        cover = Math.max(width / imageWidth, height / imageHeight);
        reset();
    }
    float scale() { return cover * zoom; }
    float zoom() { return zoom; }
    float x() { return x; }
    float y() { return y; }
    void reset() {
        zoom = 1f; x = (width - imageWidth * scale()) / 2f; y = (height - imageHeight * scale()) / 2f;
        clamp();
    }
    void drag(float dx, float dy) {
        if (!Float.isFinite(dx) || !Float.isFinite(dy)) return;
        x += dx; y += dy; clamp();
    }
    void zoomTo(float value, float anchorX, float anchorY) {
        if (!Float.isFinite(value) || !Float.isFinite(anchorX) || !Float.isFinite(anchorY)) return;
        float next = Math.max(1f, Math.min(4f, value));
        float ratio = next / zoom;
        x = anchorX - (anchorX - x) * ratio;
        y = anchorY - (anchorY - y) * ratio;
        zoom = next; clamp();
    }
    void restore(float[] values) {
        if (values == null || values.length != 3 || !Float.isFinite(values[0])
                || !Float.isFinite(values[1]) || !Float.isFinite(values[2])) return;
        zoom = Math.max(1f, Math.min(4f, values[0])); x = values[1]; y = values[2]; clamp();
    }
    private void clamp() {
        x = Math.max(width - imageWidth * scale(), Math.min(0f, x));
        y = Math.max(height - imageHeight * scale(), Math.min(0f, y));
    }
}
