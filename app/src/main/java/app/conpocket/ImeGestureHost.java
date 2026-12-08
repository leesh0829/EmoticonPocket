package app.conpocket;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** Keep the keyboard bottom aligned and popup drag gestures inside the IME decor. */
final class ImeGestureHost extends FrameLayout {
    ImeGestureHost(Context context, View keyboard) {
        super(context);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        addView(keyboard, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int mode = MeasureSpec.getMode(heightSpec);
        if (mode != MeasureSpec.UNSPECIFIED) {
            heightSpec = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightSpec), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
