package app.conpocket;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Parcelable;
import android.util.TypedValue;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

final class KeyboardPanel extends LinearLayout {
    interface Listener {
        void input(char key, boolean korean);
        default void koreanKey(String token) { }

        void backspace(); void enter(); void finishComposition();
        void attach(StickerStore.Sticker sticker);
        void library(); void previousKeyboard(); void hide();
        void macro(MacroStore.Slot slot);
        void cursor(CursorNavigator.Direction direction);
        void clipboardOpened(); void clipboardPaste(ClipboardStore.Entry entry);
        void clipboardDelete(ClipboardStore.Entry entry); void settings();
        void clipboardSetPinned(java.util.Map<String,Boolean> changes);
        void clipboardClearUnpinned();
        void editSelection(int action);
        void textMacro(String text);
        default void languageChanged(boolean korean) { }
    }
    private static final String[] ENGLISH = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] SYMBOLS = {"+×÷=/_<>[]", "!@#$%^&*()", "-'\":;,.?"};
    private static final String[] SYMBOLS_2 = {"`~\\|{}€£¥$", "·•○●□■♤♡♧♢", "☆▪¤«»¡¿"};
    private final Listener listener;
    private final KeyboardPreferences preferences;
    private KoreanKeyEngine localEngine;
    private KoreanLayout.Type localType;
    private int typingRowIndex;

    private final GesturePopup popup = new GesturePopup();
    private final TypingSession typingSession = new TypingSession();
    private final List<LetterBinding> letters = new ArrayList<>();
    private HoldKey shiftButton;
    private HoldKey spaceButton, symbolButton;
    private boolean dispatchingTouch, renderPending;
    private int activeTouches;
    private KeyboardMetrics metrics;
    private int editorHeight;
    private CursorPadMotion cursorMotion;
    private CursorPadOverlay cursorOverlay;
    private boolean cursorPadActive, swallowCursorGesture, pinMode;
    private final java.util.Map<String,Boolean> pinDraft = new java.util.LinkedHashMap<>();
    private GridView clipboardGrid;
    private Parcelable clipboardScrollState;
    private int clipboardScrollTop;
    private static final class LetterBinding {
        final HoldKey key;
        final int row, position;
        LetterBinding(HoldKey key, int row, int position) {
            this.key = key; this.row = row; this.position = position;
        }
    }
    private final MacroStore macros;
    private KeyboardTheme theme;
    private boolean korean = true, shift, symbols, symbolPage, stickerTab, clipboardTab;
    private boolean allowStickers = true;
    private boolean searchExpanded, emojiTab;
    private String selectedPack = "";
    private final SearchQuery searchQuery = new SearchQuery();
    private TextView searchLabel;
    private LinearLayout searchResults;
    private EmoticonSearchIndex searchIndex;
    private StickerImageAdapter searchAdapter;
    private HorizontalScrollView searchPacks;
    private final List<HoldKey> searchPackButtons = new ArrayList<>();
    private final android.os.Handler searchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable updateSearch = this::applySearchResults;
    private boolean searchUpdatePending;
    private String appliedSearchKey;
    private String enterLabel = "↵";
    private TextView status;
    private android.graphics.Bitmap wallpaperImage;
    private String wallpaperToken = "";
    private String statusMessage = "이미지를 누르면 채팅창에 첨부해요.";
    private List<StickerStore.Sticker> stickers = new ArrayList<>();
    private List<ClipboardStore.Entry> clipboard = new ArrayList<>();
    private Predicate<StickerStore.Sticker> supported = sticker -> false;

    KeyboardPanel(Context context, Listener listener) {
        super(context); this.listener = listener;
        preferences = new KeyboardPreferences(context);
        macros = new MacroStore(context); theme = macros.theme();
        metrics = new KeyboardMetrics(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels, landscape());
        setOrientation(VERTICAL); setMotionEventSplittingEnabled(true);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setPadding(metrics.x(15), 0, metrics.x(15), metrics.y(20));
    }
    void configure(boolean numeric, boolean password, String actionLabel) {
        configure(numeric, password, actionLabel, false);
    }
    void configure(boolean numeric, boolean password, String actionLabel, boolean restarting) {
        if (restarting && searchExpanded && !password) {
            // The local query owns its keyboard; a same-editor restart must not
            // replace it with the chat field's layout or discard its composition.
            allowStickers = true; enterLabel = actionLabel; render(); return;
        }
        searchExpanded = false; emojiTab = false; searchQuery.clear(); resetLocalEngine();
        activeTouches = 0; renderPending = false;
        swallowCursorGesture = false; pinMode = false; pinDraft.clear();
        stopRepeating(); theme = macros.theme(); symbols = numeric;
        if (password) korean = false;
        allowStickers = !password; stickerTab = false; clipboardTab = false;
        shift = false; symbolPage = false; enterLabel = actionLabel; render();
    }
    void setStickers(List<StickerStore.Sticker> items, Predicate<StickerStore.Sticker> predicate) {
        stickers = items; supported = predicate; searchIndex = null; render();
    }
    void setClipboard(List<ClipboardStore.Entry> entries) {
        clipboard = entries; if (clipboardTab) render();
    }
    void setStatus(String message) { statusMessage = message; if (status != null) status.setText(message); }
    boolean hasLocalSearch() { return searchExpanded; }
    void inputPhysicalCharacter(char value, boolean korean) { resetLocalEngine(); inputCharacter(value, korean); }
    void setKoreanLanguage(boolean value) {
        if (korean == value) return;
        finishTypingComposition(); korean = value; symbols = false; shift = false; refreshShift(); render();
    }
    private void toggleLanguage() {
        setKoreanLanguage(!korean); listener.languageChanged(korean);
    }
    void stopRepeating() { typingSession.cancel(); cancelKeys(this); popup.cancel(); }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN) suppressKeyPreviews(this, true);
        if (cursorPadActive && action == MotionEvent.ACTION_POINTER_DOWN) {
            stopRepeating(); swallowCursorGesture = true;
        }
        if (swallowCursorGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swallowCursorGesture = false; activeTouches = 0;
                suppressKeyPreviews(this, false);
                if (renderPending) render();
            }
            return true;
        }
        activeTouches = switch (action) {
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 0;
            case MotionEvent.ACTION_POINTER_UP -> event.getPointerCount() - 1;
            default -> event.getPointerCount();
        };
        dispatchingTouch = true;
        try { return super.dispatchTouchEvent(event); }
        finally {
            dispatchingTouch = false;
            if (activeTouches == 0) suppressKeyPreviews(this, false);
            if (activeTouches == 0 && renderPending) render();
            if (activeTouches == 0 && searchUpdatePending) scheduleSearchResults();
        }
    }
    private void suppressKeyPreviews(ViewGroup parent, boolean suppressed) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof HoldKey key) key.setPreviewSuppressed(suppressed);
            else if (child instanceof ViewGroup group) suppressKeyPreviews(group, suppressed);
        }
    }
    private void cancelKeys(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof HoldKey key) key.cancelGesture();
            else if (child instanceof ViewGroup group) cancelKeys(group);
        }
    }
    private int dp(int value) { return Ui.dp(getContext(), value); }
    private boolean landscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        boolean landscape = landscape();
        int bodyWidth = width > 0 ? width : metrics.width;
        if (landscape && !splitTyping()) bodyWidth = Math.min(bodyWidth, dp(460));
        int viewportHeight = Math.round(getResources().getConfiguration().screenHeightDp
                * getResources().getDisplayMetrics().density);
        if (viewportHeight <= 0) viewportHeight = getResources().getDisplayMetrics().heightPixels;
        int heightLimit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? 0 : height;
        KeyboardMetrics next = new KeyboardMetrics(bodyWidth, viewportHeight, landscape, heightLimit,
                !emojiTab && (!stickerTab || searchExpanded) && !clipboardTab ? numberRow() : true,
                preferences.heightPercent(landscape));
        if (next.width != metrics.width || Math.abs(next.vertical - metrics.vertical) > 0.001f) {
            metrics = next; render();
        }
        if (searchExpanded && !emojiTab && MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
        if (searchExpanded && !emojiTab) {
            // Search draws above the ordinary keyboard as an overlay. Keep the
            // app's resize footprint equal to the collapsed sticker tab, including
            // after rotation, without retaining stale portrait pixel dimensions.
            int collapsedWidth = landscape ? Math.min(width > 0 ? width : metrics.width, dp(460))
                    : (width > 0 ? width : metrics.width);
            KeyboardMetrics collapsed = new KeyboardMetrics(collapsedWidth, viewportHeight, landscape,
                    heightLimit, true, preferences.heightPercent(landscape));
            editorHeight = Math.min(getMeasuredHeight(), 2 * collapsed.y(132) + collapsed.y(80)
                    + collapsed.y(518) + collapsed.y(20));
        } else editorHeight = getMeasuredHeight();
    }
    int editorContentHeight() { return editorHeight > 0 ? Math.min(editorHeight, getHeight()) : getHeight(); }
    private boolean numberRow() { return preferences.enabled(KeyboardPreferences.Toggle.NUMBER_ROW); }
    private KoreanLayout.Type layoutType() { return preferences.layout(landscape()); }
    private boolean splitTyping() {
        return landscape() && preferences.enabled(KeyboardPreferences.Toggle.LANDSCAPE_SPLIT)
                && !emojiTab && layoutType().splitSupported && (!stickerTab || searchExpanded) && !clipboardTab;
    }
    private String[] letterRows() {
        return symbols ? (symbolPage ? SYMBOLS_2 : SYMBOLS)
                : korean ? KoreanLayout.qwertyRows(layoutType(), shift) : ENGLISH;
    }
    private int keyHeight() {
        return metrics.y(150);
    }

    private void render() {
        // Never detach a key while another finger still owns a pending UP event.
        if (dispatchingTouch || activeTouches > 0) { renderPending = true; return; }
        renderPending = false; letters.clear(); shiftButton = null; spaceButton = null; symbolButton = null;
        if (clipboardGrid != null) {
            clipboardScrollState = clipboardGrid.onSaveInstanceState();
            clipboardScrollTop = clipboardGrid.getChildCount() == 0 ? 0 : clipboardGrid.getChildAt(0).getTop();
        }
        clipboardGrid = null;
        if (!wallpaperToken.equals(theme.wallpaper)) { wallpaperToken = theme.wallpaper; wallpaperImage = new WallpaperStore(getContext()).read(wallpaperToken); }
        cancelSearchUpdate();
        searchPacks = null; searchAdapter = null; searchPackButtons.clear();
        if (!searchExpanded) searchIndex = null;
        stopRepeating(); removeAllViews(); status = null; searchLabel = null; searchResults = null; setBackground(new KeyboardSurfaceDrawable(theme, wallpaperImage));
        setPadding(metrics.x(15), 0, metrics.x(15), metrics.y(20));
        if (emojiTab) { renderEmojis(); return; }
        if (searchExpanded) { renderSearch(); return; }
        if (clipboardTab) { renderClipboard(); return; }
        LinearLayout toolbar = row(); toolbar.setBackgroundColor(theme.toolbar);
        addToolbarNavigation(toolbar);
        addView(toolbar);
        if (stickerTab) renderStickers(); else renderLetters();
    }

    private void addToolbarNavigation(LinearLayout toolbar) {
        boolean cursors = preferences.enabled(KeyboardPreferences.Toggle.CURSOR_KEYS);
        if (cursors) {
            tool(toolbar, "@chevron-up", .8f, false, () -> moveCursor(CursorNavigator.Direction.SMART_UP)).setContentDescription("위: 줄 처음 또는 윗줄");
            tool(toolbar, "@chevron-down", .8f, false, () -> moveCursor(CursorNavigator.Direction.SMART_DOWN)).setContentDescription("아래: 줄 끝 또는 아랫줄");
        }
        addTabControls(toolbar);
        if (cursors) {
            tool(toolbar, "@chevron-left", .8f, false, () -> moveCursor(CursorNavigator.Direction.LEFT)).setContentDescription("커서 왼쪽 한 칸");
            tool(toolbar, "@chevron-right", .8f, false, () -> moveCursor(CursorNavigator.Direction.RIGHT)).setContentDescription("커서 오른쪽 한 칸");
        }
    }
    private void addTabControls(LinearLayout toolbar) {
        if (stickerTab || clipboardTab) {
            tool(toolbar, "@keyboard", 1.25f, false, () -> {
                finishTypingComposition(); pinMode = false; pinDraft.clear();
                stickerTab = false; clipboardTab = false; render();
            }).setContentDescription("문자 입력");
        }
        if (!clipboardTab && preferences.enabled(KeyboardPreferences.Toggle.CLIPBOARD_TAB)) {
            HoldKey clipButton = tool(toolbar, "@clipboard", 1.1f, false, () -> {
                finishTypingComposition(); pinMode = false; pinDraft.clear();
                clipboardTab = true; stickerTab = false; render(); listener.clipboardOpened();
            });
            clipButton.setContentDescription("클립보드"); clipButton.setEnabled(allowStickers);
        }
        if (!stickerTab && preferences.enabled(KeyboardPreferences.Toggle.STICKER_TAB)) {
            HoldKey stickersButton = tool(toolbar, "@stickers", .85f, false, () -> {
                finishTypingComposition(); pinMode = false; pinDraft.clear();
                stickerTab = true; clipboardTab = false; render();
            });
            stickersButton.setContentDescription("이모티콘"); stickersButton.setEnabled(allowStickers);
        }
    }

    private void renderLetters() {
        typingRowIndex = 0;
        if (numberRow()) {
            LinearLayout numbers = row();
            for (char digit : "1234567890".toCharArray()) character(numbers, digit, metrics.y(130), true);
            addTypingRow(numbers);
        }
        if (korean && !symbols && !layoutType().qwerty) { renderCompact(); return; }
        String[] rows = letterRows();
        boolean danmo = korean && !symbols && layoutType() == KoreanLayout.Type.DANMOEUM;
        for (int index = 0; index < 3; index++) {
            LinearLayout row = row();
            View leftGutter = index == 1 && !symbols && !danmo ? spacer(row, 0.5f) : null;
            HoldKey firstLetter = null, lastLetter = null;
            if (index == 2 && danmo) spacer(row, 1f);
            if (index == 2 && !danmo) {
                HoldKey shiftKey = addKey(row, symbols ? (symbolPage ? "2/2" : "1/2") : "⇧", 1.35f, keyHeight(), true, () -> {
                    if (symbols) { symbolPage = !symbolPage; refreshShift(); render(); }
                    else { shift = !shift; refreshShift(); }
                });
                shiftButton = shiftKey;
                shiftKey.setFlushOnOverlap(true);
                shiftKey.setContentDescription(symbols ? "기호 페이지 전환" : "시프트");
                if (!symbols) spacer(row, 0.15f);
            }
            for (int position = 0; position < rows[index].length(); position++) {
                char value = rows[index].charAt(position);
                HoldKey key = character(row, !korean && shift && !symbols ? Character.toUpperCase(value) : value, keyHeight(), false);
                if (firstLetter == null) firstLetter = key;
                lastLetter = key;
                letters.add(new LetterBinding(key, index, position));
            }
            if (leftGutter != null) {
                View rightGutter = spacer(row, 0.5f);
                extendToGutter(leftGutter, firstLetter, true);
                extendToGutter(rightGutter, lastLetter, false);
            }
            if (index == 2) {
                if (!symbols && !danmo) spacer(row, 0.15f);
                HoldKey delete = addKey(row, "⌫", danmo ? 1f : 1.35f, keyHeight(), true, this::backspaceInput);
                delete.setContentDescription("지우기, 길게 누르면 연속 삭제"); delete.setRepeat(this::backspaceInput);
                delete.setFlushOnOverlap(true);
            }
            addTypingRow(row);
        }
        LinearLayout bottom = row();
        symbolButton = addKey(bottom, symbols ? (korean ? "가" : "ABC") : "!#1", 144f, keyHeight(), true, () -> {
            finishTypingComposition(); symbols = !symbols; shift = false; refreshShift(); render();
        });
        symbolButton.setFlushOnOverlap(true);
        addKey(bottom, "한/영", 105f, keyHeight(), true, this::toggleLanguage).setFlushOnOverlap(true);
        character(bottom, ',', keyHeight(), false, 105f);
        HoldKey space = addKey(bottom, korean ? "한국어   ␣" : "English   ␣", 433f, keyHeight(), false, () -> { finishTypingComposition(); inputCharacter(' ', false); });
        space.setContentDescription("스페이스");
        space.setFlushOnOverlap(true); spaceButton = space;
        if (!searchExpanded) space.setDragHold(new HoldKey.DragHold() {
            @Override public void start(float x, float y) { startCursorPad(x, y); }
            @Override public void move(float x, float y) { moveCursorPad(x, y); }
            @Override public void end(boolean cancelled) { endCursorPad(); }
        });
        character(bottom, '.', keyHeight(), false, 105f);
        HoldKey enter = addKey(bottom, searchExpanded ? "@search" : enterLabel, 158f, keyHeight(), true, this::enterInput);
        enter.setContentDescription(searchExpanded ? "이모티콘 검색 실행" : enterLabel + ", 길게 누르면 매크로 12칸");
        if (!searchExpanded) enter.setChoices(this::macroOptions);
        addTypingRow(bottom);
    }

    private void renderCompact() {
        for (KoreanLayout.Key[] keys : KoreanLayout.rows(layoutType())) {
            LinearLayout row = row();
            for (KoreanLayout.Key value : keys) {
                HoldKey button;
                if (value.token.equals("@comma") || value.token.equals("@period")) {
                    button = character(row, value.token.equals("@comma") ? ',' : '.', keyHeight(), false, value.weight, this::compactModeActive);
                } else {
                    button = addKey(row, value.label, value.weight, keyHeight(), value.token.startsWith("@"), () -> compactKey(value.token));
                }
                // Enter owns its UP or long-hold selection; overlapping keys must never send.
                button.setFlushOnOverlap(!value.token.equals("@enter"));
                if (value.token.equals("@delete")) {
                    button.setRepeat(() -> compactKey("@delete")); button.setContentDescription("지우기, 길게 누르면 연속 삭제");
                }
                if (value.token.equals("@enter")) {
                    button.setContentDescription(searchExpanded ? "이모티콘 검색 실행" : enterLabel + ", 길게 누르면 매크로 12칸");
                    if (!searchExpanded) button.setChoices(() -> compactModeActive() ? macroOptions() : null);
                }
                if (value.token.equals("@space")) {
                    button.setContentDescription("스페이스");
                    if (!searchExpanded) button.setDragHold(new HoldKey.DragHold() {
                        public void start(float x, float y) { if (compactModeActive()) startCursorPad(x, y); }
                        public void move(float x, float y) { if (compactModeActive()) moveCursorPad(x, y); }
                        public void end(boolean cancelled) { endCursorPad(); }
                    });
                }
            }
            addTypingRow(row);
        }
    }
    private boolean compactModeActive() { return korean && !symbols && !layoutType().qwerty; }
    private void compactKey(String token) {
        // Geometry waits for all UP events; captured compact callbacks become stale immediately.
        if (!compactModeActive()) return;
        switch (token) {
            case "@delete" -> backspaceInput();
            case "@enter" -> enterInput();
            case "@space" -> { finishTypingComposition(); inputCharacter(' ', false); }
            case "@language" -> toggleLanguage();
            case "@symbols" -> { finishTypingComposition(); symbols = true; shift = false; render(); }
            case "@left" -> moveCursor(CursorNavigator.Direction.LEFT);
            case "@right" -> moveCursor(CursorNavigator.Direction.RIGHT);
            default -> koreanToken(token);
        }
    }
    private void koreanToken(String token) {
        if (searchExpanded) {
            if (localEngine == null || localType != layoutType()) {
                localType = layoutType(); localEngine = new KoreanKeyEngine(localType);
            }
            searchQuery.applyEdit(localEngine.press(token, android.os.SystemClock.uptimeMillis()));
            refreshSearchResults();
        } else listener.koreanKey(token);
    }
    private void resetLocalEngine() { if (localEngine != null) localEngine.reset(); }
    private void moveCursor(CursorNavigator.Direction direction) {
        finishTypingComposition();
        if (!searchExpanded) listener.cursor(direction);
    }
    private void editSelection(int action) {
        finishTypingComposition();
        if (!searchExpanded) listener.editSelection(action);
    }
    private void addTypingRow(LinearLayout row) {
        if (splitTyping()) {
            LinearLayout split = row();
            LinearLayout left = row(), center = row(), right = row();
            int count = row.getChildCount(), middle = (count + 1) / 2;
            for (int i = 0; i < count; i++) {
                View child = row.getChildAt(0); row.removeViewAt(0);
                (i < middle ? left : right).addView(child);
            }
            split.addView(left, new LayoutParams(0, -2, .38f));
            split.addView(center, new LayoutParams(0, -2, .24f));
            split.addView(right, new LayoutParams(0, -2, .38f));
            int index = typingRowIndex++;
            if (index == 0) {
                splitCursor(center, "@chevron-up", "분할 커서 위", CursorNavigator.Direction.SMART_UP);
                splitCursor(center, "@chevron-down", "분할 커서 아래", CursorNavigator.Direction.SMART_DOWN);
            } else if (index == 1) {
                splitCursor(center, "@chevron-left", "분할 커서 왼쪽", CursorNavigator.Direction.LEFT);
                splitCursor(center, "@chevron-right", "분할 커서 오른쪽", CursorNavigator.Direction.RIGHT);
            } else if (index == 2) {
                addKey(center, "전체선택", 1, keyHeight(), true, () -> editSelection(android.R.id.selectAll)).setContentDescription("분할 전체선택");
            } else if (index == 3) {
                addKey(center, "@copy", 1, keyHeight(), true, () -> editSelection(android.R.id.copy)).setContentDescription("분할 복사");
                addKey(center, "@cut", 1, keyHeight(), true, () -> editSelection(android.R.id.cut)).setContentDescription("분할 잘라내기");
                addKey(center, "@paste", 1, keyHeight(), true, () -> editSelection(android.R.id.paste)).setContentDescription("분할 붙여넣기");
            }
            addView(split, new LayoutParams(-1, -2));
        } else if (landscape()) {
            LayoutParams params = new LayoutParams(metrics.width, LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            addView(row, params);
        } else addView(row);
    }
    private void splitCursor(LinearLayout row, String icon, String label, CursorNavigator.Direction direction) {
        addKey(row, icon, 1, typingRowIndex == 1 && numberRow() ? metrics.y(130) : keyHeight(), true,
                () -> moveCursor(direction)).setContentDescription(label);
    }

    private GesturePopup.Options macroOptions() {
        List<GesturePopup.Choice> choices = new ArrayList<>();
        for (int i = 0; i < MacroStore.COUNT; i++) {
            MacroStore.Slot slot = macros.get(i);
            StickerStore.Sticker image = null;
            if (slot.isImage()) try { image = macros.image(slot); } catch (java.io.IOException ignored) { }
            choices.add(new GesturePopup.Choice((i + 1) + " · " + (slot.isEmpty() ? "미설정" : slot.title()),
                    slot.isEmpty() ? null : () -> listener.macro(slot), image));
        }
        // No default macro: releasing on Enter/outside the grid cancels instead of sending a phrase.
        return new GesturePopup.Options(choices, 3, -1, true);
    }

    private void renderStickers() {
        StickerPackStore packs = new StickerPackStore(getContext());
        List<StickerPackStore.Pack> available = packs.listPacks(stickers);
        if (!selectedPack.isEmpty() && available.stream().noneMatch(pack -> pack.id.equals(selectedPack))) selectedPack = "";
        HorizontalScrollView strip = new HorizontalScrollView(getContext());
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row(); strip.addView(tabs);
        HoldKey all = addKey(tabs, "@search", 0, metrics.y(132), true, () -> { selectedPack = ""; render(); });
        all.setLayoutParams(new LayoutParams(metrics.x(132), metrics.y(132)));
        all.setContentDescription("모든 이모티콘");
        View selectedTab = all;
        for (StickerPackStore.Pack pack : available) {
            ImageView cover = new ImageView(getContext());
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.setPadding(metrics.x(12),metrics.y(12),metrics.x(12),metrics.y(12));
            cover.setBackground(rounded(pack.id.equals(selectedPack) ? theme.accent : theme.surface));
            cover.setContentDescription("이모티콘 묶음: " + pack.title);
            StickerStore.Sticker representative = null;
            for (StickerStore.Sticker item : stickers) if (item.file.getName().equals(pack.coverFile)) { representative = item; break; }
            if (representative != null) Ui.loadPreview(cover, representative);
            else cover.setImageDrawable(new IconDrawable(IconDrawable.Symbol.STICKERS,theme.toolbarInk));
            cover.setOnClickListener(view -> { selectedPack=pack.id; render(); });
            tabs.addView(cover,new LayoutParams(metrics.x(132),metrics.y(132)));
            if (pack.id.equals(selectedPack)) selectedTab=cover;
        }
        addView(strip,new LayoutParams(-1,metrics.y(132)));
        final View selection=selectedTab;
        strip.post(() -> strip.smoothScrollTo(Math.max(0,selection.getLeft()-metrics.x(132)),0));
        String title="모든 이모티콘";
        for (StickerPackStore.Pack pack : available) if (pack.id.equals(selectedPack)) title=pack.title;
        LinearLayout heading=row();
        TextView name=label(title,14);name.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.addView(name,new LayoutParams(0,metrics.y(80),1));
        addKey(heading,"@search",0.24f,metrics.y(80),true,this::openSearch).setContentDescription("이모티콘 검색");
        addKey(heading,"@settings",0.24f,metrics.y(80),true,listener::library).setContentDescription("이모티콘 묶음 관리");
        addView(heading);
        List<StickerStore.Sticker> items=selectedPack.isEmpty()?stickers:packs.members(selectedPack,stickers);
        addStickerGrid(this,items,metrics.y(518),false);
    }

    private void openEmoji() {
        finishTypingComposition(); emojiTab = true; render(); requestLayout();
    }
    boolean closeEmoji() {
        if (!emojiTab) return false;
        stopRepeating();
        if (activeTouches > 0) swallowCursorGesture = true;
        emojiTab = false; render(); requestLayout(); return true;
    }
    private void renderEmojis() {
        LinearLayout header = row(); header.setBackgroundColor(theme.toolbar);
        tool(header, "@keyboard", 1, false, this::closeEmoji).setContentDescription("문자 입력");
        TextView title = label("이모지", 16);
        header.addView(title, new LayoutParams(0, metrics.y(132), 4));
        HoldKey delete = tool(header, "⌫", 1, false, this::backspaceInput);
        delete.setContentDescription("이모지 지우기"); delete.setRepeat(this::backspaceInput);
        addView(header);
        addView(new EmojiPickerView(getContext(), theme, metrics.y(90), this::insertTextMacro),
                new LayoutParams(-1, metrics.y(730)));
    }

    private void addStickerGrid(LinearLayout parent, List<StickerStore.Sticker> items, int height, boolean searching) {
        if (items.isEmpty()) {
            TextView empty=label(searching?"검색 결과가 없어요.":"앱에서 이 묶음에 이모티콘을 추가해 주세요.",14);
            parent.addView(empty,height==0?new LayoutParams(-1,0,1):new LayoutParams(-1,height));
            return;
        }
        GridView grid=Ui.grid(getContext());grid.setNumColumns(3);
        grid.setAdapter(new StickerImageAdapter(getContext(),items,supported,theme));
        grid.setOnItemClickListener((adapter,view,position,id) -> {
            StickerStore.Sticker item=(StickerStore.Sticker)adapter.getItemAtPosition(position);
            if (searching) closeSearch();
            listener.attach(item);
        });
        parent.addView(grid,height==0?new LayoutParams(-1,0,1):new LayoutParams(-1,height));
    }

    private void openSearch() {
        searchIndex = null;
        listener.finishComposition();resetLocalEngine();searchQuery.clear();searchExpanded=true;
        stickerTab=true;clipboardTab=false;render();requestLayout();
    }
    boolean closeSearch() {
        if (!searchExpanded) return false;
        // Pending UP/repeat/popup actions belong to the search that is closing.
        // Cancel them before switching their destination back to the chat editor.
        stopRepeating(); cancelSearchUpdate();
        if (activeTouches > 0) swallowCursorGesture = true;
        searchExpanded=false;resetLocalEngine();searchQuery.clear();render();requestLayout();return true;
    }
    private void renderSearch() {
        TextView handle=label("━",20);handle.setContentDescription("검색 닫기");
        handle.setOnClickListener(view -> closeSearch());
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            @Override public boolean onTouch(View view,MotionEvent event) {
                if (event.getActionMasked()==MotionEvent.ACTION_DOWN) { startY=event.getRawY();return true; }
                if (event.getActionMasked()==MotionEvent.ACTION_UP) { view.performClick();return true; }
                if (event.getActionMasked()==MotionEvent.ACTION_MOVE && event.getRawY()-startY>dp(24)) { closeSearch();return true; }
                return true;
            }
        });
        addView(handle,new LayoutParams(-1,metrics.y(70)));
        LinearLayout query=row();
        searchLabel=label(searchQuery.text(),18);searchLabel.setHint("이모티콘 묶음 또는 이모티콘 이름 검색");
        searchLabel.setHintTextColor(theme.ink);searchLabel.setTextColor(theme.ink);
        searchLabel.setSingleLine(true);searchLabel.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        searchLabel.setEllipsize(android.text.TextUtils.TruncateAt.START);searchLabel.setContentDescription("이모티콘 검색어");
        query.addView(searchLabel,new LayoutParams(0,metrics.y(110),1));
        addKey(query,"×",0.15f,metrics.y(110),true,() -> { resetLocalEngine();searchQuery.clear();refreshSearchResults(); }).setContentDescription("검색어 지우기");
        addView(query);
        searchResults=new LinearLayout(getContext());searchResults.setOrientation(VERTICAL);
        addView(searchResults,new LayoutParams(-1,0,1));
        if (searchIndex == null) searchIndex = new EmoticonSearchIndex(new StickerPackStore(getContext()).listPacks(stickers), stickers);
        searchPacks = new HorizontalScrollView(getContext()); searchPacks.setHorizontalScrollBarEnabled(false);
        LinearLayout packRow = row(); searchPacks.addView(packRow); searchPackButtons.clear();
        for (int i = 0; i < searchIndex.packs.size(); i++) {
            final int position = i;
            StickerPackStore.Pack pack = searchIndex.packs.get(i);
            HoldKey button = addKey(packRow, pack.title, 0, metrics.y(105), true, () -> {
                if (!searchExpanded || renderPending || searchIndex == null || !searchIndex.packMatches(position, EmoticonSearchIndex.key(searchQuery.text()))) return;
                selectedPack = pack.id; closeSearch();
            });
            button.setContentDescription("묶음 열기: " + pack.title);
            button.setLayoutParams(new LayoutParams(metrics.x(320), metrics.y(105)));
            searchPackButtons.add(button);
        }
        searchResults.addView(searchPacks, new LayoutParams(-1, metrics.y(105)));
        GridView grid = Ui.grid(getContext()); grid.setNumColumns(3);
        searchAdapter = new StickerImageAdapter(getContext(), new ArrayList<>(), supported, theme);
        grid.setAdapter(searchAdapter);
        grid.setOnItemClickListener((adapter, view, position, id) -> {
            if (!searchExpanded || renderPending || searchIndex == null || position < 0 || position >= searchAdapter.getCount()) return;
            StickerStore.Sticker item = searchAdapter.getItem(position);
            // Results can trail the immediately displayed query by one short typing burst.
            if (!EmoticonSearchIndex.key(item.name).contains(EmoticonSearchIndex.key(searchQuery.text()))) return;
            closeSearch(); listener.attach(item);
        });
        TextView empty = label("검색 결과가 없어요.", 14);
        searchResults.addView(grid, new LayoutParams(-1, 0, 1));
        searchResults.addView(empty, new LayoutParams(-1, 0, 1)); grid.setEmptyView(empty);
        appliedSearchKey = null; applySearchResults(); renderLetters();
    }
    private void cancelSearchUpdate() {
        searchHandler.removeCallbacks(updateSearch); searchUpdatePending = false;
    }
    private void refreshSearchResults() {
        if (!searchExpanded || searchResults==null) return;
        searchLabel.setText(searchQuery.text());
        cancelSearchUpdate();
        if (EmoticonSearchIndex.key(searchQuery.text()).equals(appliedSearchKey)) return;
        searchUpdatePending = true; scheduleSearchResults();
    }
    private void scheduleSearchResults() {
        searchHandler.removeCallbacks(updateSearch); searchHandler.postDelayed(updateSearch, 60);
    }
    private void applySearchResults() {
        if (!searchExpanded || searchResults == null) return;
        if (activeTouches > 0 || dispatchingTouch) { searchUpdatePending = true; return; }
        searchUpdatePending = false;
        String query = EmoticonSearchIndex.key(searchQuery.text());
        if (query.equals(appliedSearchKey)) return;
        appliedSearchKey = query;
        int count=0;
        for (int i = 0; i < searchPackButtons.size(); i++) {
            boolean matches = searchIndex.packMatches(i, query);
            searchPackButtons.get(i).setVisibility(matches ? VISIBLE : GONE);
            if (matches) count++;
        }
        searchPacks.setVisibility(count > 0 ? VISIBLE : GONE);
        searchAdapter.submitItems(searchIndex.find(query));
    }
    void inputCharacter(char key, boolean korean) {
        if (!korean) resetLocalEngine();
        if (searchExpanded) { searchQuery.input(key,korean);refreshSearchResults(); }
        else listener.input(key,korean);
    }
    void backspaceInput() {
        if (searchExpanded) {
            KoreanKeyEngine.Edit undo = localEngine == null ? null : localEngine.backspace(android.os.SystemClock.uptimeMillis());
            if (undo == null) searchQuery.delete(); else searchQuery.applyEdit(undo);
            refreshSearchResults();
        } else { resetLocalEngine(); listener.backspace(); }
    }
    void enterInput() {
        resetLocalEngine();
        if (searchExpanded) { searchQuery.finishComposition();refreshSearchResults(); }
        else listener.enter();
    }
    void insertTextMacro(String text) {
        resetLocalEngine();
        if (searchExpanded) { searchQuery.append(text);refreshSearchResults(); }
        else listener.textMacro(text);
    }
    private void finishTypingComposition() {
        resetLocalEngine();
        if (searchExpanded) searchQuery.finishComposition();
        else listener.finishComposition();
    }

    private void renderClipboard() {
        LinearLayout title = row(); title.setBackgroundColor(theme.toolbar);
        addToolbarNavigation(title);
        HoldKey clear = tool(title, "@trash", 1f, false, listener::clipboardClearUnpinned);
        clear.setContentDescription("삭제");
        clear.setEnabled(!pinMode); clear.setAlpha(pinMode ? 0.4f : 1f);
        HoldKey pin = tool(title, pinMode ? "@check" : "@pin", 1f, pinMode, () -> {
            if (!pinMode) { pinMode = true; pinDraft.clear(); }
            else {
                java.util.Map<String,Boolean> changes = new java.util.LinkedHashMap<>(pinDraft);
                java.util.List<ClipboardStore.Entry> updated = new ArrayList<>();
                for (ClipboardStore.Entry entry : clipboard) updated.add(new ClipboardStore.Entry(
                        entry.key, entry.text, entry.file, changes.getOrDefault(entry.key, entry.pinned)));
                clipboard = updated; pinMode = false; pinDraft.clear();
                listener.clipboardSetPinned(changes);
            }
            render();
        });
        pin.setContentDescription(pinMode ? "고정 확인" : "고정");
        addView(title);
        LinearLayout edits = row(); edits.setBackgroundColor(theme.toolbar);
        String[] names = {"전체선택", "복사", "잘라내기", "붙여넣기"};
        String[] icons = {"@select", "@copy", "@cut", "@paste"};
        int[] actions = {android.R.id.selectAll, android.R.id.copy, android.R.id.cut, android.R.id.paste};
        for (int i = 0; i < names.length; i++) {
            int action = actions[i];
            addKey(edits, icons[i], 1f, metrics.y(90), true, () -> listener.editSelection(action)).setContentDescription(names[i]);
        }
        addView(edits);
        int contentHeight = metrics.y(640);
        if (clipboard.isEmpty()) {
            TextView empty = label("복사한 텍스트·이미지가 여기에 표시돼요.\n삼성 키보드의 기존 이력은 가져올 수 없어요.", 13);
            addView(empty, new LayoutParams(-1, contentHeight));
        } else {
            GridView grid = Ui.grid(getContext()); grid.setNumColumns(3);
            clipboardGrid = grid;
            grid.setAdapter(new ClipboardAdapter(getContext(), clipboard, theme, listener, pinMode, pinDraft, entry -> {
                pinDraft.put(entry.key, !pinDraft.getOrDefault(entry.key, entry.pinned));
                ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
            }));
            addView(grid, new LayoutParams(-1, contentHeight));
            if (clipboardScrollState != null) {
                grid.onRestoreInstanceState(clipboardScrollState);
                int savedTop = clipboardScrollTop;
                grid.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                                         int oldLeft, int oldTop, int oldRight, int oldBottom) {
                        grid.removeOnLayoutChangeListener(this);
                        if (grid.getChildCount() > 0) grid.scrollListBy(grid.getChildAt(0).getTop() - savedTop);
                    }
                });
            }
        }
    }

    private HoldKey character(LinearLayout row, char key, int height, boolean special) {
        return character(row, key, height, special, 1f);
    }
    private HoldKey character(LinearLayout row, char key, int height, boolean special, float weight) {
        return character(row, key, height, special, weight, () -> true);
    }
    private HoldKey character(LinearLayout row, char key, int height, boolean special, float weight,
                              java.util.function.BooleanSupplier allowed) {
        HoldKey button = addKey(row, String.valueOf(key), weight, height, special, () -> commitCharacter(key));
        // Printable operators such as < > × are characters, never navigation icons.
        button.setText(String.valueOf(key));
        button.setTag(key);
        button.setFlushOnOverlap(true);
        button.setOnClickListener(view -> {
            if (allowed.getAsBoolean() && button.getTag() instanceof Character value) commitCharacter(value);
        });
        button.setChoices(() -> {
            if (!allowed.getAsBoolean() || !(button.getTag() instanceof Character)) return null;
            char current = (Character) button.getTag();
            String[] alternatives = KeyAlternates.forKey(current);
            List<GesturePopup.Choice> choices = new ArrayList<>();
            for (String value : alternatives) choices.add(new GesturePopup.Choice(value, () -> {
                if (allowed.getAsBoolean()) {
                    if (value.equals("☺")) openEmoji(); else commitCharacter(value.charAt(0));
                }
            }));
            if (current == ',' || current == '.') {
                choices.add(new GesturePopup.Choice(".com", () -> { if (allowed.getAsBoolean()) insertTextMacro(".com"); }, null, 2));
                choices.add(new GesturePopup.Choice("현재시각", () -> { if (allowed.getAsBoolean()) insertTextMacro(DateTimeShortcuts.time(preferences.timePattern(), java.time.ZonedDateTime.now())); }, null, 2));
                choices.add(new GesturePopup.Choice("현재날짜", () -> { if (allowed.getAsBoolean()) insertTextMacro(DateTimeShortcuts.date(preferences.datePattern(), java.time.ZonedDateTime.now())); }, null, 2));
            }
            boolean numericMacros = false;
            if (current >= '0' && current <= '9') for (int i = 0; i < MacroStore.PER_NUMBER; i++) {
                MacroStore.Slot slot = macros.getNumber(current, i);
                if (!slot.text.isEmpty()) {
                    numericMacros = true;
                    choices.add(new GesturePopup.Choice(slot.title(), () -> { if (allowed.getAsBoolean()) insertTextMacro(slot.text); }));
                }
            }
            int columns = current == ',' || current == '.' ? Math.min(6, choices.size()) : Math.min(4, choices.size());
            return new GesturePopup.Options(choices, columns, KeyAlternates.initial(current, alternatives.length), numericMacros);
        });
        return button;
    }
    private void commitCharacter(char key) {
        if (!symbols && korean && key >= 'ㄱ' && key <= 'ㅣ' && layoutType() != KoreanLayout.Type.DUBEOL) koreanToken(String.valueOf(key));
        else inputCharacter(key, key >= 'ㄱ' && key <= 'ㅣ');
        if (shift) { shift = false; refreshShift(); }
    }

    private void refreshShift() {
        if (korean && !symbols && !layoutType().qwerty) return;
        String[] rows = letterRows();
        for (LetterBinding binding : letters) {
            // Rebind values now; defer only geometry changes until existing UP events finish.
            if (binding.position >= rows[binding.row].length()) {
                binding.key.setTag(null); binding.key.setText(""); binding.key.setEnabled(false); continue;
            }
            char value = rows[binding.row].charAt(binding.position);
            if (!symbols && !korean && shift) value = Character.toUpperCase(value);
            binding.key.setEnabled(true);
            binding.key.setTag(value); binding.key.setText(String.valueOf(value));
        }
        if (shiftButton != null) {
            ControlIcons.apply(shiftButton,symbols ? (symbolPage ? "2/2" : "1/2") : "⇧",theme.specialInk,Math.round(metrics.font(56)));
            shiftButton.setBackground(keyBackground(shift && !symbols ? theme.accent : theme.special));
        }
        if (spaceButton != null) spaceButton.setText(korean ? "한국어   ␣" : "English   ␣");
        if (symbolButton != null) symbolButton.setText(symbols ? (korean ? "가" : "ABC") : "!#1");
    }
    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext()); row.setOrientation(HORIZONTAL);
        row.setBaselineAligned(false);
        row.setMotionEventSplittingEnabled(true); return row;
    }
    private View spacer(LinearLayout row, float weight) {
        View space = new View(getContext()); row.addView(space, new LayoutParams(0, 1, weight)); return space;
    }
    private void extendToGutter(View gutter, HoldKey key, boolean left) {
        gutter.getLayoutParams().height = key.getLayoutParams().height;
        gutter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        key.extendTouchTo(gutter, left);
        int[] origin = new int[2], target = new int[2];
        gutter.setOnTouchListener((view, event) -> {
            // Forward the full gesture, preserving pointer IDs, cancellation and raw popup coordinates.
            view.getLocationOnScreen(origin); key.getLocationOnScreen(target);
            MotionEvent forwarded = MotionEvent.obtain(event);
            forwarded.offsetLocation(origin[0] - target[0], origin[1] - target[1]);
            try { return key.dispatchTouchEvent(forwarded); }
            finally { forwarded.recycle(); }
        });
    }
    private TextView label(String value, int size) {
        TextView text = new TextView(getContext()); text.setText(value); text.setTextColor(theme.ink);
        text.setTextSize(size); text.setGravity(Gravity.CENTER); return text;
    }
    private HoldKey tool(LinearLayout row, String text, float weight, boolean selected, Runnable action) {
        HoldKey key = addKey(row, text, weight, metrics.y(132), true, action);
        key.setTextSize(TypedValue.COMPLEX_UNIT_PX, metrics.font(text.length() > 3 ? 28 : 36));
        ControlIcons.apply(key,text,theme.toolbarInk,Math.round(metrics.font(48)));
        key.setElevation(0);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed},rounded(theme.selection));
        background.addState(new int[]{},rounded(selected ? theme.accent : android.graphics.Color.TRANSPARENT));
        key.setBackground(inset(background)); return key;
    }
    private HoldKey addKey(LinearLayout row, String text, float weight, int height, boolean special, Runnable action) {
        HoldKey key = new HoldKey(getContext(), popup, theme, typingSession);
        key.setFeedback(new KeyFeedback(getContext(), preferences, theme));
        key.setText(text); key.setAllCaps(false);
        key.setTextSize(TypedValue.COMPLEX_UNIT_PX, metrics.font(text.length() > 2 ? 36 : 48));
        key.setTypeface(null, Typeface.NORMAL); ControlIcons.apply(key,text,special ? theme.specialInk : theme.ink,Math.round(metrics.font(56)));
        key.setMinWidth(0); key.setMinimumWidth(0); key.setMinHeight(0); key.setMinimumHeight(0);
        key.setPadding(0, 0, 0, 0); key.setGravity(Gravity.CENTER);
        // All styles remain inside the same full touch cell.
        key.setBackground(keyBackground(special ? theme.special : theme.key)); key.setElevation(0);
        LayoutParams params = new LayoutParams(0, height, weight);
        row.addView(key, params);
        key.setOnClickListener(view -> action.run());
        return key;
    }
    private InsetDrawable keyBackground(int fill) {
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed},new KeycapDrawable(theme,theme.selection));
        background.addState(new int[]{},new KeycapDrawable(theme,fill));
        return inset(background);
    }
    private InsetDrawable inset(android.graphics.drawable.Drawable drawable) {
        return new InsetDrawable(drawable, metrics.x(8), metrics.y(22), metrics.x(8), metrics.y(12));
    }

    private void startCursorPad(float x, float y) {
        finishTypingComposition(); cursorPadActive = true;
        cursorMotion = new CursorPadMotion(metrics.x(24), metrics.y(50)); cursorMotion.start(x, y);
        cursorOverlay = new CursorPadOverlay(theme); cursorOverlay.setBounds(0, 0, getWidth(), getHeight());
        getOverlay().add(cursorOverlay);
    }
    private void moveCursorPad(float x, float y) {
        if (!cursorPadActive) return;
        int[] steps = cursorMotion.move(x, y);
        for (int i = 0; i < Math.abs(steps[1]); i++) moveCursor(steps[1] > 0 ? CursorNavigator.Direction.DOWN : CursorNavigator.Direction.UP);
        for (int i = 0; i < Math.abs(steps[0]); i++) moveCursor(steps[0] > 0 ? CursorNavigator.Direction.RIGHT : CursorNavigator.Direction.LEFT);
    }
    private void endCursorPad() {
        cursorPadActive = false;
        if (cursorMotion != null) cursorMotion.end();
        if (cursorOverlay != null) { getOverlay().remove(cursorOverlay); cursorOverlay = null; }
    }
    private GradientDrawable rounded(int color) {
        GradientDrawable drawable = new GradientDrawable(); drawable.setColor(color); drawable.setCornerRadius(dp(6)); return drawable;
    }
    @Override protected void onDetachedFromWindow() { cancelSearchUpdate(); stopRepeating(); super.onDetachedFromWindow(); }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow(); if (searchExpanded) refreshSearchResults();
    }
}
