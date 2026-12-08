package app.conpocket;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Optional feedback never owns input or changes the source key's gesture. */
final class KeyFeedback {
    private final Context context;
    private final KeyboardPreferences preferences;
    private final KeyboardTheme theme;
    private PopupWindow preview;

    KeyFeedback(Context context, KeyboardPreferences preferences, KeyboardTheme theme) {
        this.context = context; this.preferences = preferences; this.theme = theme;
    }
    void down(TextView source, boolean previewAllowed) {
        if (preferences.enabled(KeyboardPreferences.Toggle.VIBRATION)) {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                try { vibrator.vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE)); }
                catch (SecurityException ignored) { }
            }
        }
        if (preferences.enabled(KeyboardPreferences.Toggle.SOUND)) {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio != null) audio.playSoundEffect(AudioManager.FX_KEY_CLICK);
        }
        if (!previewAllowed || !preferences.enabled(KeyboardPreferences.Toggle.KEY_POPUP) || source.getWindowToken() == null
                || source.getText().length() == 0 || source.getText().toString().startsWith("@")) return;
        close();
        TextView text = new TextView(context); text.setText(source.getText());
        text.setGravity(Gravity.CENTER); text.setTextColor(theme.popupInk); text.setTextSize(28);
        GradientDrawable background = new GradientDrawable(); background.setColor(theme.popup);
        background.setCornerRadius(Ui.dp(context, 10)); text.setBackground(background);
        int width = Math.max(source.getWidth(), Ui.dp(context, 48)), height = Ui.dp(context, 64);
        preview = new PopupWindow(text, width, height, false);
        preview.setTouchable(false); preview.setFocusable(false); preview.setOutsideTouchable(false);
        preview.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        preview.setClippingEnabled(true); preview.setElevation(Ui.dp(context, 4));
        preview.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL);
        int[] point = new int[2]; source.getLocationOnScreen(point);
        try { preview.showAtLocation(source, Gravity.TOP | Gravity.LEFT,
                point[0] + (source.getWidth() - width) / 2, Math.max(0, point[1] - height)); }
        catch (WindowManager.BadTokenException | IllegalStateException ignored) { close(); }
    }
    void close() { if (preview != null) { preview.dismiss(); preview = null; } }
}
