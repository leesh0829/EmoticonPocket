package app.conpocket;

import android.content.ClipDescription;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.View;
import android.view.KeyEvent;
import android.os.SystemClock;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

/** Text keyboard with a second tab for the locally stored sticker collection. */
public final class StickerKeyboard extends InputMethodService {
    private final HangulComposer composer = new HangulComposer();
    private final HardwareImeVisibility hardwareVisibility = new HardwareImeVisibility();
    private KoreanKeyEngine koreanEngine;
    private KoreanLayout.Type engineType;
    private InputConnection composingConnection;
    private int composingEnd = -1, editingDepth;
    private int cursorHint = -1;
    private InputConnection cursorConnection;
    private InputConnection pendingDelete;
    private int inputGeneration;
    private final java.util.ArrayDeque<Runnable> deferredInput = new java.util.ArrayDeque<>();
    private boolean reanchorComposition;
    private KeyboardPanel panel;
    private PhysicalKeyboardInput physicalKeyboard;
    private boolean passwordField;
    private ClipboardStore clipboard;
    private final java.util.concurrent.ExecutorService clipboardWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean destroyed;
    private final ClipboardManager.OnPrimaryClipChangedListener clipboardListener = () -> {
        if (isInputViewShown() && !passwordField) refreshClipboard();
    };

