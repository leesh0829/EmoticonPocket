package app.conpocket;

final class KeyboardTheme {
    enum Role {
        BACKGROUND("배경"), KEY("일반 키"), FUNCTION("기능 키"), KEY_TEXT("일반 글자"),
        FUNCTION_TEXT("기능 글자"), TOOLBAR("도구 모음"), TOOLBAR_TEXT("도구 아이콘"),
        PRESSED("눌림 색"), POPUP("팝업"), POPUP_TEXT("팝업 글자"), BORDER("테두리");
        final String title;
        Role(String title) { this.title = title; }
    }
    static final String[] STYLES = {"flat", "rounded", "raised", "outline", "pill", "heart", "cat"};
    static final KeyboardTheme[] ALL = {
        new KeyboardTheme("light", "라이트 · 기본", 0xFFE8EAED, 0xFFFFFFFF, 0xFFF8F9FB, 0xFF14171C, 0xFFCCDCF4, 0xFFF4F4F7, 0xFFAED8F1),
        new KeyboardTheme("dark", "다크", 0xFF17191D, 0xFF3D424B, 0xFF292D35, 0xFFFFFFFF, 0xFF4A6487, 0xFF353A45, 0xFF5E789C),
        new KeyboardTheme("sky", "하늘색 · 참고 이미지", 0xFFC7E7FF, 0xFF9BC6EC, 0xFFF0FAFF, 0xFF171C21, 0xFFACD7F7, 0xFFF8B8CA, 0xFFBDE9F2),
        new KeyboardTheme("mint", "민트", 0xFFDDF0E9, 0xFFB4D9CB, 0xFFF4FCF8, 0xFF19362C, 0xFF9ACDB8, 0xFFF2E4CF, 0xFFB3E1D1),
        new KeyboardTheme("lavender", "라벤더", 0xFFE9E1F5, 0xFFCBBCE5, 0xFFFAF7FF, 0xFF2C2240, 0xFFC0AADD, 0xFFF4DEEE, 0xFFD1C6F4)
    };
    final String id, title, keycap, wallpaper;
    final int surface, key, special, ink, accent, popup, selection;
    final int specialInk, toolbar, toolbarInk, popupInk, border, seed;

    KeyboardTheme(String id, String title, int surface, int key, int special, int ink, int accent, int popup, int selection) {
        this(id, title, surface, key, special, ink, accent, popup, selection,
                ink, surface, ink, ink, (ink & 0x00FFFFFF) | 0x30000000, "rounded", "", accent);
    }

    KeyboardTheme(String id, String title, int surface, int key, int special, int ink, int accent, int popup, int selection,
                  int specialInk, int toolbar, int toolbarInk, int popupInk, int border,
                  String keycap, String wallpaper, int seed) {
        this.id = id; this.title = title; this.surface = surface; this.key = key;
        this.special = special; this.ink = ink; this.accent = accent; this.popup = popup; this.selection = selection;
        this.specialInk = specialInk; this.toolbar = toolbar; this.toolbarInk = toolbarInk;
        this.popupInk = popupInk; this.border = border; this.seed = seed;
        this.keycap = validStyle(keycap); this.wallpaper = validWallpaper(wallpaper);
    }

    int color(Role role) {
        return switch (role) {
            case BACKGROUND -> surface;
            case KEY -> key;
            case FUNCTION -> special;
            case KEY_TEXT -> ink;
            case FUNCTION_TEXT -> specialInk;
            case TOOLBAR -> toolbar;
            case TOOLBAR_TEXT -> toolbarInk;
            case PRESSED -> accent;
            case POPUP -> popup;
            case POPUP_TEXT -> popupInk;
            case BORDER -> border;
        };
    }

    KeyboardTheme withColor(Role role, int color) {
        return new KeyboardTheme(id, title,
                role == Role.BACKGROUND ? color : surface, role == Role.KEY ? color : key,
                role == Role.FUNCTION ? color : special, role == Role.KEY_TEXT ? color : ink,
                role == Role.PRESSED ? color : accent, role == Role.POPUP ? color : popup,
                role == Role.PRESSED ? color : selection, role == Role.FUNCTION_TEXT ? color : specialInk,
                role == Role.TOOLBAR ? color : toolbar, role == Role.TOOLBAR_TEXT ? color : toolbarInk,
                role == Role.POPUP_TEXT ? color : popupInk, role == Role.BORDER ? color : border,
                keycap, wallpaper, seed);
    }

    KeyboardTheme withStyle(String style) {
        return new KeyboardTheme(id, title, surface, key, special, ink, accent, popup, selection,
                specialInk, toolbar, toolbarInk, popupInk, border, style, wallpaper, seed);
    }

    KeyboardTheme withWallpaper(String token) {
        return new KeyboardTheme(id, title, surface, key, special, ink, accent, popup, selection,
                specialInk, toolbar, toolbarInk, popupInk, border, keycap, token, seed);
    }

    KeyboardTheme withSeed(int color) {
        return new KeyboardTheme(id, title, surface, key, special, ink, accent, popup, selection,
                specialInk, toolbar, toolbarInk, popupInk, border, keycap, wallpaper, color);
    }

    static String styleTitle(String style) {
        return switch (validStyle(style)) {
            case "flat" -> "플랫";
            case "raised" -> "입체";
            case "outline" -> "윤곽선";
            case "pill" -> "캡슐";
            case "heart" -> "하트";
            case "cat" -> "고양이";
            default -> "둥근 모서리";
        };
    }

    private static String validStyle(String style) {
        if (style != null) for (String candidate : STYLES) if (candidate.equals(style)) return style;
        return "rounded";
    }

    private static String validWallpaper(String token) {
        return token != null && token.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,159}") ? token : "";
    }

    static KeyboardTheme find(String id) {
        for (KeyboardTheme theme : ALL) if (theme.id.equals(id)) return theme;
        return ALL[0];
    }
}
