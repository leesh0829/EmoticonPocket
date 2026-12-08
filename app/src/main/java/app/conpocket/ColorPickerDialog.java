package app.conpocket;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

/** HSV plane, hue, opacity and exact ARGB input share one live preview value. */
final class ColorPickerDialog {
    private final float[] hsv=new float[3];private int alpha;private boolean updating;
    private final IntConsumer preview;private final EditText code;private final Plane plane;private final SeekBar hue,opacity;
    private final View swatch;private final AlertDialog dialog;
    ColorPickerDialog(Context context,String title,int initial,IntConsumer preview,Runnable cancel,Runnable confirm,Runnable reset){
        this.preview=preview;Color.colorToHSV(initial,hsv);alpha=Color.alpha(initial);
        LinearLayout content=Ui.column(context,20);content.setBackgroundColor(Color.WHITE);
        swatch=new View(context);content.addView(swatch,new LinearLayout.LayoutParams(-1,Ui.dp(context,30)));
        code=new EditText(context);code.setSingleLine(true);code.setHint("RRGGBB 또는 AARRGGBB");code.setContentDescription("색상 코드");
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        content.addView(code,new LinearLayout.LayoutParams(-1,Ui.dp(context,52)));
        plane=new Plane(context);content.addView(plane,new LinearLayout.LayoutParams(-1,Ui.dp(context,170)));
        content.addView(Ui.text(context,"색조",12,false));hue=new SeekBar(context);hue.setMax(360);hue.setContentDescription("색조");content.addView(hue);
        content.addView(Ui.text(context,"불투명도",12,false));opacity=new SeekBar(context);opacity.setMax(255);opacity.setContentDescription("불투명도");content.addView(opacity);
        SeekBar.OnSeekBarChangeListener changes=new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser){if(updating||!fromUser)return;if(bar==hue)hsv[0]=value;else alpha=value;sync(true);}
            public void onStartTrackingTouch(SeekBar bar){}public void onStopTrackingTouch(SeekBar bar){}
        };hue.setOnSeekBarChangeListener(changes);opacity.setOnSeekBarChangeListener(changes);
        code.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int before,int count){
                if(updating)return;Integer color=parse(s.toString());if(color==null)return;Color.colorToHSV(color,hsv);alpha=Color.alpha(color);sync(false);
            }public void afterTextChanged(Editable text){}
        });
        ScrollView scroll=new ScrollView(context);scroll.addView(content);
        AlertDialog.Builder builder=new AlertDialog.Builder(context).setTitle(title).setView(scroll).setNegativeButton("취소",(d,w)->cancel.run()).setPositiveButton("확인",null);
        if(reset!=null)builder.setNeutralButton("기본색",(d,w)->reset.run());
        dialog=builder.create();dialog.setOnCancelListener(d->cancel.run());
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            if(parse(code.getText().toString())==null){code.setError("6자리 또는 8자리 색상 코드를 입력해 주세요.");return;}
            confirm.run();dialog.dismiss();
        }));sync(false);dialog.show();
    }
    private static Integer parse(String text){String value=text.trim().replace("#","");try{
        if(value.matches("[0-9a-fA-F]{6}"))return (int)(0xFF000000L|Long.parseLong(value,16));
        if(value.matches("[0-9a-fA-F]{8}"))return (int)Long.parseLong(value,16);
    }catch(NumberFormatException ignored){}return null;}
    private void sync(boolean rewrite){
        updating=true;int color=Color.HSVToColor(alpha,hsv);swatch.setBackgroundColor(color);
        hue.setProgress(Math.round(hsv[0]));opacity.setProgress(alpha);
        if(rewrite||code.length()==0)code.setText(String.format(Locale.ROOT,"%08X",color));
        plane.invalidate();updating=false;preview.accept(color);
    }
    private final class Plane extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Plane(Context context){super(context);setContentDescription("채도와 명도 선택");}
        @Override protected void onDraw(Canvas canvas){
            float w=getWidth(),h=getHeight();paint.setShader(new LinearGradient(0,0,w,0,Color.WHITE,Color.HSVToColor(new float[]{hsv[0],1,1}),Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,paint);
            paint.setShader(new LinearGradient(0,0,0,h,Color.TRANSPARENT,Color.BLACK,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Ui.dp(getContext(),2));paint.setColor(Color.BLACK);canvas.drawCircle(hsv[1]*w,(1-hsv[2])*h,Ui.dp(getContext(),7),paint);
            paint.setStrokeWidth(Ui.dp(getContext(),1));paint.setColor(Color.WHITE);canvas.drawCircle(hsv[1]*w,(1-hsv[2])*h,Ui.dp(getContext(),6),paint);paint.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent event){if(event.getActionMasked()==MotionEvent.ACTION_DOWN||event.getActionMasked()==MotionEvent.ACTION_MOVE||event.getActionMasked()==MotionEvent.ACTION_UP){
            hsv[1]=Math.max(0,Math.min(1,event.getX()/Math.max(1,getWidth())));hsv[2]=1-Math.max(0,Math.min(1,event.getY()/Math.max(1,getHeight())));sync(true);if(event.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;}return true;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
