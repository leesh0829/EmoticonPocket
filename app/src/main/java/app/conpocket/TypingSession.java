package app.conpocket;

/** Resolve overlapping taps in DOWN order, while allowing each finger its own UP. */
final class TypingSession {
    private HoldKey pending;

    void begin(HoldKey next) {
        HoldKey previous = pending;
        pending = null;
        if (previous != null) previous.finishForNextKey();
        pending = next;
    }

    void end(HoldKey key) { if (pending == key) pending = null; }

    void cancel() {
        HoldKey previous = pending;
        pending = null;
        if (previous != null) previous.cancelGesture();
    }
}