    @Override public void onCreate() {
        super.onCreate();
        clipboard = new ClipboardStore(this);
        physicalKeyboard = new PhysicalKeyboardInput(new KeyboardPreferences(this).hardwareKorean(), new PhysicalKeyboardInput.Listener() {
            @Override public boolean acceptsText() { return physicalTextEditor(); }
            @Override public boolean localSearch() { return panel != null && panel.hasLocalSearch(); }
            @Override public void input(char value, boolean korean) {
                if (localSearch()) panel.inputPhysicalCharacter(value, korean); else type(value, korean);
            }
            @Override public void backspace() { if (localSearch()) panel.backspaceInput(); else delete(); }
            @Override public void searchEnter() { if (localSearch()) panel.enterInput(); }
            @Override public void searchPaste() {
                if (!localSearch()) return;
                try {
                    ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null)
                        panel.insertTextMacro(clip.getItemAt(0).getText().toString());
                } catch (RuntimeException unavailable) { notice("클립보드 텍스트를 읽을 수 없어요."); }
            }
            @Override public void searchCancel() { if (localSearch()) panel.closeSearch(); }
            @Override public void finishForNativeKey() {
                if (!composer.isEmpty()) finishComposition();
                cursorHint = -1;
            }
            @Override public void languageChanged(boolean korean) {
                finishComposition();
                new KeyboardPreferences(StickerKeyboard.this).setHardwareKorean(korean);
                if (panel != null && physicalTextEditor()) panel.setKoreanLanguage(korean);
            }
            @Override public void languageFeedback(boolean korean) {
                android.widget.Toast.makeText(StickerKeyboard.this, korean ? "한국어" : "English", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        getSystemService(ClipboardManager.class).addPrimaryClipChangedListener(clipboardListener);
    }

    @Override public View onCreateInputView() {
        panel = new KeyboardPanel(this, new KeyboardPanel.Listener() {
            @Override public void input(char key, boolean korean) { type(key, korean); }
            @Override public void koreanKey(String token) { typeKoreanToken(token); }
            @Override public void backspace() { delete(); }
            @Override public void enter() { enterKey(); }
            @Override public void languageChanged(boolean korean) { physicalKeyboard.setKorean(korean); }
            @Override public void finishComposition() { StickerKeyboard.this.finishComposition(); }
            @Override public void attach(StickerStore.Sticker sticker) { StickerKeyboard.this.attach(sticker); }
            @Override public void library() {
                finishComposition();
                startActivity(new Intent(StickerKeyboard.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            @Override public void previousKeyboard() {
                finishComposition();
                if (!switchToPreviousInputMethod()) {
                    getSystemService(InputMethodManager.class).showInputMethodPicker();
                }
            }
            @Override public void hide() { finishComposition(); requestHideSelf(0); }
            @Override public void macro(MacroStore.Slot slot) {
                finishComposition();
                if (slot.isImage()) {
                    try { StickerKeyboard.this.attach(new MacroStore(StickerKeyboard.this).image(slot)); }
                    catch (java.io.IOException exception) { notice("매크로 이미지가 삭제됐어요. 앱 설정에서 다시 지정해 주세요."); }
                } else if (!slot.text.isEmpty()) {
                    InputConnection connection = getCurrentInputConnection();
                    if (connection != null) commitLiteral(connection, slot.text);
                }
            }
            @Override public void cursor(CursorNavigator.Direction direction) { moveCursor(direction); }
            @Override public void clipboardOpened() {
                refreshClipboard();
            }
            @Override public void clipboardPaste(ClipboardStore.Entry entry) {
                finishComposition();
                if (entry.isImage()) {
                    try { StickerKeyboard.this.attach(clipboard.image(entry)); }
                    catch (java.io.IOException exception) { notice("클립보드 이미지를 열 수 없어요."); }
                } else {
                    InputConnection connection = getCurrentInputConnection();
                    if (connection != null) commitLiteral(connection, entry.text);
                }
            }
            @Override public void clipboardDelete(ClipboardStore.Entry entry) {
                changeClipboard(() -> clipboard.delete(entry));
            }
            @Override public void clipboardSetPinned(java.util.Map<String,Boolean> changes) {
                changeClipboard(() -> clipboard.setPinned(changes));
            }
            @Override public void clipboardClearUnpinned() { changeClipboard(() -> clipboard.clearUnpinned()); }
            @Override public void editSelection(int action) { editTextSelection(action); }
            @Override public void textMacro(String text) {
                finishComposition();
                InputConnection connection = getCurrentInputConnection();
                if (connection != null) commitLiteral(connection, text);
            }
            @Override public void settings() {
                finishComposition();
                startActivity(new Intent(StickerKeyboard.this, KeyboardSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        panel.setKoreanLanguage(physicalKeyboard.korean());
        return new ImeGestureHost(this, panel);
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        physicalKeyboard.resetKeys();
        cancelDeferredInput();
        cursorConnection = getCurrentInputConnection();
        cursorHint = info.initialSelStart == info.initialSelEnd ? info.initialSelEnd : -1;
        if (!restarting) {
            clearLocalComposition(); hardwareVisibility.reset();
            // initialToolType can be retained metadata from an old click. Wait for
            // an editor tool update rather than manufacturing a fresh touch time.
            if (panel != null) updateInputViewShown();
        } else resumeCompositionAfterRestart(cursorConnection, info);
    }

    private void resumeCompositionAfterRestart(InputConnection connection, EditorInfo info) {
        if (composer.isEmpty()) return;
        String word = composer.text();
        ExtractedText snapshot = currentEditorText(connection);
        int cursor = cursorOf(snapshot);
        if (cursor < 0 && info.initialSelStart == info.initialSelEnd) cursor = info.initialSelEnd;
        CharSequence before = connection == null ? null : textBefore(connection, word.length());
        boolean selected = snapshot != null && snapshot.selectionStart != snapshot.selectionEnd;
        boolean snapshotCoversWord = snapshot != null && snapshot.text != null && snapshot.partialStartOffset < 0
                && snapshot.selectionEnd >= word.length() && snapshot.selectionEnd <= snapshot.text.length();
        boolean snapshotMatches = snapshotCoversWord && word.contentEquals(snapshot.text.subSequence(
                snapshot.selectionEnd - word.length(), snapshot.selectionEnd));
        boolean verifiedWord = snapshotMatches || before != null && word.contentEquals(before);
        boolean contradictory = before != null && (before.length() == 0 || !word.endsWith(before.toString()))
                || snapshotCoversWord && !snapshotMatches;
        // restartInput can replace the connection and end its composing span while
        // a search field refreshes suggestions. Identity alone is not an edit.
        // Require the entire old word at the unchanged caret before adopting it.
        if (physicalTextEditor() && !selected && cursor >= word.length() && cursor == composingEnd
                && verifiedWord && !contradictory) {
            composingConnection = connection;
            cursorHint = cursor;
            reanchorComposition = true;
        } else {
            clearLocalComposition();
            if (connection != null) connection.finishComposingText();
        }
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        passwordField = (type == InputType.TYPE_CLASS_TEXT &&
                (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                 variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                 variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) ||
                (type == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        if (panel == null) return;
        panel.setKoreanLanguage(physicalKeyboard.korean());
        panel.configure(type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE,
                passwordField, actionLabel(info), restarting);
        java.util.List<StickerStore.Sticker> stickers = new StickerStore(this).list();
        panel.setStickers(stickers, this::supports);
        if (passwordField) panel.setStatus("비밀번호 입력란에서는 이미지 첨부를 사용할 수 없어요.");
        else if (stickers.isEmpty()) panel.setStatus("보관함에서 이미지·GIF를 먼저 등록해 주세요.");
        else if (stickers.stream().noneMatch(this::supports)) {
            panel.setStatus("이 입력란은 이미지 직접 첨부를 지원하지 않아요.");
        } else panel.setStatus("이미지 탭 → 채팅창에서 첨부 확인 후 전송하세요.");
        if (passwordField) panel.setClipboard(new java.util.ArrayList<>());
        else refreshClipboard();
    }

    private void refreshClipboard() {
        if (destroyed || passwordField) return;
        ClipData current = null;
        try { current = getSystemService(ClipboardManager.class).getPrimaryClip(); }
        catch (RuntimeException ignored) { /* Local history remains available without a readable system clip. */ }
        final ClipData data = current;
        clipboardWorker.execute(() -> {
            try { clipboard.capture(data); }
            catch (java.io.IOException | RuntimeException ignored) { /* An expired source URI is not retained. */ }
            java.util.List<ClipboardStore.Entry> entries = clipboard.list();
            mainHandler.post(() -> { if (!destroyed && panel != null && !passwordField) panel.setClipboard(entries); });
        });
    }

    private interface ClipboardChange { void run() throws java.io.IOException; }
    private void changeClipboard(ClipboardChange change) {
        if (destroyed) return;
        clipboardWorker.execute(() -> {
            String error = null;
            try { change.run(); } catch (java.io.IOException | RuntimeException exception) { error = "클립보드를 저장하지 못했어요."; }
            java.util.List<ClipboardStore.Entry> entries = clipboard.list();
            String message = error;
            mainHandler.post(() -> {
                if (destroyed) return;
                if (panel != null && !passwordField) panel.setClipboard(entries);
                if (message != null) notice(message);
            });
        });
    }

    private void editTextSelection(int action) {
        finishComposition();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (passwordField && (action == android.R.id.copy || action == android.R.id.cut)) {
            notice("비밀번호 입력란에서는 복사·잘라내기를 사용할 수 없어요."); return;
        }
        if (connection.performContextMenuAction(action)) return;
        try {
            ClipboardManager manager = getSystemService(ClipboardManager.class);
            if (action == android.R.id.copy || action == android.R.id.cut) {
                CharSequence selected = connection.getSelectedText(0);
                if (selected == null || selected.length() == 0) { notice("텍스트를 먼저 선택해 주세요."); return; }
                manager.setPrimaryClip(ClipData.newPlainText("이모티콘포켓", selected));
                if (action == android.R.id.cut) connection.commitText("", 1);
            } else if (action == android.R.id.paste) {
                ClipData clip = manager.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null) {
                    connection.commitText(clip.getItemAt(0).getText(), 1);
                } else notice("이미지는 클립보드 목록에서 눌러 첨부해 주세요.");
            } else if (action == android.R.id.selectAll) {
                ExtractedText text = connection.getExtractedText(new ExtractedTextRequest(), 0);
                if (text != null && text.text != null && text.startOffset == 0 && text.partialStartOffset < 0) {
                    connection.setSelection(0, text.text.length());
                } else notice("이 입력란은 전체선택을 지원하지 않아요.");
            }
        } catch (RuntimeException exception) { notice("이 입력란에서 편집 동작을 실행하지 못했어요."); }
    }

    private void moveCursor(CursorNavigator.Direction direction) {
        finishComposition();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        cursorHint = -1;
        EditorCursorNavigator.move(connection, direction);
    }

    private void notice(String message) {
        if (panel != null) panel.setStatus(message);
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private String actionLabel(EditorInfo info) {
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "↵";
        return switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_SEND -> "전송";
            case EditorInfo.IME_ACTION_SEARCH -> "검색";
            case EditorInfo.IME_ACTION_GO -> "이동";
            case EditorInfo.IME_ACTION_NEXT -> "다음";
            case EditorInfo.IME_ACTION_DONE -> "완료";
            case EditorInfo.IME_ACTION_PREVIOUS -> "이전";
            default -> "↵";
        };
    }

    private void type(char key, boolean korean) {
        if (deferInput(() -> type(key, korean))) return;
        if (koreanEngine != null) koreanEngine.reset();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        connection.beginBatchEdit(); editingDepth++;
        try {
            synchronizeComposition(connection);
            restoreComposingRegion(connection);
            if (korean) {
                // Bound the active composition while retaining a continuous word in the editor.
                if (composer.text().length() >= 64) finishComposition();
                if (composer.isEmpty()) {
                    // A new local word must not reuse a stale native composing range.
                    connection.finishComposingText(); composingConnection = connection;
                    composingEnd = editorCursorHint(connection);
                }
                int previousLength = composer.text().length();
                composer.append(key);
                if (connection.setComposingText(composer.text(), 1)) rememberComposingEnd(connection, previousLength);
                else clearLocalComposition();
            } else {
                finishComposition();
                commitLiteral(connection, String.valueOf(key));
            }
        } finally { editingDepth--; connection.endBatchEdit(); }
    }

    /** Replace raw jamo atomically so multi-tap never exposes an intermediate word to the editor. */
    private void typeKoreanToken(String token) {
        if (deferInput(() -> typeKoreanToken(token))) return;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        connection.beginBatchEdit(); editingDepth++;
        try {
            synchronizeComposition(connection);
            restoreComposingRegion(connection);
            if (composer.text().length() >= 64) finishComposition();
            boolean landscape = getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            KoreanLayout.Type type = new KeyboardPreferences(this).layout(landscape);
            if (koreanEngine == null || engineType != type) {
                engineType = type; koreanEngine = new KoreanKeyEngine(type);
            }
            if (composer.isEmpty()) koreanEngine.reset();
            KoreanKeyEngine.Edit edit = koreanEngine.press(token, SystemClock.uptimeMillis());
            if (edit.remove == 0 && edit.append.isEmpty()) return;
            if (composer.isEmpty()) {
                connection.finishComposingText(); composingConnection = connection;
                composingEnd = editorCursorHint(connection);
            }
            applyKoreanEdit(connection, edit);
        } finally { editingDepth--; connection.endBatchEdit(); }
    }

    private void applyKoreanEdit(InputConnection connection, KoreanKeyEngine.Edit edit) {
        int previousLength = composer.text().length();
        for (int i = 0; i < edit.remove; i++) composer.backspace();
        for (char jamo : edit.append.toCharArray()) composer.append(jamo);
        if (connection.setComposingText(composer.text(), 1)) {
            if (composer.isEmpty()) { clearLocalComposition(); connection.finishComposingText(); }
            else rememberComposingEnd(connection, previousLength);
        } else clearLocalComposition();
    }

    private void delete() {
        if (deferInput(this::delete)) return;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        connection.beginBatchEdit(); editingDepth++;
        try {
            synchronizeComposition(connection);
            restoreComposingRegion(connection);
            KoreanKeyEngine.Edit undo = koreanEngine == null ? null : koreanEngine.backspace(SystemClock.uptimeMillis());
            if (undo != null && !composer.isEmpty()) {
                applyKoreanEdit(connection, undo); return;
            }
            int previousLength = composer.text().length();
            if (composer.backspace()) {
                connection.setComposingText(composer.text(), 1);
                if (composer.isEmpty()) { clearLocalComposition(); connection.finishComposingText(); }
                else rememberComposingEnd(connection, previousLength);
            } else {
                CharSequence selection = connection.getSelectedText(0);
                if (selection != null && selection.length() > 0) commitLiteral(connection, "");
                else deleteCommittedCharacter(connection);
            }
        } finally { editingDepth--; connection.endBatchEdit(); }
    }

    private void deleteCommittedCharacter(InputConnection connection) {
        int previousCursor = editorCursorHint(connection);
        CharSequence before = textBefore(connection, 2);
        if (before != null && before.length() > 0) {
            int end = before.length();
            char last = before.charAt(end - 1);
            boolean incompletePair = Character.isLowSurrogate(last)
                    && (end < 2 || !Character.isHighSurrogate(before.charAt(end - 2)));
            if (!incompletePair && !Character.isHighSurrogate(last)) {
                int count = Character.charCount(Character.codePointBefore(before, end));
                // Use the original, widely implemented UTF-16 operation directly.
                // Remote IPC acknowledges optional code-point calls even when ignored.
                if (connection.deleteSurroundingText(count, 0)) {
                    int actual = currentCursor(connection);
                    cursorHint = actual >= 0 ? actual : previousCursor >= count ? previousCursor - count : -1;
                    return;
                }
            }
        }
        // Some rich editors implement only native key events. Send one complete pair;
        // unlike UTF-16 deletion the editor can also handle an unreadable emoji safely.
        long time = SystemClock.uptimeMillis();
        int flags = KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE;
        connection.sendKeyEvent(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL,
                0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags));
        connection.sendKeyEvent(new KeyEvent(time, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL,
                0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags));
        cursorHint = -1;
        pendingDelete = connection;
        int generation = inputGeneration;
        mainHandler.post(() -> {
            if (destroyed || inputGeneration != generation) return;
            if (getCurrentInputConnection() != connection) { cancelDeferredInput(); return; }
            pendingDelete = null;
            while (pendingDelete == null && !deferredInput.isEmpty()) deferredInput.removeFirst().run();
        });
    }

    private boolean deferInput(Runnable action) {
        if (pendingDelete == null) return false;
        if (pendingDelete != getCurrentInputConnection()) { cancelDeferredInput(); return false; }
        deferredInput.addLast(action); return true;
    }
    private void cancelDeferredInput() {
        inputGeneration++; pendingDelete = null; deferredInput.clear();
    }
    private void enterKey() {
        if (deferInput(this::enterKey)) return;
        finishComposition();
        if (sendDefaultEditorAction(true)) cursorHint = -1;
        else {
            InputConnection connection = getCurrentInputConnection();
            if (connection != null) commitLiteral(connection, "\n");
        }
    }
    private int editorCursorHint(InputConnection connection) {
        if (cursorConnection != connection) {
            cursorConnection = connection;
            EditorInfo info = getCurrentInputEditorInfo();
            cursorHint = info != null && info.initialSelStart == info.initialSelEnd ? info.initialSelEnd : -1;
        }
        ExtractedText snapshot = currentEditorText(connection);
        if (snapshot != null && snapshot.selectionStart >= 0 && snapshot.selectionEnd >= 0
                && snapshot.selectionStart != snapshot.selectionEnd) { cursorHint = -1; return -1; }
        int actual = cursorOf(snapshot);
        if (actual >= 0) cursorHint = actual;
        else {
            CharSequence before = textBefore(connection, 1);
            if (before != null && before.length() == 0) cursorHint = 0;
        }
        return cursorHint;
    }
    private void commitLiteral(InputConnection connection, CharSequence text) {
        int before = editorCursorHint(connection);
        connection.commitText(text, 1);
        int actual = currentCursor(connection);
        cursorHint = actual >= 0 ? actual : before >= 0 ? before + text.length() : -1;
    }

    private void clearLocalComposition() {
        composer.clear(); composingConnection = null; composingEnd = -1; reanchorComposition = false;
        if (koreanEngine != null) koreanEngine.reset();
    }
    private ExtractedText currentEditorText(InputConnection connection) {
        if (connection == null) return null;
        try { return connection.getExtractedText(new ExtractedTextRequest(), 0); }
        catch (RuntimeException unavailable) { return null; }
    }
    private int currentCursor(InputConnection connection) {
        return cursorOf(currentEditorText(connection));
    }
    private int cursorOf(ExtractedText text) {
        return text != null && text.selectionStart == text.selectionEnd && text.selectionEnd >= 0
                ? text.startOffset + text.selectionEnd : -1;
    }
    private void rememberComposingEnd(InputConnection connection, int previousLength) {
        // Some editors apply commands only at endBatchEdit. A read here can still
        // return the pre-edit caret and invalidate the next keystroke. Advance the
        // validated anchor; resolve an unknown anchor after the batch instead.
        if (composingEnd >= 0) composingEnd += composer.text().length() - previousLength;
        cursorConnection = connection; cursorHint = composingEnd;
        reanchorComposition = false;
    }
    private void restoreComposingRegion(InputConnection connection) {
        if (!reanchorComposition || composer.isEmpty()) return;
        reanchorComposition = false;
        // If a native finish notification was stale, or the editor ended only its span,
        // replace our validated word range instead of inserting its prefix a second time.
        int start = composingEnd - composer.text().length();
        if (start < 0 || !connection.setComposingRegion(start, composingEnd)) {
            clearLocalComposition(); connection.finishComposingText();
        }
    }
    private void synchronizeComposition(InputConnection connection) {
        if (composer.isEmpty()) return;
        boolean changed = composingConnection != connection;
        String word = composer.text();
        CharSequence before = textBefore(connection, word.length());
        // Editors may legitimately return fewer characters than requested. Only a
        // contradictory suffix (including an externally cleared field) invalidates us.
        if (before != null && (before.length() == 0 || !word.endsWith(before.toString()))) changed = true;
        ExtractedText snapshot = currentEditorText(connection);
        int cursor = cursorOf(snapshot);
        if (snapshot != null) {
            if (snapshot.selectionStart >= 0 && snapshot.selectionEnd >= 0
                    && snapshot.selectionStart != snapshot.selectionEnd) changed = true;
            if (snapshot.text != null && snapshot.partialStartOffset < 0
                    && snapshot.selectionEnd >= word.length() && snapshot.selectionEnd <= snapshot.text.length()
                    && !word.contentEquals(snapshot.text.subSequence(snapshot.selectionEnd - word.length(), snapshot.selectionEnd))) changed = true;
        }
        if (cursor >= 0 && composingEnd >= 0 && cursor != composingEnd) changed = true;
        if (changed) { clearLocalComposition(); connection.finishComposingText(); cursorHint = cursor; }
        else if (composingEnd < 0 && cursor >= 0) composingEnd = cursor;
    }
    private CharSequence textBefore(InputConnection connection, int length) {
        try { return connection.getTextBeforeCursor(length, 0); }
        catch (RuntimeException unavailable) { return null; }
    }
    private void finishComposition() {
        int end = composingEnd;
        clearLocalComposition();
        InputConnection connection = getCurrentInputConnection();
        if (connection != null) {
            connection.finishComposingText();
            if (end >= 0 && cursorConnection == connection) cursorHint = end;
        }
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart,
                                             int newEnd, int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd);
        if (editingDepth > 0) return;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) { clearLocalComposition(); return; }
        if (composer.isEmpty()) {
            if (newStart == newEnd && newEnd >= 0
                    && (cursorHint < 0 || oldStart == cursorHint && oldEnd == cursorHint || newEnd == cursorHint)) {
                cursorConnection = connection; cursorHint = newEnd;
            } else if (newStart != newEnd) cursorHint = -1;
            return;
        }
        synchronizeComposition(connection);
        if (composer.isEmpty()) return;
        int actual = currentCursor(connection);
        if (actual < 0) {
            // getExtractedText is optional (BaseInputConnection returns null). Keep
            // valid composition and use the editor's callback to anchor its range.
            CharSequence before = textBefore(connection, Math.max(128, composer.text().length()));
            if (newStart == newEnd && (newEnd < 0 || before != null && newEnd < before.length())) return;
            if (newStart == newEnd && composingEnd >= 0 && newEnd != composingEnd
                    && (oldStart != composingEnd || oldEnd != composingEnd)) return;
            if (newStart != newEnd || newEnd < composer.text().length()
                    || composingEnd >= 0 && newEnd != composingEnd) { finishComposition(); cursorHint = newStart == newEnd ? newEnd : -1; return; }
            if (composingEnd < 0 && before != null && newEnd != before.length()) return;
            if (candidatesStart < 0 || candidatesEnd < 0) {
                composingEnd = newEnd; reanchorComposition = true; return;
            }
            if (newEnd == candidatesEnd) { composingEnd = newEnd; return; }
            finishComposition(); return;
        }
        if ((candidatesStart < 0 || candidatesEnd < 0) && actual >= 0 && actual == composingEnd) {
            // Old and new messages can have the same caret offset. Their unchanged current
            // text is the stronger evidence; re-establish its composing range before editing.
            reanchorComposition = true; return;
        }
        if (newStart != candidatesEnd || newEnd != candidatesEnd) {
            // An empty-editor notification for a submitted message can arrive after new input.
            if (actual >= 0 && (actual != newStart || actual != newEnd)) return;
            finishComposition();
        }
    }

    private boolean supports(StickerStore.Sticker sticker) {
        EditorInfo info = getCurrentInputEditorInfo();
        if (passwordField || info == null || info.contentMimeTypes == null) return false;
        for (String accepted : info.contentMimeTypes) {
            if (accepted != null && ClipDescription.compareMimeTypes(sticker.mime, accepted)) return true;
        }
        return false;
    }

    private void attach(StickerStore.Sticker sticker) {
        if (!supports(sticker)) {
            notice("이 입력란은 이 형식의 이미지 직접 첨부를 지원하지 않아요.");
            return;
        }
        finishComposition();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) { panel.setStatus("채팅 입력란을 다시 눌러 주세요."); return; }
        InputContentInfo content = new InputContentInfo(sticker.uri(),
                new ClipDescription(sticker.name, new String[]{sticker.mime}), null);
        try {
            boolean accepted = connection.commitContent(content,
                    InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
            notice(accepted ? "첨부를 요청했어요. 채팅창에서 확인하고 전송하세요." :
                    "앱이 이미지 첨부 요청을 거절했어요.");
        } catch (RuntimeException exception) {
            notice("이미지를 첨부하지 못했어요.");
        }
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        finishComposition();
        if (panel != null) { panel.stopRepeating(); panel.closeEmoji(); panel.closeSearch(); }
        super.onFinishInputView(finishingInput);
    }

    @Override public void onFinishInput() {
        physicalKeyboard.resetKeys();
        cancelDeferredInput();
        finishComposition(); hardwareVisibility.reset();
        super.onFinishInput();
    }

    private boolean searchBackConsumed;
    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (code != KeyEvent.KEYCODE_BACK) hardwareVisibility.clearGesture();
        if (code == KeyEvent.KEYCODE_BACK && panel != null && (panel.closeEmoji() || panel.closeSearch())) {
            searchBackConsumed = true; return true;
        }
        if (physicalKeyboard.down(code, event)) return true;
        return super.onKeyDown(code, event);
    }
    @Override public boolean onKeyUp(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_BACK && searchBackConsumed) { searchBackConsumed = false; return true; }
        if (physicalKeyboard.up(code, event)) return true;
        return super.onKeyUp(code, event);
    }

    @Override public boolean onKeyMultiple(int code, int count, KeyEvent event) {
        String text = event.getCharacters();
        if (code == KeyEvent.KEYCODE_UNKNOWN && text != null && !text.isEmpty()
                && (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0
                && (physicalTextEditor() || panel != null && panel.hasLocalSearch())) {
            finishComposition();
            if (panel != null && panel.hasLocalSearch()) panel.insertTextMacro(text);
            else if (getCurrentInputConnection() != null) commitLiteral(getCurrentInputConnection(), text);
            return true;
        }
        return super.onKeyMultiple(code, count, event);
    }

    @Override protected void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype) {
        super.onCurrentInputMethodSubtypeChanged(subtype);
        if (subtype == null || physicalKeyboard == null) return;
        String locale = subtype.getLocale();
        if (locale.startsWith("ko")) physicalKeyboard.setKorean(true);
        else if (locale.startsWith("en")) physicalKeyboard.setKorean(false);
    }

    private boolean physicalTextEditor() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (getCurrentInputConnection() == null || info == null
                || (info.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        return variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    }

    @Override public boolean onEvaluateInputViewShown() {
        return super.onEvaluateInputViewShown() || hardwareVisibility.allowed();
    }

    @Override public boolean onShowInputRequested(int flags, boolean configChange) {
        if (super.onShowInputRequested(flags, configChange)) return true;
        if (getResources().getConfiguration().keyboard == android.content.res.Configuration.KEYBOARD_NOKEYS) return false;
        // An ordinary mouse click may carry SHOW_EXPLICIT. Only a fresh direct touch,
        // repeated distinct requests, or SHOW_FORCED bypasses hardware suppression.
        return hardwareVisibility.request(SystemClock.uptimeMillis(), configChange,
                (flags & android.view.inputmethod.InputMethod.SHOW_FORCED) != 0);
    }

    @Override public void onUpdateEditorToolType(int toolType) {
        if (android.os.Build.VERSION.SDK_INT >= 34) super.onUpdateEditorToolType(toolType);
        observeEditorTool(toolType);
    }
    private void observeEditorTool(int toolType) {
        hardwareVisibility.tool(toolType == android.view.MotionEvent.TOOL_TYPE_FINGER
                || toolType == android.view.MotionEvent.TOOL_TYPE_STYLUS, SystemClock.uptimeMillis());
    }
    @Override public void onWindowHidden() {
        hardwareVisibility.reset(); super.onWindowHidden();
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onConfigureWindow(android.view.Window window, boolean fullscreen, boolean candidatesOnly) {
        super.onConfigureWindow(window, fullscreen, candidatesOnly);
        if (!candidatesOnly) {
            window.setLayout(-1, -1);
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
    }

    @Override public void onComputeInsets(android.inputmethodservice.InputMethodService.Insets insets) {
        super.onComputeInsets(insets);
        if (panel != null && panel.isShown() && panel.getHeight() > 0) {
            int[] location = new int[2]; panel.getLocationInWindow(location);
            int contentHeight = panel.editorContentHeight();
            int top = location[1] + panel.getHeight() - contentHeight;
            // Reporting the expanded search height would resize the host editor
            // to zero, which can make chat apps dismiss their keyboard. Reserve
            // only the ordinary footprint while keeping the overlay touchable.
            insets.contentTopInsets = top;
            insets.visibleTopInsets = top;
            if (contentHeight < panel.getHeight()) {
                insets.touchableInsets = android.inputmethodservice.InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
                insets.touchableRegion.set(location[0], location[1], location[0] + panel.getWidth(), location[1] + panel.getHeight());
            } else {
                insets.touchableInsets = android.inputmethodservice.InputMethodService.Insets.TOUCHABLE_INSETS_VISIBLE;
                insets.touchableRegion.setEmpty();
            }
        }
    }

    @Override public void onDestroy() {
        destroyed = true;
        cancelDeferredInput();
        if (panel != null) panel.stopRepeating();
        getSystemService(ClipboardManager.class).removePrimaryClipChangedListener(clipboardListener);
        clipboardWorker.shutdown(); mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
