package app.conpocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Named saved themes remain independent from the active keyboard and built-in presets. */
public final class ThemeGalleryActivity extends Activity {
    private ThemeStore store;private LinearLayout content;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new ThemeStore(this);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);content=Ui.column(this,18);scroll.addView(content);
        scroll.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        setContentView(scroll);
    }
    @Override protected void onResume(){super.onResume();render();}
    private void render(){
        content.removeAllViews();TextView title=Ui.text(this,"내 키보드 테마",25,true);content.addView(title);
        content.addView(Ui.button(this,"+ 새 테마 만들기",true,view->startActivity(new Intent(this,ThemeEditorActivity.class))));
        content.addView(Ui.text(this,"저장한 테마",17,true));
        GridLayout saved=new GridLayout(this);saved.setColumnCount(2);int index=0;
        for(ThemeStore.SavedTheme theme:store.listSaved()){
            addCard(saved,index++,theme.name,theme.theme,theme.id.equals(store.activeNamedId()),
                    ()->{store.activateNamed(theme.id);render();},
                    ()->startActivity(new Intent(this,ThemeEditorActivity.class).putExtra(ThemeEditorActivity.EXTRA_THEME_ID,theme.id)),
                    ()->new AlertDialog.Builder(this).setTitle("테마 삭제").setMessage("‘"+theme.name+"’을 저장 목록에서 삭제할까요?")
                            .setNegativeButton("취소",null).setPositiveButton("삭제",(dialog,which)->{store.deleteNamed(theme.id);WallpaperDrafts.discardUnused(this,java.util.Arrays.asList(theme.theme.wallpaper,theme.baseline.wallpaper));render();}).show());
        }
        if(index==0){TextView empty=Ui.text(this,"만든 테마를 이름과 함께 저장해 보세요.",13,false);empty.setPadding(0,Ui.dp(this,14),0,Ui.dp(this,16));content.addView(empty);}
        content.addView(saved,new LinearLayout.LayoutParams(-1,-2));
        TextView builtins=Ui.text(this,"기본 테마",17,true);builtins.setPadding(0,Ui.dp(this,18),0,Ui.dp(this,10));content.addView(builtins);
        GridLayout presets=new GridLayout(this);presets.setColumnCount(2);index=0;
        for(KeyboardTheme theme:KeyboardTheme.ALL)addCard(presets,index++,theme.title,theme,theme.id.equals(store.current().id),
                ()->{store.selectPreset(theme.id);render();},()->startActivity(new Intent(this,ThemeEditorActivity.class).putExtra(ThemeEditorActivity.EXTRA_PRESET_ID,theme.id)),null);
        content.addView(presets,new LinearLayout.LayoutParams(-1,-2));
    }
    private void addCard(GridLayout grid,int index,String name,KeyboardTheme theme,boolean active,Runnable apply,Runnable edit,Runnable delete){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);int padding=Ui.dp(this,8);card.setPadding(padding,padding,padding,padding);
        GradientDrawable background=new GradientDrawable();background.setColor(Color.WHITE);background.setCornerRadius(Ui.dp(this,16));background.setStroke(Ui.dp(this,active?2:1),active?0xFF2C7D68:0xFFE0E5E8);card.setBackground(background);
        card.addView(new Miniature(theme),new LinearLayout.LayoutParams(-1,Ui.dp(this,116)));
        TextView title=Ui.text(this,name,14,true);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(0,Ui.dp(this,8),0,0);card.addView(title);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
        Button use=new Button(this);use.setText(active?"사용 중":"적용");use.setTextSize(12);use.setAllCaps(false);use.setBackgroundColor(Color.TRANSPARENT);use.setTextColor(0xFF246C5A);use.setContentDescription("테마 적용: "+name);use.setOnClickListener(view->apply.run());actions.addView(use,new LinearLayout.LayoutParams(0,Ui.dp(this,44),1));
        ImageButton pencil=new ImageButton(this);pencil.setImageDrawable(new IconDrawable(IconDrawable.Symbol.STYLE,0xFF415564));pencil.setBackgroundColor(Color.TRANSPARENT);pencil.setScaleType(ImageView.ScaleType.FIT_CENTER);pencil.setPadding(Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10),Ui.dp(this,10));pencil.setContentDescription("테마 편집: "+name);pencil.setOnClickListener(view->edit.run());actions.addView(pencil,new LinearLayout.LayoutParams(Ui.dp(this,40),Ui.dp(this,44)));
        if(delete!=null){ImageButton remove=new ImageButton(this);remove.setImageDrawable(new IconDrawable(IconDrawable.Symbol.TRASH,0xFF687785));remove.setBackgroundColor(Color.TRANSPARENT);remove.setScaleType(ImageView.ScaleType.FIT_CENTER);remove.setPadding(Ui.dp(this,11),Ui.dp(this,11),Ui.dp(this,11),Ui.dp(this,11));remove.setContentDescription("테마 삭제: "+name);remove.setOnClickListener(view->delete.run());actions.addView(remove,new LinearLayout.LayoutParams(Ui.dp(this,36),Ui.dp(this,44)));}
        card.addView(actions);GridLayout.LayoutParams params=new GridLayout.LayoutParams();params.width=0;params.height=-2;params.columnSpec=GridLayout.spec(index%2,1f);params.rowSpec=GridLayout.spec(index/2);params.setMargins(Ui.dp(this,4),Ui.dp(this,5),Ui.dp(this,4),Ui.dp(this,5));grid.addView(card,params);
    }
    private Bitmap thumbnail(String token){
        try{java.io.File file=new WallpaperStore(this).resolve(token);if(!file.isFile())return null;
            BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=4;
            return BitmapFactory.decodeFile(file.getPath(),options);
        }catch(java.io.IOException|RuntimeException failure){return null;}
    }
    private final class Miniature extends View {
        private final KeyboardTheme theme;private final Bitmap wallpaper;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Miniature(KeyboardTheme theme){super(ThemeGalleryActivity.this);this.theme=theme;wallpaper=thumbnail(theme.wallpaper);setContentDescription("테마 미리보기");}
        @Override protected void onDraw(Canvas canvas){
            KeyboardSurfaceDrawable background=new KeyboardSurfaceDrawable(theme,wallpaper);background.setBounds(0,0,getWidth(),getHeight());background.draw(canvas);
            paint.setColor(theme.toolbar);canvas.drawRect(0,0,getWidth(),getHeight()*.14f,paint);
            float width=getWidth()/10f,height=getHeight()*.18f;
            for(int row=0;row<4;row++)for(int col=0;col<10;col++){
                int x=Math.round(col*width+2),y=Math.round(getHeight()*.19f+row*getHeight()*.2f);KeycapDrawable key=new KeycapDrawable(theme,row==0?theme.special:theme.key);key.setBounds(x,y,Math.round(x+width-4),Math.round(y+height));key.draw(canvas);
                paint.setColor(row==0?theme.specialInk:theme.ink);paint.setTextSize(height*.53f);paint.setTextAlign(Paint.Align.CENTER);canvas.drawText(row==0?String.valueOf(col):"가",x+(width-4)/2,y+height*.7f,paint);
            }
        }
    }
}
