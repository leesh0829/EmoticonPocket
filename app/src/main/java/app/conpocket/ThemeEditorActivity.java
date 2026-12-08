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
import java.util.*;

/** Draft-only theme studio: preview changes until the explicit Save action. */
public final class ThemeEditorActivity extends Activity {
    static final int PICK_BACKGROUND=40,CROP_BACKGROUND=41;
    static final String EXTRA_THEME_ID="theme_id",EXTRA_PRESET_ID="preset_id";
    private String editingId="",editingName="";
    private final java.util.Set<String> createdWallpapers=new java.util.HashSet<>();
    private KeyboardTheme draft,base;
    private final EnumSet<KeyboardTheme.Role> edited=EnumSet.noneOf(KeyboardTheme.Role.class);
    private ThemePreviewView preview;private LinearLayout options;private TextView help;
    private Button colorsTab,stylesTab;private boolean styles;
    private ThemeStore store;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new ThemeStore(this);draft=store.current();base=draft;
        editingId=getIntent().getStringExtra(EXTRA_THEME_ID)==null?"":getIntent().getStringExtra(EXTRA_THEME_ID);
        String baselineId=editingId.isEmpty()?store.activeNamedId():editingId;
        for(ThemeStore.SavedTheme saved:store.listSaved())if(saved.id.equals(baselineId)){
            base=saved.baseline;if(!editingId.isEmpty()){draft=saved.theme;editingName=saved.name;}break;
        }
        String preset=getIntent().getStringExtra(EXTRA_PRESET_ID);
        if(preset!=null){draft=KeyboardTheme.find(preset);base=draft;editingId="";}
        if(editingName.isEmpty())editingName="내 테마 "+(store.listSaved().size()+1);
        for(KeyboardTheme.Role role:KeyboardTheme.Role.values())if(draft.color(role)!=base.color(role))edited.add(role);
        // Original tokens become eligible only after all saved/active references disappear.
        createdWallpapers.add(draft.wallpaper);createdWallpapers.add(base.wallpaper);
        if(state!=null){edited.clear();editingId=state.getString("editing_id",editingId);editingName=state.getString("editing_name",editingName);createdWallpapers.addAll(state.getStringArrayList("new_wallpapers")==null?new ArrayList<String>():state.getStringArrayList("new_wallpapers"));draft=readTheme(state,"draft",draft);base=readTheme(state,"base",base);styles=state.getBoolean("styles");
            for(String name:state.getStringArrayList("edited")==null?new ArrayList<String>():state.getStringArrayList("edited"))try{edited.add(KeyboardTheme.Role.valueOf(name));}catch(IllegalArgumentException ignored){}
        }
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xFFF4F5F7);
        root.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(10),0,dp(10),0);
        header.addView(icon(IconDrawable.Symbol.LEFT,"테마 편집 취소",view->finish()));
        TextView title=Ui.text(this,"키보드 꾸미기",20,true);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(icon(IconDrawable.Symbol.PALETTE,"기본 테마 선택",view->presets()));
        header.addView(icon(IconDrawable.Symbol.SAVE,"테마 저장",view->requestSave()));
        root.addView(header,new LinearLayout.LayoutParams(-1,dp(60)));
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        preview=new ThemePreviewView(this,this::editRole,this::imageMenu);
        help=Ui.text(this,"점선 원을 눌러 부분별 색상을 바꿔 보세요.",12,false);help.setGravity(Gravity.CENTER);help.setTextColor(0xFF657482);
        if(getResources().getConfiguration().screenHeightDp<520){
            ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));scroll.addView(body);
            body.addView(preview,new LinearLayout.LayoutParams(-1,dp(370)));
        }else{root.addView(body,new LinearLayout.LayoutParams(-1,0,1));body.addView(preview,new LinearLayout.LayoutParams(-1,0,1));}
        body.addView(help,new LinearLayout.LayoutParams(-1,dp(30)));
        LinearLayout tray=new LinearLayout(this);tray.setOrientation(LinearLayout.VERTICAL);tray.setPadding(dp(14),dp(16),dp(14),dp(8));
        GradientDrawable card=new GradientDrawable();card.setColor(Color.WHITE);card.setCornerRadii(new float[]{dp(26),dp(26),dp(26),dp(26),0,0,0,0});tray.setBackground(card);tray.setElevation(dp(3));
        options=new LinearLayout(this);options.setGravity(Gravity.CENTER_VERTICAL);tray.addView(options,new LinearLayout.LayoutParams(-1,dp(112)));
        LinearLayout tabs=new LinearLayout(this);colorsTab=tab("색상","색상 탭",false);stylesTab=tab("키캡 스타일","키캡 스타일 탭",true);
        tabs.addView(colorsTab,new LinearLayout.LayoutParams(0,dp(54),1));tabs.addView(stylesTab,new LinearLayout.LayoutParams(0,dp(54),1));tray.addView(tabs);
        body.addView(tray,new LinearLayout.LayoutParams(-1,dp(206)));setContentView(root);refresh(true);
    }
    private int dp(int size){return Ui.dp(this,size);}
    private ImageButton icon(IconDrawable.Symbol symbol,String label,View.OnClickListener click){ImageButton button=new ImageButton(this);button.setImageDrawable(new IconDrawable(symbol,0xFF263642));button.setScaleType(ImageView.ScaleType.FIT_CENTER);button.setContentDescription(label);button.setBackgroundColor(Color.TRANSPARENT);button.setPadding(dp(12),dp(12),dp(12),dp(12));button.setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(44)));button.setHapticFeedbackEnabled(false);button.setOnClickListener(click);return button;}
    private Button tab(String title,String label,boolean style){Button button=new Button(this);button.setText(title);button.setAllCaps(false);button.setTextSize(15);button.setContentDescription(label);button.setBackgroundColor(Color.TRANSPARENT);button.setOnClickListener(view->{styles=style;refresh(true);});return button;}
    private void refresh(boolean choices){preview.setTheme(draft,edited);colorsTab.setTextColor(styles?0xFF85909A:0xFF172B3A);stylesTab.setTextColor(styles?0xFF172B3A:0xFF85909A);if(choices)refreshChoices();}
    private void refreshChoices(){
        options.removeAllViews();if(!styles){
            PaletteCircle seed=new PaletteCircle(draft.seed,draft.seed,true);seed.setContentDescription("기준 색상 선택");
            seed.setOnClickListener(view->chooseSeed());options.addView(seed,new LinearLayout.LayoutParams(dp(70),dp(86)));
            View separator=new View(this);separator.setBackgroundColor(0xFFE0E5EA);options.addView(separator,new LinearLayout.LayoutParams(dp(1),dp(56)));
            HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);scroll.addView(row);
            List<KeyboardTheme> recommendations=ThemePalette.recommend(draft.seed);
            for(int i=0;i<recommendations.size();i++){KeyboardTheme recommendation=recommendations.get(i);PaletteCircle circle=new PaletteCircle(recommendation.key,recommendation.surface,false);
                circle.setContentDescription("추천 테마 "+(i+1));circle.setOnClickListener(view->{String wallpaper=draft.wallpaper,style=draft.keycap;draft=recommendation.withStyle(style).withWallpaper(wallpaper);base=draft;edited.clear();refresh(false);});row.addView(circle,new LinearLayout.LayoutParams(dp(70),dp(86)));}
            options.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));
        }else{
            HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);LinearLayout row=new LinearLayout(this);scroll.addView(row);
            for(String style:KeyboardTheme.STYLES){LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);item.setContentDescription("키캡 스타일: "+KeyboardTheme.styleTitle(style));
                View sample=new View(this);sample.setBackground(new KeycapDrawable(draft.withStyle(style),draft.key));item.addView(sample,new LinearLayout.LayoutParams(dp(52),dp(54)));
                TextView label=Ui.text(this,KeyboardTheme.styleTitle(style),10,false);label.setGravity(Gravity.CENTER);label.setTextColor(style.equals(draft.keycap)?0xFF1C594A:0xFF71808C);item.addView(label,new LinearLayout.LayoutParams(-1,dp(26)));
                item.setOnClickListener(view->{draft=draft.withStyle(style);refresh(true);});row.addView(item,new LinearLayout.LayoutParams(dp(72),dp(90)));}
            options.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        }
    }
    private void requestSave(){
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(editingName);name.setSelectAllOnFocus(true);name.setContentDescription("테마 이름");
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle("테마 이름").setView(name).setNegativeButton("취소",null).setPositiveButton("저장",null);
        if(!editingId.isEmpty())builder.setNeutralButton("새 테마로 저장",null);
        AlertDialog dialog=builder.create();dialog.setOnShowListener(ignored->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->saveNamed(dialog,name,false));
            if(!editingId.isEmpty())dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view->saveNamed(dialog,name,true));
        });dialog.show();
    }
    private void saveNamed(AlertDialog dialog,EditText name,boolean copy){
        try{String title=name.getText().toString();
            if(editingId.isEmpty()||copy)editingId=store.saveNamed(title,draft,base);else store.updateNamed(editingId,title,draft,base);
            editingName=title.trim();dialog.dismiss();setResult(RESULT_OK);finish();
        }catch(IllegalArgumentException invalid){name.setError(invalid.getMessage());}
        catch(IllegalStateException failure){Toast.makeText(this,"테마를 저장하지 못했어요.",Toast.LENGTH_SHORT).show();}
    }
    private void editRole(KeyboardTheme.Role role){
        KeyboardTheme before=draft;boolean wasEdited=edited.contains(role);help.setText(role.title);
        new ColorPickerDialog(this,role.title,draft.color(role),color->{draft=draft.withColor(role,color);edited.add(role);refresh(false);},
                ()->{draft=before;if(!wasEdited)edited.remove(role);refresh(false);},()->refresh(false),
                ()->{draft=draft.withColor(role,base.color(role));edited.remove(role);refresh(false);});
    }
    private void chooseSeed(){KeyboardTheme before=draft,beforeBase=base;EnumSet<KeyboardTheme.Role> previous=edited.clone();
        new ColorPickerDialog(this,"기준 색상",draft.seed,color->{draft=ThemePalette.recommend(color).get(0).withStyle(before.keycap).withWallpaper(before.wallpaper);base=draft;edited.clear();refresh(false);},
                ()->{draft=before;base=beforeBase;edited.clear();edited.addAll(previous);refresh(true);},()->refresh(true),null);
    }
    private void presets(){String[] titles=new String[KeyboardTheme.ALL.length];for(int i=0;i<titles.length;i++)titles[i]=KeyboardTheme.ALL[i].title;
        new AlertDialog.Builder(this).setTitle("기본 테마").setItems(titles,(dialog,which)->{draft=KeyboardTheme.ALL[which];base=draft;edited.clear();refresh(true);}).setNegativeButton("취소",null).show();}
    private void imageMenu(){
        if(draft.wallpaper.isEmpty()){pickImage();return;}
        new AlertDialog.Builder(this).setTitle("배경 이미지").setItems(new String[]{"다른 이미지 선택","배경 이미지 없애기"},(dialog,which)->{if(which==0)pickImage();else{draft=draft.withWallpaper("");refresh(false);}}).setNegativeButton("취소",null).show();
    }
    private void pickImage(){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),PICK_BACKGROUND);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null)return;
        if(request==PICK_BACKGROUND&&data.getData()!=null){Intent crop=new Intent(this,WallpaperCropActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(crop,CROP_BACKGROUND);}
        else if(request==CROP_BACKGROUND){String token=data.getStringExtra(WallpaperCropActivity.EXTRA_WALLPAPER);if(token!=null&&new WallpaperStore(this).read(token)!=null){draft=draft.withWallpaper(token);createdWallpapers.add(token);refresh(false);}}
    }
    @Override protected void onDestroy(){
        if(isFinishing()&&!isChangingConfigurations())WallpaperDrafts.discardUnused(this,createdWallpapers);
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("editing_id",editingId);state.putString("editing_name",editingName);state.putStringArrayList("new_wallpapers",new ArrayList<>(createdWallpapers));writeTheme(state,"draft",draft);writeTheme(state,"base",base);state.putBoolean("styles",styles);ArrayList<String> names=new ArrayList<>();for(KeyboardTheme.Role role:edited)names.add(role.name());state.putStringArrayList("edited",names);}
    private static void writeTheme(Bundle state,String prefix,KeyboardTheme theme){for(KeyboardTheme.Role role:KeyboardTheme.Role.values())state.putInt(prefix+role.name(),theme.color(role));state.putString(prefix+"style",theme.keycap);state.putString(prefix+"wallpaper",theme.wallpaper);state.putInt(prefix+"seed",theme.seed);}
    private static KeyboardTheme readTheme(Bundle state,String prefix,KeyboardTheme initial){KeyboardTheme theme=initial;for(KeyboardTheme.Role role:KeyboardTheme.Role.values())theme=theme.withColor(role,state.getInt(prefix+role.name(),theme.color(role)));return theme.withSeed(state.getInt(prefix+"seed",theme.seed)).withStyle(state.getString(prefix+"style",theme.keycap)).withWallpaper(state.getString(prefix+"wallpaper",theme.wallpaper));}
    private final class PaletteCircle extends View {
        final int foreground,background;final boolean seed;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        PaletteCircle(int foreground,int background,boolean seed){super(ThemeEditorActivity.this);this.foreground=foreground;this.background=background;this.seed=seed;setHapticFeedbackEnabled(false);}
        @Override protected void onDraw(Canvas canvas){float x=getWidth()/2f,y=getHeight()/2f,r=dp(seed?24:20);paint.setColor(background);canvas.drawCircle(x+dp(6),y+dp(7),r,paint);paint.setColor(foreground);canvas.drawCircle(x,y,r,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(0x33000000);canvas.drawCircle(x,y,r,paint);paint.setStyle(Paint.Style.FILL);if(seed){IconDrawable icon=new IconDrawable(IconDrawable.Symbol.PALETTE,contrast(foreground));int size=dp(22);icon.setBounds((int)x-size/2,(int)y-size/2,(int)x+size/2,(int)y+size/2);icon.draw(canvas);}}
    }
    private static int contrast(int color){return(Color.red(color)*299+Color.green(color)*587+Color.blue(color)*114)>145000?0xFF182735:Color.WHITE;}
}
