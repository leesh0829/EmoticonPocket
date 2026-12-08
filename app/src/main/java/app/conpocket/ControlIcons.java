package app.conpocket;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.widget.TextView;

/** Inline vectors keep existing button sizing, semantics and key gestures independent of fonts. */
final class ControlIcons {
    static IconDrawable.Symbol symbol(String token) {
        return switch(token) {
            case "@keyboard" -> IconDrawable.Symbol.KEYBOARD; case "@stickers" -> IconDrawable.Symbol.STICKERS;
            case "☺", "@emoji" -> IconDrawable.Symbol.SMILE;
            case "@clipboard" -> IconDrawable.Symbol.CLIPBOARD; case "@trash" -> IconDrawable.Symbol.TRASH;
            case "@pin" -> IconDrawable.Symbol.PIN; case "@check" -> IconDrawable.Symbol.CHECK;
            case "@select" -> IconDrawable.Symbol.SELECT_ALL; case "@copy" -> IconDrawable.Symbol.COPY;
            case "@cut" -> IconDrawable.Symbol.CUT; case "@paste" -> IconDrawable.Symbol.PASTE;
            case "@search" -> IconDrawable.Symbol.SEARCH; case "@settings" -> IconDrawable.Symbol.SETTINGS;
            case "@chevron-up" -> IconDrawable.Symbol.CHEVRON_UP;
            case "@chevron-down" -> IconDrawable.Symbol.CHEVRON_DOWN;
            case "@chevron-left" -> IconDrawable.Symbol.CHEVRON_LEFT;
            case "@chevron-right" -> IconDrawable.Symbol.CHEVRON_RIGHT;
            case "@globe" -> IconDrawable.Symbol.GLOBE; case "↑" -> IconDrawable.Symbol.UP;
            case "↓" -> IconDrawable.Symbol.DOWN; case "<" -> IconDrawable.Symbol.LEFT;
            case ">" -> IconDrawable.Symbol.RIGHT; case "⌄" -> IconDrawable.Symbol.HIDE;
            case "⌫" -> IconDrawable.Symbol.BACKSPACE; case "⇧" -> IconDrawable.Symbol.SHIFT;
            case "↵", "↩" -> IconDrawable.Symbol.ENTER; case "×" -> IconDrawable.Symbol.CLOSE;
            default -> null;
        };
    }
    static void apply(TextView view,String token,int color,int size) {
        view.setTextColor(color);
        IconDrawable.Symbol symbol=symbol(token);
        if(symbol==null){view.setText(token);return;}
        String accessibleText=token.startsWith("@")?"\uFFFC":token;
        SpannableString text=new SpannableString(accessibleText);
        text.setSpan(new VectorSpan(new IconDrawable(symbol,color),size),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(text);
    }
    private static final class VectorSpan extends ReplacementSpan {
        private final IconDrawable icon;private final int size;
        VectorSpan(IconDrawable icon,int size){this.icon=icon;this.size=Math.max(1,size);}
        @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt metrics){
            if(metrics!=null){int middle=(paint.getFontMetricsInt().ascent+paint.getFontMetricsInt().descent)/2;
                metrics.ascent=middle-size/2;metrics.descent=metrics.ascent+size;metrics.top=metrics.ascent;metrics.bottom=metrics.descent;}
            return size;
        }
        @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){
            float center=y+(paint.ascent()+paint.descent())/2;
            canvas.save();canvas.translate(x,center-size/2f);icon.setBounds(0,0,size,size);icon.draw(canvas);canvas.restore();
        }
    }
}
