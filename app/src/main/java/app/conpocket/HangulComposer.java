package app.conpocket;

/** Two-set Korean composition, independent of Android so syllable rules can be tested. */
final class HangulComposer {
    private static final String LEADS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    private static final String TAILS = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";
    private final StringBuilder keys = new StringBuilder();
    void append(char key) { keys.append(key); }

    String text() {
        StringBuilder result = new StringBuilder();
        int position = 0;
        while (position < keys.length()) {
            char current = keys.charAt(position++);
            int lead = LEADS.indexOf(current);
            if (lead >= 0 && isVowelAt(position)) {
                char vowel = keys.charAt(position++);
                while (isVowelAt(position)) {
                    char combined = combineVowel(vowel, keys.charAt(position));
                    if (combined == 0) break;
                    vowel = combined;
                    position++;
                }
                int tail = 0;
                if (position < keys.length()) {
                    int candidate = TAILS.indexOf(keys.charAt(position));
                    // A consonant immediately followed by a vowel starts the next syllable.
                    if (candidate > 0 && !isVowelAt(position + 1)) {
                        tail = candidate;
                        position++;
                        if (position < keys.length() && !isVowelAt(position + 1)) {
                            char combined = combineTail(TAILS.charAt(tail), keys.charAt(position));
                            if (combined != 0) {
                                tail = TAILS.indexOf(combined);
                                position++;
                            }
                        }
                    }
                }
                result.append((char) (0xAC00 + (lead * 21 + VOWELS.indexOf(vowel)) * 28 + tail));
            } else if (VOWELS.indexOf(current) >= 0) {
                while (isVowelAt(position)) {
                    char combined = combineVowel(current, keys.charAt(position));
                    if (combined == 0) break;
                    current = combined;
                    position++;
                }
                result.append(current);
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private boolean isVowelAt(int position) {
        return position < keys.length() && VOWELS.indexOf(keys.charAt(position)) >= 0;
    }

    private static char combineVowel(char first, char second) {
        return switch ("" + first + second) {
            case "ㅗㅏ" -> 'ㅘ'; case "ㅗㅐ", "ㅘㅣ" -> 'ㅙ'; case "ㅗㅣ" -> 'ㅚ';
            case "ㅜㅓ" -> 'ㅝ'; case "ㅜㅔ", "ㅝㅣ" -> 'ㅞ'; case "ㅜㅣ" -> 'ㅟ';
            case "ㅡㅣ" -> 'ㅢ'; default -> 0;
        };
    }

    private static char combineTail(char first, char second) {
        return switch ("" + first + second) {
            case "ㄱㅅ" -> 'ㄳ'; case "ㄴㅈ" -> 'ㄵ'; case "ㄴㅎ" -> 'ㄶ';
            case "ㄹㄱ" -> 'ㄺ'; case "ㄹㅁ" -> 'ㄻ'; case "ㄹㅂ" -> 'ㄼ';
            case "ㄹㅅ" -> 'ㄽ'; case "ㄹㅌ" -> 'ㄾ'; case "ㄹㅍ" -> 'ㄿ';
            case "ㄹㅎ" -> 'ㅀ'; case "ㅂㅅ" -> 'ㅄ'; default -> 0;
        };
    }
    boolean isEmpty() { return keys.length() == 0; }
    void clear() { keys.setLength(0); }
    boolean backspace() {
        if (isEmpty()) return false;
        keys.setLength(keys.length() - 1);
        return true;
    }
}
