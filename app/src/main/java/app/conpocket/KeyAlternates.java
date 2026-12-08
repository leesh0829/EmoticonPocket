package app.conpocket;

final class KeyAlternates {
    static String[] forKey(char key) {
        String values = switch (key) {
            case ',' -> "@-/;#☺,?!'$:";
            case '.' -> "…#*♡~:.@'!?,";
            case '1' -> "1½⅓¼⅕⅙⅛"; case '2' -> "2⅔⅖"; case '3' -> "3¾⅗⅜";
            case '4' -> "4⅘"; case '5' -> "5⅚⅝"; case '7' -> "7⅞";
            case '0' -> "0∅";
            case 'ㄱ' -> "ㄱㄲ"; case 'ㄲ' -> "ㄲㄱ";
            case 'ㄷ' -> "ㄷㄸ"; case 'ㄸ' -> "ㄸㄷ";
            case 'ㅂ' -> "ㅂㅃ"; case 'ㅃ' -> "ㅃㅂ";
            case 'ㅅ' -> "ㅅㅆ"; case 'ㅆ' -> "ㅆㅅ";
            case 'ㅈ' -> "ㅈㅉ"; case 'ㅉ' -> "ㅉㅈ";
            case 'ㅐ' -> "ㅐㅒ"; case 'ㅒ' -> "ㅒㅐ";
            case 'ㅔ' -> "ㅔㅖ"; case 'ㅖ' -> "ㅖㅔ";
            case 'ㅗ' -> "ㅗㅘㅙㅚ"; case 'ㅜ' -> "ㅜㅝㅞㅟ"; case 'ㅡ' -> "ㅡㅢ";
            default -> Character.isLetter(key) && key < 128
                    ? "" + key + (Character.isUpperCase(key) ? Character.toLowerCase(key) : Character.toUpperCase(key))
                    : String.valueOf(key);
        };
        String[] result = new String[values.length()];
        for (int i = 0; i < values.length(); i++) result[i] = values.substring(i, i + 1);
        return result;
    }
    static int initial(char key, int count) {
        if ((key == ',' || key == '.') && count > 6) return 6;
        return count > 1 && Character.isLetter(key) ? 1 : 0;
    }
}
