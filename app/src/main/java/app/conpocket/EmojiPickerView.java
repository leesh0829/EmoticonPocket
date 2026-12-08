package app.conpocket;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.function.Consumer;

/** A local, scrollable Unicode palette; each item is a complete sequence, not a char. */
final class EmojiPickerView extends LinearLayout {
    private final KeyboardTheme theme;
    private final GridView grid;
    private final TextView[] tabs=new TextView[EmojiCatalog.CATEGORIES.length];
    private final Consumer<String> insert;
    private int category=1;
    EmojiPickerView(Context context,KeyboardTheme theme,int tabHeight,Consumer<String> insert) {
        super(context);this.theme=theme;this.insert=insert;setOrientation(VERTICAL);
        HorizontalScrollView strip=new HorizontalScrollView(context);strip.setHorizontalScrollBarEnabled(false);
        LinearLayout categories=new LinearLayout(context);strip.addView(categories);
        addView(strip,new LayoutParams(-1,tabHeight));
        for(int i=0;i<tabs.length;i++) {
            final int index=i;TextView tab=new TextView(context);tabs[i]=tab;
            tab.setText(EmojiCatalog.CATEGORIES[i]);tab.setGravity(Gravity.CENTER);tab.setTextColor(theme.toolbarInk);
            tab.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.min(Ui.dp(context,13),tabHeight*.55f));
            tab.setContentDescription("이모지 분류: "+EmojiCatalog.CATEGORIES[i]);
            tab.setOnClickListener(view -> showCategory(index));
            categories.addView(tab,new LayoutParams(Ui.dp(context,52),tabHeight));
        }
        grid=Ui.grid(context);grid.setContentDescription("이모지 목록");
        grid.setNumColumns(GridView.AUTO_FIT);grid.setColumnWidth(Ui.dp(context,42));
        grid.setHorizontalSpacing(0);grid.setVerticalSpacing(0);
        grid.setOnItemClickListener((parent,view,position,id) -> {
            String emoji=(String)parent.getItemAtPosition(position);
            insert.accept(emoji);EmojiCatalog.remember(context,emoji);
            if(category==0)showCategory(0);
        });
        addView(grid,new LayoutParams(-1,0,1));showCategory(1);
    }
    private void showCategory(int category) {
        this.category=category;
        for(int i=0;i<tabs.length;i++)tabs[i].setBackgroundColor(i==category?theme.selection:theme.toolbar);
        grid.setAdapter(new EmojiAdapter(EmojiCatalog.items(getContext(),category)));
    }
    private final class EmojiAdapter extends BaseAdapter {
        private final List<String> emojis;
        EmojiAdapter(List<String> emojis){this.emojis=emojis;}
        public int getCount(){return emojis.size();}
        public String getItem(int position){return emojis.get(position);}
        public long getItemId(int position){return position;}
        public View getView(int position,View recycled,ViewGroup parent){
            TextView text=recycled instanceof TextView?(TextView)recycled:new TextView(getContext());
            text.setText(getItem(position));text.setGravity(Gravity.CENTER);text.setTextColor(theme.ink);
            text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Ui.dp(getContext(),28));
            text.setContentDescription("이모지 "+getItem(position));
            text.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,Ui.dp(getContext(),46)));
            return text;
        }
    }
}
