package app.conpocket;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

final class ClipboardAdapter extends BaseAdapter {
    private final Context context;
    private final List<ClipboardStore.Entry> entries;
    private final KeyboardTheme theme;
    private final KeyboardPanel.Listener listener;
    private final boolean pinMode;
    private final java.util.Map<String,Boolean> pending;
    private final java.util.function.Consumer<ClipboardStore.Entry> toggle;
    ClipboardAdapter(Context context, List<ClipboardStore.Entry> entries, KeyboardTheme theme,
                     KeyboardPanel.Listener listener, boolean pinMode, java.util.Map<String,Boolean> pending,
                     java.util.function.Consumer<ClipboardStore.Entry> toggle) {
        this.context = context; this.entries = entries; this.theme = theme; this.listener = listener;
        this.pinMode = pinMode; this.pending = pending; this.toggle = toggle;
    }
    @Override public int getCount() { return entries.size(); }
    @Override public ClipboardStore.Entry getItem(int index) { return entries.get(index); }
    @Override public long getItemId(int index) { return index; }
    @Override public View getView(int position, View recycled, ViewGroup parent) {
        ClipboardStore.Entry entry = getItem(position);
        boolean pinned = pending.getOrDefault(entry.key, entry.pinned);
        LinearLayout card = new LinearLayout(context); card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(6, 6, 6, 3);
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(pinMode && pinned ? theme.selection : theme.special);
        background.setCornerRadius(Ui.dp(context, 10)); card.setBackground(background);
        if (entry.isImage()) {
            ImageView image = new ImageView(context); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription("클립보드 이미지");
            try { Ui.loadPreview(image, new ClipboardStore(context).image(entry)); }
            catch (java.io.IOException exception) { image.setImageResource(android.R.drawable.ic_menu_report_image); }
            card.addView(image, new LinearLayout.LayoutParams(-1, Ui.dp(context, 76)));
        } else {
            TextView text = Ui.text(context, entry.text, 13, false); text.setTextColor(theme.ink);
            text.setMaxLines(4); text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(text, new LinearLayout.LayoutParams(-1, Ui.dp(context, 76)));
        }
        card.setOnClickListener(view -> { if (pinMode) toggle.accept(entry); else listener.clipboardPaste(entry); });
        ImageView delete = new ImageView(context);
        delete.setScaleType(ImageView.ScaleType.FIT_CENTER);
        delete.setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 4));
        delete.setImageDrawable(new IconDrawable(pinMode && pinned ? IconDrawable.Symbol.CHECK
                : pinMode || pinned ? IconDrawable.Symbol.PIN : IconDrawable.Symbol.TRASH, theme.ink));
        delete.setContentDescription(pinMode ? (pinned ? "고정 선택 해제" : "고정 선택") : pinned ? "고정된 항목" : "이 클립보드 항목 삭제");
        if (pinMode) delete.setOnClickListener(view -> toggle.accept(entry));
        else if (!pinned) delete.setOnClickListener(view -> listener.clipboardDelete(entry));
        card.addView(delete, new LinearLayout.LayoutParams(-1, Ui.dp(context, 28)));
        return card;
    }
}
