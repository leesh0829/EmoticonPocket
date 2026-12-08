package app.conpocket;

import java.util.Locale;

/** Korean key arrangements transcribed from the supplied Samsung reference screens. */
final class KoreanLayout {
    enum Type {
        DUBEOL("두벌식", true, true), DANMOEUM("단모음", true, true),
        HYBRID("두벌식 + 단모음", true, false),
        CHEONJIIN("천지인(기본)", false, false), CHEONJIIN_CENTER("천지인(중앙)", false, false),
        CHEONJIIN_PLUS("천지인 플러스(기본)", false, false),
        CHEONJIIN_PLUS_CENTER("천지인 플러스(중앙)", false, false),
        VEGA_CENTER("베가(중앙)", false, false), NARATGEUL("나랏글(기본)", false, false);
        final String title;
        final boolean qwerty, splitSupported;
        Type(String title, boolean qwerty, boolean splitSupported) {
            this.title = title; this.qwerty = qwerty; this.splitSupported = splitSupported;
        }
    }

    final Type type;
    final String title;
    final boolean qwerty, splitSupported;

    private KoreanLayout(Type type) {
        this.type = type; title = type.title; qwerty = type.qwerty; splitSupported = type.splitSupported;
    }

    static KoreanLayout fromId(String id) {
        Type type = Type.DUBEOL;
        if (id != null) {
            try { type = Type.valueOf(id.trim().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException ignored) { /* Stale preferences use the original layout. */ }
        }
        return new KoreanLayout(type);
    }

    static String[] qwertyRows(Type type, boolean shift) {
        if (type == Type.DANMOEUM) return shift
                ? new String[]{"ㅃㅉㄸㄲㅆㅛㅒㅖ", "ㅁㄴㅇㄹㅎㅕㅑㅣ", "ㅋㅌㅊㅍㅠㅡ"}
                : new String[]{"ㅂㅈㄷㄱㅅㅗㅐㅔ", "ㅁㄴㅇㄹㅎㅓㅏㅣ", "ㅋㅌㅊㅍㅜㅡ"};
        return new String[]{shift ? "ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖ" : "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ"};
    }

    static final class Key {
        final String label, token;
        final float weight;
        Key(String label, String token, float weight) { this.label = label; this.token = token; this.weight = weight; }
    }

    private static Key k(String token) { return new Key(token, token, 1); }
    private static Key command(String label, String token) { return new Key(label, token, .55f); }
    private static Key half(String token) { return new Key(token, token, .5f); }
    private static Key wide(String token, float weight) { return new Key(token, token, weight); }
    private static Key space(float weight) { return new Key("한국어", "@space", weight); }

    static Key[][] rows(Type type) {
        if (type == null || type.qwerty) return new Key[0][];
        Key del = command("⌫", "@delete"), enter = command("↵", "@enter");
        Key lang = command("한/영", "@language"), symbols = command("?123", "@symbols");
        Key left = command("◀", "@left"), right = command("▶", "@right");
        Key comma = command(",", "@comma"), period = command(".", "@period");
        Key pairLeft = new Key("◀", "@left", .275f), pairRight = new Key("▶", "@right", .275f);
        Key smallSymbols = new Key("?123", "@symbols", .275f), smallLang = new Key("한/영", "@language", .275f);
        Key smallEnter = new Key("↵", "@enter", .275f);
        if (type == Type.VEGA_CENTER) return new Key[][]{
                {symbols, k("ㄱㅋ"), k("ㅣㅡ"), k("ㅏㅑ"), del},
                {comma, k("ㄷㅌ"), k("ㄴㄹ"), k("ㅓㅕ"), space(.55f)},
                {lang, k("ㅁㅅ"), k("ㅂㅍ"), k("ㅗㅛ"), enter},
                {symbols, k("ㅈㅊ"), k("ㅇㅎ"), k("ㅜㅠ"), period}};
        if (type == Type.NARATGEUL) return new Key[][]{
                {k("ㄱ"), k("ㄴ"), k("ㅏㅓ"), del},
                {k("ㄹ"), k("ㅁ"), k("ㅗㅜ"), space(.55f)},
                {k("ㅅ"), k("ㅇ"), k("ㅣ"), smallSymbols, smallEnter},
                {new Key("획추가", "@stroke", 1), k("ㅡ"), new Key("쌍자음", "@tense", 1), smallSymbols, smallLang}};
        boolean plus = type == Type.CHEONJIIN_PLUS || type == Type.CHEONJIIN_PLUS_CENTER;
        boolean center = type == Type.CHEONJIIN_CENTER || type == Type.CHEONJIIN_PLUS_CENTER;
        if (plus && center) return new Key[][]{
                {left, k("ㅣ"), k("ㆍ"), k("ㅡ"), del},
                {right, half("ㄱ"), half("ㅋ"), half("ㄴ"), half("ㄹ"), half("ㄷ"), half("ㅌ"), enter},
                {comma, half("ㅂ"), half("ㅍ"), half("ㅅ"), half("ㅎ"), half("ㅈ"), half("ㅊ"), period},
                {symbols, lang, k("ㅇ"), k("ㅁ"), space(2), comma, period}};
        if (plus) return new Key[][]{
                {k("ㅣ"), k("ㆍ"), k("ㅡ"), del},
                {half("ㄱ"), half("ㅋ"), half("ㄴ"), half("ㄹ"), half("ㄷ"), half("ㅌ"), enter},
                {half("ㅂ"), half("ㅍ"), half("ㅅ"), half("ㅎ"), half("ㅈ"), half("ㅊ"), pairLeft, pairRight},
                {symbols, lang, k("ㅇ"), k("ㅁ"), space(2), comma, period}};
        if (center) return new Key[][]{
                {left, k("ㅣ"), k("ㆍ"), k("ㅡ"), del},
                {right, k("ㄱㅋ"), k("ㄴㄹ"), k("ㄷㅌ"), enter},
                {comma, k("ㅂㅍ"), k("ㅅㅎ"), k("ㅈㅊ"), period},
                {symbols, lang, wide("ㅇㅁ", 1), space(1), comma}};
        return new Key[][]{
                {k("ㅣ"), k("ㆍ"), k("ㅡ"), del},
                {k("ㄱㅋ"), k("ㄴㄹ"), k("ㄷㅌ"), enter},
                {k("ㅂㅍ"), k("ㅅㅎ"), k("ㅈㅊ"), pairLeft, pairRight},
                {symbols, lang, wide("ㅇㅁ", 1), space(1), comma, period}};
    }
}
