package app.conpocket;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Recycled image rows in the same vertical list as the app's controls and footer. */
final class StickerRowsAdapter extends BaseAdapter {
    private final Context context;
    private final List<StickerStore.Sticker> items;
    private final Ui.StickerAdapter cells;
    private final Consumer<StickerStore.Sticker> preview, manage;
    private int columns = 1;

    StickerRowsAdapter(Context context, List<StickerStore.Sticker> items,
                       Consumer<StickerStore.Sticker> preview, Consumer<StickerStore.Sticker> manage) {
        this.context = context; this.items = new ArrayList<>(items);
        this.preview = preview; this.manage = manage;
        cells = new Ui.StickerAdapter(context, this.items, sticker -> true);
        resize(context.getResources().getDisplayMetrics().widthPixels);
    }

    void resize(int width) {
        if (width <= 0) return;
        int next = Math.max(1, (width - Ui.dp(context, 32)) / Ui.dp(context, 92));
        if (columns != next) { columns = next; notifyDataSetChanged(); }
    }

    @Override public int getCount() { return items.isEmpty() ? 1 : (items.size() + columns - 1) / columns; }
    @Override public List<StickerStore.Sticker> getItem(int position) {
        if (items.isEmpty()) return Collections.emptyList();
        int start = position * columns;
        return items.subList(start, Math.min(items.size(), start + columns));
    }
    @Override public long getItemId(int position) { return position; }
    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int position) { return items.isEmpty() ? 1 : 0; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        if (items.isEmpty()) {
            TextView empty = recycled instanceof TextView label ? label
                    : Ui.text(context, "아직 주머니가 비었어요.\n자주 쓰는 짤과 이모티콘을 등록해 보세요.", 16, false);
            empty.setGravity(Gravity.CENTER); empty.setTextColor(Ui.MUTED);
            empty.setPadding(Ui.dp(context, 20), Ui.dp(context, 48), Ui.dp(context, 20), Ui.dp(context, 48));
            return empty;
        }
        LinearLayout row = recycled instanceof LinearLayout old ? old : new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(context, 16), Ui.dp(context, 4), Ui.dp(context, 16), Ui.dp(context, 4));
        while (row.getChildCount() > columns) {
            View removed = row.getChildAt(row.getChildCount() - 1); release(removed); row.removeView(removed);
        }
        for (int column = 0; column < columns; column++) {
            int index = position * columns + column;
            View old = row.getChildAt(column);
            View cell;
            if (index < items.size()) {
                StickerStore.Sticker sticker = items.get(index);
                cell = cells.getView(index, old instanceof LinearLayout ? old : null, row);
                cell.setTag(sticker); cell.setFocusable(true);
                cell.setOnClickListener(view -> preview.accept(sticker));
                cell.setOnLongClickListener(view -> { manage.accept(sticker); return true; });
            } else cell = old != null && !(old instanceof LinearLayout) ? old : new View(context);
            if (old != cell) {
                if (old != null) { release(old); row.removeViewAt(column); }
                row.addView(cell, column);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            params.setMargins(Ui.dp(context, 4), 0, Ui.dp(context, 4), 0);
            cell.setLayoutParams(params);
        }
        return row;
    }

    private void release(View view) {
        if (view instanceof ImageView image) { Ui.stop(image); image.setTag(null); image.setImageDrawable(null); }
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) release(group.getChildAt(i));
    }
}
