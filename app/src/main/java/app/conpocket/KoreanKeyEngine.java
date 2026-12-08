package app.conpocket;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Converts physical Korean keys to atomic edits of HangulComposer's raw jamo buffer.
 * Only the active suffix is replaced. Owners must reset after editor/context changes.
 */
final class KoreanKeyEngine {
    static final long MULTITAP_TIMEOUT_MS = 800;
    private static final int MAX_UNDO_KEYS = 128;
    static final class Edit {
        final int remove;
        final String append;
        Edit(int remove, String append) { this.remove = remove; this.append = append; }
    }
    private static final Edit NONE = new Edit(0, "");
    private static final String CONSONANTS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    private static final Map<String, String> CHEON_VOWELS = new LinkedHashMap<>();
    static {
        String[] paths = {"ㅣㆍ", "ㅣㆍㅣ", "ㅣㆍㆍ", "ㅣㆍㆍㅣ", "ㆍㅣ", "ㆍㅣㅣ", "ㆍㆍㅣ", "ㆍㆍㅣㅣ", "ㆍㅡ", "ㆍㅡㅣㆍ", "ㆍㅡㅣㆍㅣ", "ㆍㅡㅣ", "ㆍㆍㅡ", "ㅡㆍ", "ㅡㆍㆍㅣ", "ㅡㆍㆍㅣㅣ", "ㅡㆍㅣ", "ㅡㆍㆍ", "ㅡ", "ㅡㅣ", "ㅣ"};
        for (int i = 0; i < paths.length; i++) CHEON_VOWELS.put(paths[i], String.valueOf(VOWELS.charAt(i)));
        CHEON_VOWELS.put("ㆍ", "ㆍ");
        CHEON_VOWELS.put("ㆍㆍ", "ㆍㆍ");
    }
    private final KoreanLayout.Type type;
    private long lastTime = Long.MIN_VALUE;
    private String lastToken = "", output = "", cheonPath = "";
    private int cycleIndex;
    private final ArrayList<Character> vowelParts = new ArrayList<>();
    private final ArrayDeque<UndoKey> undoKeys = new ArrayDeque<>();

    /** Everything needed to resume selection after reversing a physical key. */
    private static final class State {
        final String lastToken, output, cheonPath, vowelParts;
        final int cycleIndex;
        State(KoreanKeyEngine engine) {
            lastToken = engine.lastToken;
            output = engine.output; cheonPath = engine.cheonPath; cycleIndex = engine.cycleIndex;
            StringBuilder vowels = new StringBuilder();
            for (char vowel : engine.vowelParts) vowels.append(vowel);
            vowelParts = vowels.toString();
        }
    }

    private static final class UndoKey {
        final State previous;
        final Edit inverse;
        UndoKey(State previous, Edit inverse) { this.previous = previous; this.inverse = inverse; }
    }

    KoreanKeyEngine(KoreanLayout.Type type) { this.type = type == null ? KoreanLayout.Type.DUBEOL : type; }

    void reset() {
        clearSelection();
        undoKeys.clear();
    }

    private void clearSelection() {
        lastTime = Long.MIN_VALUE; lastToken = ""; output = ""; cheonPath = "";
        cycleIndex = 0; vowelParts.clear();
    }

    /**
     * Undo the latest physical text-producing key and restore its selection state.
     * Callers must pass the current monotonic uptime of the delete action: restored
     * selection stays active for 800 ms after that action, even after a long pause.
     * The 128-key window survives selection timeout; reset and functional/context
     * changes discard it. Null requests ordinary composer/editor deletion and
     * discards pending selection before that raw text can change.
     */
    Edit backspace(long uptimeMillis) {
        if (undoKeys.isEmpty()) { reset(); return null; }
        UndoKey undo = undoKeys.removeLast();
        State state = undo.previous;
        lastTime = uptimeMillis; lastToken = state.lastToken; output = state.output;
        cheonPath = state.cheonPath; cycleIndex = state.cycleIndex;
        vowelParts.clear();
        for (char vowel : state.vowelParts.toCharArray()) vowelParts.add(vowel);
        return undo.inverse;
    }

    Edit press(String token, long uptimeMillis) {
        if (token == null || token.isEmpty()) { reset(); return NONE; }
        boolean modifier = type == KoreanLayout.Type.NARATGEUL && (token.equals("@stroke") || token.equals("@tense"));
        if (token.startsWith("@") && !modifier) { reset(); return NONE; }
        // Naratgeul modifiers address the current letter even after a reading pause.
        // Multi-tap selection, unlike explicit modifiers, expires after 800 ms.
        if (lastTime != Long.MIN_VALUE && uptimeMillis < lastTime) reset();
        State previous = new State(this);
        if (!modifier && lastTime != Long.MIN_VALUE
                && uptimeMillis - lastTime >= MULTITAP_TIMEOUT_MS) clearSelection();
        Edit edit = pressKey(token, uptimeMillis, modifier);
        if (edit.remove != 0 || !edit.append.isEmpty()) {
            String removed = previous.output.substring(previous.output.length() - edit.remove);
            if (undoKeys.size() == MAX_UNDO_KEYS) undoKeys.removeFirst();
            undoKeys.addLast(new UndoKey(previous, new Edit(edit.append.length(), removed)));
        }
        return edit;
    }

