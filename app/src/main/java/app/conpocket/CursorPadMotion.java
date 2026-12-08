package app.conpocket;

final class CursorPadMotion {
    private final float horizontalStep, verticalStep;
    private float x, y;
    private boolean active;
    CursorPadMotion(float horizontalStep, float verticalStep) {
        this.horizontalStep = Math.max(1, horizontalStep); this.verticalStep = Math.max(1, verticalStep);
    }
    void start(float x, float y) { this.x = x; this.y = y; active = true; }
    int[] move(float newX, float newY) {
        if (!active) return new int[]{0, 0};
        int dx = (int) ((newX - x) / horizontalStep), dy = (int) ((newY - y) / verticalStep);
        x += dx * horizontalStep; y += dy * verticalStep;
        return new int[]{Math.max(-32, Math.min(32, dx)), Math.max(-16, Math.min(16, dy))};
    }
    void end() { active = false; }
}
