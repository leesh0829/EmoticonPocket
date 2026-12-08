package app.conpocket;

/** Local search editing; never owns or writes to the chat InputConnection. */
final class SearchQuery {
    private final StringBuilder committed = new StringBuilder();
    private final HangulComposer composing = new HangulComposer();
    String text() { return committed.toString() + composing.text(); }
    void input(char value, boolean korean) {
        if (korean) {
            if (composing.text().length() >= 64) finishComposition();
            composing.append(value);
        } else { finishComposition(); committed.append(value); }
    }
    void applyEdit(KoreanKeyEngine.Edit edit) {
        for (int i = 0; i < edit.remove; i++) composing.backspace();
        for (char value : edit.append.toCharArray()) composing.append(value);
    }
    void append(String value) { finishComposition(); committed.append(value); }
    void delete() {
        if (composing.backspace()) return;
        if (committed.length() > 0) committed.delete(committed.offsetByCodePoints(committed.length(), -1), committed.length());
    }
    void finishComposition() { committed.append(composing.text()); composing.clear(); }
    void clear() { committed.setLength(0); composing.clear(); }
}
