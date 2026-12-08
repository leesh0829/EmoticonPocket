package app.conpocket;

/** Intent for an exposed hardware keyboard; never opens a window by itself. */
final class HardwareImeVisibility {
    private static final long TOUCH_FRESH_MS=700, REPEAT_GAP_MS=800, DISTINCT_REQUEST_MS=80;
    private long directTouchAt=Long.MIN_VALUE, countedAt=Long.MIN_VALUE;
    private int requests;
    private boolean allowed;

    boolean allowed(){return allowed;}
    void reset(){allowed=false;clearGesture();}
    void clearGesture(){directTouchAt=Long.MIN_VALUE;countedAt=Long.MIN_VALUE;requests=0;}
    void tool(boolean directTouch,long now){directTouchAt=directTouch?now:Long.MIN_VALUE;}

    boolean request(long now,boolean configurationChange,boolean forced){
        if(allowed)return true;
        // Recreating a window is not another editor tap.
        if(configurationChange)return false;
        if(forced || directTouchAt!=Long.MIN_VALUE && now>=directTouchAt && now-directTouchAt<=TOUCH_FRESH_MS){
            allowed=true;return true;
        }
        if(countedAt==Long.MIN_VALUE || now<countedAt || now-countedAt>REPEAT_GAP_MS){
            countedAt=now;requests=1;
        }else if(now-countedAt>=DISTINCT_REQUEST_MS){
            countedAt=now;requests++;
        }
        // Duplicate callbacks from one click do not count as additional taps.
        if(requests>=3)allowed=true;
        return allowed;
    }
}
