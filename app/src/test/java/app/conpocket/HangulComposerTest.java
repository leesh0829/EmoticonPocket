package app.conpocket;

import org.junit.Test;
import static org.junit.Assert.*;

public class HangulComposerTest {
    private HangulComposer type(String keys) {
        HangulComposer composer = new HangulComposer();
        for (char key : keys.toCharArray()) composer.append(key);
        return composer;
    }

    @Test public void composesGreetingFromIndividualKeys() {
        assertEquals("안녕하세요", type("ㅇㅏㄴㄴㅕㅇㅎㅏㅅㅔㅇㅛ").text());
    }

    @Test public void showsEachStageOfASyllable() {
        HangulComposer composer = new HangulComposer();
        composer.append('ㅎ'); assertEquals("ㅎ", composer.text());
        composer.append('ㅏ'); assertEquals("하", composer.text());
        composer.append('ㄴ'); assertEquals("한", composer.text());
        composer.append('ㄱ'); assertEquals("한ㄱ", composer.text());
        composer.append('ㅡ'); assertEquals("한그", composer.text());
        composer.append('ㄹ'); assertEquals("한글", composer.text());
    }

    @Test public void movesFinalConsonantWhenAVowelFollows() {
        assertEquals("가나", type("ㄱㅏㄴㅏ").text());
        assertEquals("가까", type("ㄱㅏㄲㅏ").text());
    }

    @Test public void splitsCompoundFinalWhenAVowelFollows() {
        assertEquals("갑사", type("ㄱㅏㅂㅅㅏ").text());
        assertEquals("달가", type("ㄷㅏㄹㄱㅏ").text());
        assertEquals("값이", type("ㄱㅏㅂㅅㅇㅣ").text());
        assertEquals("읽어", type("ㅇㅣㄹㄱㅇㅓ").text());
    }

    @Test public void composesCompoundVowels() {
        assertEquals("과괘괴궈궤귀긔", type("ㄱㅗㅏㄱㅗㅐㄱㅗㅣㄱㅜㅓㄱㅜㅔㄱㅜㅣㄱㅡㅣ").text());
        assertEquals("괘궤", type("ㄱㅗㅏㅣㄱㅜㅓㅣ").text());
    }

    @Test public void preservesStandaloneJamoAndRepeatedConsonants() {
        assertEquals("ㅋㅋㅋㅎㅎㅎ", type("ㅋㅋㅋㅎㅎㅎ").text());
        assertEquals("ㅙㅣ", type("ㅗㅏㅣㅣ").text());
        assertEquals("ㄱㄱ", type("ㄱㄱ").text());
    }

    @Test public void handlesShiftedConsonantsAndVowels() {
        assertEquals("까때뻐써쪄얘예", type("ㄲㅏㄸㅐㅃㅓㅆㅓㅉㅕㅇㅒㅇㅖ").text());
    }

    @Test public void backspaceUndoesOneKeystrokeIncludingCompoundFinals() {
        HangulComposer composer = type("ㄱㅏㅂㅅ");
        assertEquals("값", composer.text());
        assertTrue(composer.backspace()); assertEquals("갑", composer.text());
        assertTrue(composer.backspace()); assertEquals("가", composer.text());
        assertTrue(composer.backspace()); assertEquals("ㄱ", composer.text());
        assertTrue(composer.backspace()); assertEquals("", composer.text());
        assertFalse(composer.backspace());
    }

    @Test public void backspaceRestoresFinalAfterSyllableRedistribution() {
        HangulComposer composer = type("ㄱㅏㅂㅅㅏ");
        assertEquals("갑사", composer.text());
        composer.backspace(); assertEquals("값", composer.text());
        composer = type("ㄱㅗㅏ");
        composer.backspace(); assertEquals("고", composer.text());
    }

    @Test public void clearStartsANewComposition() {
        HangulComposer composer = type("ㅎㅏㄴ");
        composer.clear();
        assertTrue(composer.isEmpty());
        assertEquals("", composer.text());
        composer.append('ㄱ'); composer.append('ㅏ');
        assertEquals("가", composer.text());
    }

    @Test public void composesAllModernUnicodeSyllables() {
        String leads = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
        String vowels = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
        String tails = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";
        for (int l = 0; l < 19; l++) for (int v = 0; v < 21; v++) for (int t = 0; t < 28; t++) {
            String keys = "" + leads.charAt(l) + vowels.charAt(v) + (t == 0 ? "" : tails.charAt(t));
            assertEquals("keys: " + keys, String.valueOf((char) (0xAC00 + (l * 21 + v) * 28 + t)), type(keys).text());
        }
    }
}
