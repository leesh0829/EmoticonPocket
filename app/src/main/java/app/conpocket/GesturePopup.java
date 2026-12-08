package app.conpocket;

import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Popup receives no touch/focus: the source key owns the original pointer until UP. */
final class GesturePopup {
    static final class Choice {
        final String label;
        final Runnable action;
        final StickerStore.Sticker image;
        final int span;
        Choice(String label, Runnable action) { this(label, action, null); }
        Choice(String label, Runnable action, StickerStore.Sticker image) {
            this(label, action, image, 1);
        }
        Choice(String label, Runnable action, StickerStore.Sticker image, int span) {
            this.label = label; this.action = action; this.image = image; this.span = span;
        }
    }
    static final class Options {
        final List<Choice> choices;
        final int columns, initial;
        final boolean macros;
        Options(List<Choice> choices, int columns, int initial, boolean macros) {
            this.choices = choices; this.columns = columns; this.initial = initial; this.macros = macros;
        }
    }

    private PopupWindow window;
    private View anchor;
    private LinearLayout body;
    private PopupSelection selection;
    private Options options;
    private KeyboardTheme theme;
    private final List<View> cells = new ArrayList<>();
    private int gridX, gridY, gridWidth, gridHeight, selected = -1;

    boolean show(View source, Options options, KeyboardTheme theme) {
        cancel();
        if (source.getWindowToken() == null || options == null || options.choices.isEmpty()) return false;
        this.anchor = source; this.options = options; this.theme = theme;
        int screenWidth = source.getResources().getDisplayMetrics().widthPixels;
        int padding = Ui.dp(source.getContext(), 6);
        int columns = Math.min(options.columns, options.choices.size());
        int[] spans = options.choices.stream().mapToInt(choice -> choice.span).toArray();
        selection = new PopupSelection(columns, spans);
        int rows = selection.rows();
        int cellWidth = Math.min(Ui.dp(source.getContext(), options.macros ? 94 : options.columns >= 6 ? 32 : 48),
                (screenWidth - padding * 4) / columns);
        int cellHeight = Ui.dp(source.getContext(), options.macros ? 60 : 57);
        gridWidth = columns * cellWidth; gridHeight = rows * cellHeight;
        selection.open(options.initial);
        LinearLayout outer = new LinearLayout(source.getContext());
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        outer.setPadding(padding, padding, padding, padding);
        outer.setBackground(rounded(theme.popup, Ui.dp(source.getContext(), 14)));
        body = new LinearLayout(source.getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        outer.addView(body, new LinearLayout.LayoutParams(gridWidth, gridHeight));
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(source.getContext());
            body.addView(row, new LinearLayout.LayoutParams(gridWidth, cellHeight));
            for (int index = 0; index < options.choices.size(); index++) {
                if (selection.row(index) != r) continue;
                LinearLayout cell = new LinearLayout(source.getContext());
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                int width = cellWidth * selection.span(index);
                row.addView(cell, new LinearLayout.LayoutParams(width, cellHeight));
                Choice choice = options.choices.get(index);
                if (choice.image != null) {
                    ImageView image = new ImageView(source.getContext());
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    try {
                        image.setImageBitmap(ImageDecoder.decodeBitmap(ImageDecoder.createSource(choice.image.file),
                                (decoder, info, s) -> decoder.setTargetSampleSize(Math.max(1,
                                        Math.max(info.getSize().getWidth(), info.getSize().getHeight()) / 80))));
                    } catch (Exception ignored) { image.setImageResource(android.R.drawable.ic_menu_report_image); }
                    cell.addView(image, new LinearLayout.LayoutParams(-1, Ui.dp(source.getContext(), 33)));
                }
                TextView text = new TextView(source.getContext());
                text.setContentDescription(choice.label.equals("☺") ? "이모지 선택" : choice.label);
                text.setText(choice.label); text.setGravity(Gravity.CENTER);
                text.setTextColor(theme.popupInk); text.setTextSize(options.macros ? 12 : 24);
                text.setMaxLines(2); text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                text.setPadding(3, 0, 3, 0);
                if (choice.span > 1) {
                    text.setSingleLine(true); text.setEllipsize(null); text.setTextSize(14);
                    float measured = text.getPaint().measureText(choice.label);
                    if (measured > width - 6) text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                            text.getTextSize() * (width - 6) / measured);
                }
                if (choice.label.equals("☺")) ControlIcons.apply(text, "☺", theme.popupInk, Ui.dp(source.getContext(), 24));
                cell.addView(text, new LinearLayout.LayoutParams(-1, -2));
                cell.setAlpha(choice.action == null ? 0.45f : 1f);
                cells.add(cell);
            }
        }
        int[] location = new int[2]; source.getLocationOnScreen(location);
        float initialColumn = options.initial < 0 ? columns - 1
                : selection.column(options.initial) + (selection.span(options.initial) - 1) / 2f;
        int x = Math.max(padding, Math.min(screenWidth - gridWidth - padding * 3,
                Math.round(location[0] + source.getWidth() / 2f - initialColumn * cellWidth - cellWidth / 2f - padding)));
        int y = Math.max(Ui.dp(source.getContext(), 24), location[1] - gridHeight - padding * 2 - Ui.dp(source.getContext(), 3));
        gridX = x + padding; gridY = y + padding;
        window = new PopupWindow(outer, gridWidth + padding * 2, gridHeight + padding * 2, false);
        window.setTouchable(false);
        window.setOutsideTouchable(false);
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        window.setClippingEnabled(false);
        window.setElevation(Ui.dp(source.getContext(), 8));
        window.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);
        try { window.showAtLocation(source, Gravity.TOP | Gravity.LEFT, x, y); }
        catch (WindowManager.BadTokenException exception) { cancel(); return false; }
        highlight(options.initial);
        return true;
    }

    private float[] coordinates(float rawX, float rawY) {
        // A window can move after its children were laid out. Resolve current screen
        // coordinates on each event, particularly UP, instead of caching a layout callback.
        if (body != null && body.getWidth() > 0 && body.getHeight() > 0) {
            int[] actual = new int[2]; body.getLocationOnScreen(actual);
            gridX = actual[0]; gridY = actual[1];
            gridWidth = body.getWidth(); gridHeight = body.getHeight();
        }
        float x = rawX - gridX, y = rawY - gridY;
        if ((x < 0 || y < 0 || x >= gridWidth || y >= gridHeight) && options.initial >= 0) {
            int[] source = new int[2]; anchor.getLocationOnScreen(source);
            if (rawX >= source[0] && rawX < source[0] + anchor.getWidth()
                    && rawY >= source[1] && rawY < source[1] + anchor.getHeight()) {
                int columns = Math.min(options.columns, options.choices.size());
                x = (selection.column(options.initial) + selection.span(options.initial) / 2f) * gridWidth / columns;
                y = (selection.row(options.initial) + 0.5f) * gridHeight / selection.rows();
            }
        }
        return new float[]{x, y};
    }

    void move(float rawX, float rawY) {
        if (window == null) return;
        float[] point = coordinates(rawX, rawY);
        highlight(selection.hover(point[0], point[1], gridWidth, gridHeight));
    }

    void release(float rawX, float rawY) {
        if (window == null) return;
        float[] point = coordinates(rawX, rawY);
        int index = selection.release(point[0], point[1], gridWidth, gridHeight);
        Runnable action = index < 0 ? null : options.choices.get(index).action;
        cancel();
        if (action != null) action.run();
    }

    private void highlight(int index) {
        if (selected == index) return;
        selected = index;
        for (int i = 0; i < cells.size(); i++) {
            cells.get(i).setBackground(i == index ? rounded(theme.selection, Ui.dp(anchor.getContext(), 10)) : null);
        }
    }

    void cancel() {
        if (selection != null) selection.cancel();
        if (window != null) { window.dismiss(); window = null; }
        cells.clear(); selected = -1;
    }

    void cancelFor(View owner) { if (anchor == owner) cancel(); }
    void moveFor(View owner, float x, float y) { if (anchor == owner) move(x, y); }
    void releaseFor(View owner, float x, float y) { if (anchor == owner) release(x, y); }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color); drawable.setCornerRadius(radius); return drawable;
    }
}
