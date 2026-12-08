package app.conpocket;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import java.util.*;
import java.util.function.Consumer;

/** Live keyboard preview and independently accessible color hotspot hit targets. */
final class ThemePreviewView extends ViewGroup {
    private KeyboardTheme theme=KeyboardTheme.find("light");private Bitmap wallpaper;
    private String wallpaperToken="";private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final EnumSet<KeyboardTheme.Role> overrides=EnumSet.noneOf(KeyboardTheme.Role.class);
    private final Map<KeyboardTheme.Role,Hotspot> hotspots=new EnumMap<>(KeyboardTheme.Role.class);
    private final Hotspot image;
    ThemePreviewView(Context context,Consumer<KeyboardTheme.Role> select,Runnable selectImage){
        super(context);setWillNotDraw(false);setContentDescription("키보드 테마 미리보기");
        for(KeyboardTheme.Role role:KeyboardTheme.Role.values()){
            Hotspot point=new Hotspot(context,role);point.setContentDescription(role.title+" 색상");
            point.setOnClickListener(view->select.accept(role));hotspots.put(role,point);addView(point);
        }
        image=new Hotspot(context,null);image.setContentDescription("키보드 배경 이미지");image.setOnClickListener(view->selectImage.run());addView(image);
    }
    void setTheme(KeyboardTheme value,Set<KeyboardTheme.Role> edited){
        theme=value;overrides.clear();overrides.addAll(edited);
        if(!wallpaperToken.equals(value.wallpaper)){wallpaperToken=value.wallpaper;wallpaper=new WallpaperStore(getContext()).read(value.wallpaper);}
        invalidate();for(Hotspot point:hotspots.values())point.invalidate();image.invalidate();
    }
    private float scale(){return Math.max(.01f,Math.min((getWidth()-Ui.dp(getContext(),12))/1080f,getHeight()/1150f));}
    private float left(float s){return(getWidth()-1080*s)/2;}
    private float top(float s){return(getHeight()-1150*s)/2;}
    private float[] position(KeyboardTheme.Role role){return switch(role){
        case BACKGROUND->new float[]{1000,90};case KEY->new float[]{860,1040};case FUNCTION->new float[]{200,1040};
        case KEY_TEXT->new float[]{560,1040};case FUNCTION_TEXT->new float[]{120,790};case TOOLBAR->new float[]{820,100};
        case TOOLBAR_TEXT->new float[]{620,100};case PRESSED->new float[]{240,510};case POPUP->new float[]{260,100};
        case POPUP_TEXT->new float[]{240,320};case BORDER->new float[]{1000,790};};}
    @Override protected void onMeasure(int width,int height){
        int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height);
        if(MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED)h=Math.round(w*1150f/1080);
        setMeasuredDimension(w,h);int size=Ui.dp(getContext(),40);
        for(int i=0;i<getChildCount();i++)getChildAt(i).measure(MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        float s=scale();for(Map.Entry<KeyboardTheme.Role,Hotspot> entry:hotspots.entrySet())place(entry.getValue(),position(entry.getKey()),s);
        place(image,new float[]{1000,550},s);
    }
    private void place(View child,float[] point,float s){int x=Math.round(left(s)+point[0]*s),y=Math.round(top(s)+point[1]*s),half=child.getMeasuredWidth()/2;child.layout(x-half,y-half,x+half,y+half);}
    @Override protected void onDraw(Canvas canvas){
        float s=scale();canvas.save();canvas.translate(left(s),top(s));canvas.scale(s,s);
        canvas.save();canvas.translate(40,170);canvas.scale(1000f/1080,1000f/1080);drawKeyboard(canvas);canvas.restore();
        paint.setColor(theme.popup);canvas.drawRoundRect(160,130,285,305,24,24,paint);
        paint.setColor(theme.popupInk);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(84);canvas.drawText("ㅂ",222,252,paint);
        canvas.restore();
    }
    private void drawKeyboard(Canvas canvas){
        KeyboardSurfaceDrawable background=new KeyboardSurfaceDrawable(theme,wallpaper);background.setBounds(0,0,1080,882);background.draw(canvas);
        paint.setColor(theme.toolbar);canvas.drawRect(0,0,1080,132,paint);
        IconDrawable.Symbol[] symbols={IconDrawable.Symbol.CHEVRON_UP,IconDrawable.Symbol.CHEVRON_DOWN,
                IconDrawable.Symbol.CLIPBOARD,IconDrawable.Symbol.STICKERS,IconDrawable.Symbol.CHEVRON_LEFT,IconDrawable.Symbol.CHEVRON_RIGHT};
        float[] weights={0.8f,0.8f,1.1f,0.85f,0.8f,0.8f};float toolbarX=15;
        for(int i=0;i<symbols.length;i++){float width=1050*weights[i]/5.15f;icon(canvas,symbols[i],theme.toolbarInk,toolbarX+(width-48)/2,42,48);toolbarX+=width;}
        String[] letters={"ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ","ㅁㄴㅇㄹㅎㅗㅓㅏㅣ","ㅋㅌㅊㅍㅠㅜㅡ"};
        for(int i=0;i<10;i++)key(canvas,23+i*105,154,89,96,String.valueOf("1234567890".charAt(i)),true,false);
        for(int row=0;row<3;row++)for(int i=0;i<letters[row].length();i++){
            float x=row==1?75.5f+i*105:row==2?179.5f+i*105:23+i*105;
            key(canvas,x,284+row*150,89,116,String.valueOf(letters[row].charAt(i)),false,row==0&&i==1);
        }
        keyIcon(canvas,23,584,125,116,IconDrawable.Symbol.SHIFT);keyIcon(canvas,932,584,125,116,IconDrawable.Symbol.BACKSPACE);
        key(canvas,23,734,128,116,"!#1",true,false);key(canvas,167,734,89,116,"한/영",true,false);
        key(canvas,272,734,89,116,",",false,false);key(canvas,377,734,417,116,"한국어",false,false);
        key(canvas,811,734,88,116,".",false,false);keyIcon(canvas,916,734,141,116,IconDrawable.Symbol.ENTER);
    }
    private void key(Canvas canvas,float x,float y,float w,float h,String label,boolean function,boolean pressed){
        KeycapDrawable drawable=new KeycapDrawable(theme,pressed?theme.selection:function?theme.special:theme.key);
        drawable.setBounds((int)x,(int)y,(int)(x+w),(int)(y+h));drawable.draw(canvas);
        paint.setColor(function?theme.specialInk:theme.ink);paint.setTextSize(label.length()>2?30:48);paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label,x+w/2,y+h/2-(paint.ascent()+paint.descent())/2,paint);
    }
    private void keyIcon(Canvas canvas,float x,float y,float w,float h,IconDrawable.Symbol symbol){
        key(canvas,x,y,w,h,"",true,false);icon(canvas,symbol,theme.specialInk,x+(w-56)/2,y+(h-56)/2,56);
    }
    private void icon(Canvas canvas,IconDrawable.Symbol symbol,int color,float x,float y,int size){IconDrawable drawable=new IconDrawable(symbol,color);drawable.setBounds((int)x,(int)y,(int)x+size,(int)y+size);drawable.draw(canvas);}
    private final class Hotspot extends View {
        private final KeyboardTheme.Role role;private final Paint marker=new Paint(Paint.ANTI_ALIAS_FLAG);
        Hotspot(Context context,KeyboardTheme.Role role){super(context);this.role=role;setFocusable(true);setClickable(true);setHapticFeedbackEnabled(false);}
        @Override protected void onDraw(Canvas canvas){
            float x=getWidth()/2f,y=getHeight()/2f,r=getWidth()*.39f;
            if(role==null){marker.setColor(0xFF202B36);canvas.drawCircle(x,y,r,marker);IconDrawable icon=new IconDrawable(IconDrawable.Symbol.IMAGE,Color.WHITE);int size=Ui.dp(getContext(),21);icon.setBounds((int)x-size/2,(int)y-size/2,(int)x+size/2,(int)y+size/2);icon.draw(canvas);return;}
            if(overrides.contains(role)){marker.setColor(theme.color(role));canvas.drawCircle(x,y,r,marker);}
            marker.setStyle(Paint.Style.STROKE);marker.setStrokeWidth(Ui.dp(getContext(),3));marker.setColor(Color.WHITE);canvas.drawCircle(x,y,r,marker);
            marker.setStrokeWidth(Ui.dp(getContext(),1));marker.setColor(0xFF536576);
            marker.setPathEffect(overrides.contains(role)?null:new DashPathEffect(new float[]{Ui.dp(getContext(),3),Ui.dp(getContext(),3)},0));canvas.drawCircle(x,y,r,marker);
            marker.setPathEffect(null);marker.setStyle(Paint.Style.FILL);
        }
    }
}
