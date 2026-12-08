package app.conpocket;

import android.content.Context;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

final class Ui {
    static final int BACKGROUND = Color.rgb(245, 247, 242);
    static final int INK = Color.rgb(31, 49, 43);
    static final int GREEN = Color.rgb(36, 117, 101);
    static final int MUTED = Color.rgb(93, 111, 103);
    private static final StickerPreviewLoader PREVIEWS = new StickerPreviewLoader();

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context context, int padding) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        int p = dp(context, padding);
        layout.setPadding(p, p, p, p);
        layout.setBackgroundColor(BACKGROUND);
        return layout;
    }

    static TextView text(Context context, String value, int size, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(INK);
        view.setLineSpacing(dp(context, 3), 1f);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    static Button button(Context context, String label, boolean primary, View.OnClickListener action) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTextColor(primary ? Color.WHITE : GREEN);
        GradientDrawable background = new GradientDrawable();
        background.setColor(primary ? GREEN : Color.WHITE);
        background.setCornerRadius(dp(context, 14));
        if (!primary) background.setStroke(dp(context, 1), Color.rgb(215, 226, 217));
        button.setBackground(background);
        button.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(context, 48));
        params.setMargins(0, dp(context, 5), 0, dp(context, 5));
        button.setLayoutParams(params);
        button.setOnClickListener(action);
        return button;
    }

    static GridView grid(Context context) {
        GridView grid = new GridView(context);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(context, 84));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(context, 8));
        grid.setVerticalSpacing(dp(context, 8));
        grid.setPadding(0, dp(context, 8), 0, dp(context, 8));
        grid.setClipToPadding(false);
        grid.setSelector(android.R.color.transparent);
        return grid;
    }

    static void previewSize(ImageDecoder decoder, ImageDecoder.ImageInfo info, ImageDecoder.Source source) {
        int width = info.getSize().getWidth();
        int height = info.getSize().getHeight();
        float scale = Math.min(1f, 240f / Math.max(width, height));
        decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
    }

    static void stop(ImageView image) {
        if (image.getDrawable() instanceof AnimatedImageDrawable animation) animation.stop();
    }

    static void animate(ImageView image, Drawable drawable) {
        stop(image);
        image.setImageDrawable(drawable);
        if (drawable instanceof AnimatedImageDrawable animation) animation.start();
    }

    static void loadPreview(ImageView target, StickerStore.Sticker sticker) {
        PREVIEWS.load(target, sticker);
    }

    static final class StickerAdapter extends BaseAdapter {
        private final Context context;
        private final List<StickerStore.Sticker> stickers;
        private final java.util.function.Predicate<StickerStore.Sticker> supported;

        StickerAdapter(Context context, List<StickerStore.Sticker> stickers,
                       java.util.function.Predicate<StickerStore.Sticker> supported) {
            this.context = context;
            this.stickers = stickers;
            this.supported = supported;
        }

        @Override public int getCount() { return stickers.size(); }
        @Override public StickerStore.Sticker getItem(int position) { return stickers.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout cell;
            ImageView image;
            TextView label;
            if (recycled instanceof LinearLayout) {
                cell = (LinearLayout) recycled;
                image = (ImageView) cell.getChildAt(0);
                label = (TextView) cell.getChildAt(1);
            } else {
                cell = column(context, 6);
                GradientDrawable background = new GradientDrawable();
                background.setColor(Color.WHITE);
                background.setCornerRadius(dp(context, 14));
                cell.setBackground(background);
                cell.setGravity(Gravity.CENTER);
                image = new ImageView(context);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(image, new LinearLayout.LayoutParams(-1, dp(context, 66)));
                label = text(context, "", 10, false);
                label.setMaxLines(1);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                cell.addView(label, new LinearLayout.LayoutParams(-1, dp(context, 18)));
            }
            StickerStore.Sticker sticker = getItem(position);
            cell.setContentDescription(sticker.name);
            cell.setAlpha(supported.test(sticker) ? 1f : 0.4f);
            label.setText(sticker.mime.equals("image/gif") ? "GIF · " + sticker.name : sticker.name);
            loadPreview(image, sticker);
            return cell;
        }
    }
}