    private Edit pressKey(String token, long uptimeMillis, boolean modifier) {
        if (modifier) {
            lastTime = uptimeMillis;
            return modify(token.equals("@stroke"));
        }
        if (type == KoreanLayout.Type.DUBEOL) {
            if (!isJamo(token)) { reset(); return NONE; }
            return new Edit(0, token);
        }
        if (isCheon() && (token.equals("ㅣ") || token.equals("ㆍ") || token.equals("ㅡ"))) {
            Edit edit = cheonVowel(token);
            lastToken = token; lastTime = uptimeMillis;
            return edit;
        }
        String cycle = cycleFor(token);
        if (cycle == null) { reset(); return NONE; }
        boolean repeat = token.equals(lastToken) && !output.isEmpty() && cycle.length() > 1;
        cycleIndex = repeat ? (cycleIndex + 1) % cycle.length() : 0;
        char selected = cycle.charAt(cycleIndex);
        Edit edit;
        if (VOWELS.indexOf(selected) >= 0) {
            int remove = output.length();
            if (vowelParts.isEmpty()) remove = 0;
            if (repeat && !vowelParts.isEmpty()) vowelParts.set(vowelParts.size() - 1, selected);
            else vowelParts.add(selected);
            output = foldVowels(); cheonPath = "";
            edit = new Edit(remove, output);
        } else {
            int remove = repeat ? output.length() : 0;
            output = String.valueOf(selected); cheonPath = ""; vowelParts.clear();
            edit = new Edit(remove, output);
        }
        lastToken = token; lastTime = uptimeMillis;
        return edit;
    }

    private boolean isCheon() {
        return type == KoreanLayout.Type.CHEONJIIN || type == KoreanLayout.Type.CHEONJIIN_CENTER
                || type == KoreanLayout.Type.CHEONJIIN_PLUS || type == KoreanLayout.Type.CHEONJIIN_PLUS_CENTER;
    }

    private Edit cheonVowel(String token) {
        if (cheonPath.equals("ㆍㆍ") && token.equals("ㆍ")) {
            int remove = output.length(); cheonPath = "ㆍ"; output = "ㆍ";
            vowelParts.clear(); cycleIndex = 0;
            return new Edit(remove, output);
        }
        String candidate = cheonPath + token;
        boolean extend = !cheonPath.isEmpty() && CHEON_VOWELS.containsKey(candidate);
        int remove = extend ? output.length() : 0;
        cheonPath = extend ? candidate : token;
        output = CHEON_VOWELS.get(cheonPath);
        vowelParts.clear(); cycleIndex = 0;
        return new Edit(remove, output);
    }

    private static boolean isJamo(String token) {
        return token.length() == 1 && (CONSONANTS.indexOf(token.charAt(0)) >= 0 || VOWELS.indexOf(token.charAt(0)) >= 0);
    }

    private String cycleFor(String token) {
        if (type == KoreanLayout.Type.NARATGEUL) {
            if (token.equals("ㅏㅓ")) return "ㅏㅓ";
            if (token.equals("ㅗㅜ")) return "ㅗㅜ";
            return isJamo(token) ? token : null;
        }
        if (type == KoreanLayout.Type.VEGA_CENTER) return switch (token) {
            case "ㄱㅋ" -> "ㄱㅋㄲ"; case "ㄷㅌ" -> "ㄷㅌㄸ"; case "ㄴㄹ" -> "ㄴㄹ";
            case "ㅁㅅ" -> "ㅁㅅㅆ"; case "ㅂㅍ" -> "ㅂㅍㅃ"; case "ㅈㅊ" -> "ㅈㅊㅉ";
            case "ㅇㅎ" -> "ㅇㅎ"; case "ㅣㅡ" -> "ㅣㅡㅢ"; case "ㅏㅑ", "ㅓㅕ", "ㅗㅛ", "ㅜㅠ" -> token;
            default -> isJamo(token) ? token : null;
        };
        if (type == KoreanLayout.Type.CHEONJIIN || type == KoreanLayout.Type.CHEONJIIN_CENTER) return switch (token) {
            case "ㄱㅋ" -> "ㄱㅋㄲ"; case "ㄴㄹ" -> "ㄴㄹ"; case "ㄷㅌ" -> "ㄷㅌㄸ";
            case "ㅂㅍ" -> "ㅂㅍㅃ"; case "ㅅㅎ" -> "ㅅㅎㅆ"; case "ㅈㅊ" -> "ㅈㅊㅉ";
            case "ㅇㅁ" -> "ㅇㅁ"; default -> isJamo(token) ? token : null;
        };
        if (type == KoreanLayout.Type.CHEONJIIN_PLUS || type == KoreanLayout.Type.CHEONJIIN_PLUS_CENTER) return switch (token) {
            case "ㅋ" -> "ㅋㄲ"; case "ㅌ" -> "ㅌㄸ"; case "ㅍ" -> "ㅍㅃ";
            case "ㅎ" -> "ㅎㅆ"; case "ㅊ" -> "ㅊㅉ";
            default -> isJamo(token) ? token : null;
        };
        if (!isJamo(token)) return null;
        return switch (token) {
            case "ㄱ" -> "ㄱㄲ"; case "ㄷ" -> "ㄷㄸ"; case "ㅂ" -> "ㅂㅃ";
            case "ㅅ" -> "ㅅㅆ"; case "ㅈ" -> "ㅈㅉ";
            case "ㅏ" -> "ㅏㅑ"; case "ㅓ" -> "ㅓㅕ"; case "ㅗ" -> "ㅗㅛ";
            case "ㅜ" -> "ㅜㅠ"; case "ㅐ" -> "ㅐㅒ"; case "ㅔ" -> "ㅔㅖ";
            default -> token;
        };
    }

