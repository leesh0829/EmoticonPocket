package app.conpocket;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import java.util.List;
import java.util.function.Predicate;

/** Keyboard tiles contain only images; names remain available to accessibility and search. */
final class StickerImageAdapter extends BaseAdapter {
    private final Context context;
    private List<StickerStore.Sticker> items;
    private final Predicate<StickerStore.Sticker> supported;
    private final KeyboardTheme theme;
    StickerImageAdapter(Context context, List<StickerStore.Sticker> items,
                        Predicate<StickerStore.Sticker> supported, KeyboardTheme theme) {
        this.context=context; this.items=items; this.supported=supported; this.theme=theme;
    }
    @Override public int getCount() { return items.size(); }
    void submitItems(List<StickerStore.Sticker> updated) {
        if (items.equals(updated)) return;
        items = new java.util.ArrayList<>(updated); notifyDataSetChanged();
    }
    @Override public StickerStore.Sticker getItem(int position) { return items.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public View getView(int position, View recycled, ViewGroup parent) {
        ImageView image = recycled instanceof ImageView ? (ImageView) recycled : new ImageView(context);
        image.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, Ui.dp(context, 94)));
        image.setPadding(Ui.dp(context,6),Ui.dp(context,6),Ui.dp(context,6),Ui.dp(context,6));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable background = new GradientDrawable(); background.setColor(theme.key);
        background.setCornerRadius(Ui.dp(context,10)); image.setBackground(background);
        StickerStore.Sticker item=getItem(position);
        image.setContentDescription(item.name); image.setAlpha(supported.test(item)?1f:0.4f);
        Ui.loadPreview(image,item); return image;
    }
}