    private Edit modify(boolean stroke) {
        if (output.isEmpty()) return NONE;
        char old = output.charAt(output.length() - 1);
        char next = stroke ? addStroke(old) : tense(old);
        if (next == 0) {
            // On vowels the tense key separates the next repeated vowel (e.g. ㅜㅜ).
            lastToken = ""; cycleIndex = 0;
            return NONE;
        }
        int remove = output.length();
        if (vowelParts.isEmpty()) output = String.valueOf(next);
        else {
            output = output.substring(0, output.length() - 1) + next;
            vowelParts.clear();
            for (char vowel : output.toCharArray()) vowelParts.add(vowel);
        }
        lastToken = ""; cycleIndex = 0;
        return new Edit(remove, output);
    }

    private static char addStroke(char ch) {
        return switch (ch) {
            case 'ㄱ' -> 'ㅋ'; case 'ㅋ', 'ㄲ' -> 'ㄱ';
            case 'ㄴ' -> 'ㄷ'; case 'ㄷ' -> 'ㅌ'; case 'ㅌ', 'ㄸ' -> 'ㄴ';
            case 'ㅁ' -> 'ㅂ'; case 'ㅂ' -> 'ㅍ'; case 'ㅍ', 'ㅃ' -> 'ㅁ';
            case 'ㅅ' -> 'ㅈ'; case 'ㅈ' -> 'ㅊ'; case 'ㅊ', 'ㅉ' -> 'ㅅ';
            case 'ㅇ' -> 'ㅎ'; case 'ㅎ' -> 'ㅇ';
            case 'ㅏ' -> 'ㅑ'; case 'ㅑ' -> 'ㅏ'; case 'ㅓ' -> 'ㅕ'; case 'ㅕ' -> 'ㅓ';
            case 'ㅗ' -> 'ㅛ'; case 'ㅛ' -> 'ㅗ'; case 'ㅜ' -> 'ㅠ'; case 'ㅠ' -> 'ㅜ';
            case 'ㅐ' -> 'ㅒ'; case 'ㅒ' -> 'ㅐ'; case 'ㅔ' -> 'ㅖ'; case 'ㅖ' -> 'ㅔ';
            default -> 0;
        };
    }

    private static char tense(char ch) {
        return switch (ch) {
            case 'ㄱ', 'ㅋ' -> 'ㄲ'; case 'ㄲ' -> 'ㄱ';
            case 'ㄴ', 'ㄷ', 'ㅌ' -> 'ㄸ'; case 'ㄸ' -> 'ㄷ';
            case 'ㅁ', 'ㅂ', 'ㅍ' -> 'ㅃ'; case 'ㅃ' -> 'ㅂ';
            case 'ㅅ' -> 'ㅆ'; case 'ㅆ' -> 'ㅅ';
            case 'ㅈ', 'ㅊ' -> 'ㅉ'; case 'ㅉ' -> 'ㅈ'; default -> 0;
        };
    }

    private String foldVowels() {
        StringBuilder result = new StringBuilder();
        for (char part : vowelParts) {
            char combined = result.length() == 0 ? 0 : combineVowel(result.charAt(result.length() - 1), part);
            if (combined != 0) result.setCharAt(result.length() - 1, combined);
            else result.append(part);
        }
        return result.toString();
    }

    private static char combineVowel(char first, char second) {
        return switch ("" + first + second) {
            case "ㅏㅣ" -> 'ㅐ'; case "ㅑㅣ" -> 'ㅒ'; case "ㅓㅣ" -> 'ㅔ'; case "ㅕㅣ" -> 'ㅖ';
            case "ㅗㅏ" -> 'ㅘ'; case "ㅗㅐ", "ㅘㅣ" -> 'ㅙ'; case "ㅗㅣ" -> 'ㅚ';
            case "ㅜㅓ" -> 'ㅝ'; case "ㅜㅔ", "ㅝㅣ" -> 'ㅞ'; case "ㅜㅣ" -> 'ㅟ';
            case "ㅡㅣ" -> 'ㅢ'; default -> 0;
        };
    }
}
