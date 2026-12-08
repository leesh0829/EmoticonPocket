package app.conpocket;

import org.junit.Test;
import static org.junit.Assert.*;

/** Actual key sequences, through the existing composer, for each input family. */
public class KoreanLayoutEngineTest {
    private static final class Typist {
        final KoreanKeyEngine engine;
        final HangulComposer composer = new HangulComposer();
        long time = 10;
        Typist(KoreanLayout.Type type) { engine = new KoreanKeyEngine(type); }
        Typist key(String token) {
            KoreanKeyEngine.Edit edit = engine.press(token, time);
            time += 50;
            for (int i = 0; i < edit.remove; i++) assertTrue(composer.backspace());
            for (char ch : edit.append.toCharArray()) composer.append(ch);
            return this;
        }
        Typist keys(String... tokens) { for (String token : tokens) key(token); return this; }
        Typist erase() {
            KoreanKeyEngine.Edit edit = engine.backspace(time);
            time += 50;
            assertNotNull("A physical Korean keystroke is pending", edit);
            for (int i = 0; i < edit.remove; i++) assertTrue(composer.backspace());
            for (char ch : edit.append.toCharArray()) composer.append(ch);
            return this;
        }
        Typist pause() { time += 1000; return this; }
        String text() { return composer.text(); }
    }

    @Test public void standardQwertyKeepsIndependentRepeatedLetters() {
        assertEquals("학교", new Typist(KoreanLayout.Type.DUBEOL)
                .keys("ㅎ", "ㅏ", "ㄱ", "ㄱ", "ㅛ").text());
        assertEquals("까", new Typist(KoreanLayout.Type.DUBEOL).keys("ㄲ", "ㅏ").text());
    }

    @Test public void danmoeumRepeatsMakeTenseConsonantsAndYVowels() {
        assertEquals("까", new Typist(KoreanLayout.Type.DANMOEUM).keys("ㄱ", "ㄱ", "ㅏ").text());
        assertEquals("학교", new Typist(KoreanLayout.Type.DANMOEUM)
                .keys("ㅎ", "ㅏ", "ㄱ").pause().keys("ㄱ", "ㅗ", "ㅗ").text());
        assertEquals("얘예", new Typist(KoreanLayout.Type.DANMOEUM)
                .keys("ㅇ", "ㅐ", "ㅐ", "ㅇ", "ㅔ", "ㅔ").text());
    }

    @Test public void hybridUsesTheStandardRowsWithDanmoeumCycling() {
        assertEquals(10, KoreanLayout.qwertyRows(KoreanLayout.Type.HYBRID, false)[0].length());
        assertEquals("꺄", new Typist(KoreanLayout.Type.HYBRID).keys("ㄱ", "ㄱ", "ㅏ", "ㅏ").text());
    }

    @Test public void cheonjiinUsesVowelStrokesAndThreePressTenseCycle() {
        for (KoreanLayout.Type type : new KoreanLayout.Type[]{KoreanLayout.Type.CHEONJIIN, KoreanLayout.Type.CHEONJIIN_CENTER}) {
            assertEquals("한글", new Typist(type).keys("ㅅㅎ", "ㅅㅎ", "ㅣ", "ㆍ", "ㄴㄹ", "ㄱㅋ", "ㅡ", "ㄴㄹ", "ㄴㄹ").text());
            assertEquals("까", new Typist(type).keys("ㄱㅋ", "ㄱㅋ", "ㄱㅋ", "ㅣ", "ㆍ").text());
            assertEquals("가카", new Typist(type).keys("ㄱㅋ", "ㅣ", "ㆍ", "ㄱㅋ", "ㄱㅋ", "ㅣ", "ㆍ").text());
        }
    }

    @Test public void cheonjiinBuildsAllTwentyOneModernVowels() {
        String[] paths = {"ㅣㆍ", "ㅣㆍㅣ", "ㅣㆍㆍ", "ㅣㆍㆍㅣ", "ㆍㅣ", "ㆍㅣㅣ", "ㆍㆍㅣ", "ㆍㆍㅣㅣ", "ㆍㅡ", "ㆍㅡㅣㆍ", "ㆍㅡㅣㆍㅣ", "ㆍㅡㅣ", "ㆍㆍㅡ", "ㅡㆍ", "ㅡㆍㆍㅣ", "ㅡㆍㆍㅣㅣ", "ㅡㆍㅣ", "ㅡㆍㆍ", "ㅡ", "ㅡㅣ", "ㅣ"};
        String vowels = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
        for (int i = 0; i < paths.length; i++) {
            Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN);
            for (char ch : paths[i].toCharArray()) typist.key(String.valueOf(ch));
            assertEquals(paths[i], String.valueOf(vowels.charAt(i)), typist.text());
        }
    }

    @Test public void cheonjiinTimeoutBeginsAnotherConsonantInsteadOfReplacingFinal() {
        assertEquals("신라", new Typist(KoreanLayout.Type.CHEONJIIN)
                .keys("ㅅㅎ", "ㅣ", "ㄴㄹ").pause().keys("ㄴㄹ", "ㄴㄹ", "ㅣ", "ㆍ").text());
    }

    @Test public void cheonjiinPlusSeparatesConsonantKeysAndRetainsVowelBuilding() {
        for (KoreanLayout.Type type : new KoreanLayout.Type[]{KoreanLayout.Type.CHEONJIIN_PLUS, KoreanLayout.Type.CHEONJIIN_PLUS_CENTER}) {
            assertEquals("한글", new Typist(type).keys("ㅎ", "ㅣ", "ㆍ", "ㄴ", "ㄱ", "ㅡ", "ㄹ").text());
            assertEquals("까", new Typist(type).keys("ㅋ", "ㅋ", "ㅣ", "ㆍ").text());
            assertEquals("학교", new Typist(type).keys("ㅎ", "ㅣ", "ㆍ", "ㄱ", "ㄱ", "ㆍ", "ㆍ", "ㅡ").text());
        }
    }

    @Test public void vegaUsesPairedVowelsAndThreeTapConsonants() {
        assertEquals("한글", new Typist(KoreanLayout.Type.VEGA_CENTER)
                .keys("ㅇㅎ", "ㅇㅎ", "ㅏㅑ", "ㄴㄹ", "ㄱㅋ", "ㅣㅡ", "ㅣㅡ", "ㄴㄹ", "ㄴㄹ").text());
        assertEquals("까", new Typist(KoreanLayout.Type.VEGA_CENTER).keys("ㄱㅋ", "ㄱㅋ", "ㄱㅋ", "ㅏㅑ").text());
        assertEquals("괘", new Typist(KoreanLayout.Type.VEGA_CENTER).keys("ㄱㅋ", "ㅗㅛ", "ㅏㅑ", "ㅣㅡ").text());
    }

    @Test public void vegaThirdTapOfVerticalHorizontalVowelKeyMakesUi() {
        assertEquals("의", new Typist(KoreanLayout.Type.VEGA_CENTER).keys("ㅇㅎ", "ㅣㅡ", "ㅣㅡ", "ㅣㅡ").text());
    }

    @Test public void naratgeulUsesStrokeAndTenseKeysRatherThanConsonantCycling() {
        assertEquals("한글", new Typist(KoreanLayout.Type.NARATGEUL)
                .keys("ㅇ", "@stroke", "ㅏㅓ", "ㄴ", "ㄱ", "ㅡ", "ㄹ").text());
        assertEquals("카까", new Typist(KoreanLayout.Type.NARATGEUL)
                .keys("ㄱ", "@stroke", "ㅏㅓ", "ㄱ", "@tense", "ㅏㅓ").text());
        assertEquals("학교", new Typist(KoreanLayout.Type.NARATGEUL)
                .keys("ㅇ", "@stroke", "ㅏㅓ", "ㄱ", "ㄱ", "ㅗㅜ", "@stroke").text());
        assertEquals("얘", new Typist(KoreanLayout.Type.NARATGEUL).keys("ㅇ", "ㅏㅓ", "@stroke", "ㅣ").text());
        assertEquals("서울", new Typist(KoreanLayout.Type.NARATGEUL)
                .keys("ㅅ", "ㅏㅓ", "ㅏㅓ", "ㅇ", "ㅗㅜ", "ㅗㅜ", "ㄹ").text());
    }

    @Test public void cheonjiinPlusUsesTheAspiratedKeysForAllFiveTenseConsonants() {
        String keys = "ㅋㅌㅍㅎㅊ", tense = "ㄲㄸㅃㅆㅉ";
        for (int i = 0; i < keys.length(); i++) {
            String key = String.valueOf(keys.charAt(i));
            assertEquals(String.valueOf(tense.charAt(i)), new Typist(KoreanLayout.Type.CHEONJIIN_PLUS).keys(key, key).text());
        }
    }

    @Test public void cheonjiinThirdDotCyclesBackToOnePendingDot() {
        assertEquals("ㆍ", new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㆍ", "ㆍ", "ㆍ").text());
    }

    @Test public void naratgeulStrokeModifiesTheCombinedAeAndEVowels() {
        assertEquals("얘", new Typist(KoreanLayout.Type.NARATGEUL).keys("ㅇ", "ㅏㅓ", "ㅣ", "@stroke").text());
        assertEquals("예", new Typist(KoreanLayout.Type.NARATGEUL).keys("ㅇ", "ㅏㅓ", "ㅏㅓ", "ㅣ", "@stroke").text());
    }

    @Test public void explicitNaratgeulModifiersSurviveAReadingPause() {
        assertEquals("카", new Typist(KoreanLayout.Type.NARATGEUL).key("ㄱ").pause().keys("@stroke", "ㅏㅓ").text());
    }

    @Test public void timeoutBoundaryPreservesTheOldFinalAndResetDoesNotRemoveIt() {
        KoreanKeyEngine engine = new KoreanKeyEngine(KoreanLayout.Type.CHEONJIIN);
        engine.press("ㄱㅋ", 10);
        assertEquals(1, engine.press("ㄱㅋ", 809).remove);
        assertEquals(0, engine.press("ㄱㅋ", 1609).remove);
        engine.reset();
        assertEquals(0, engine.press("ㄱㅋ", 1610).remove);
    }

    @Test public void modifiersWithoutAPendingLetterNeverBecomeText() {
        assertEquals("", new Typist(KoreanLayout.Type.NARATGEUL).keys("@stroke", "@tense").text());
    }

    @Test public void commandsAndResetCannotEditAnEarlierComposer() {
        for (KoreanLayout.Type type : KoreanLayout.Type.values()) {
            KoreanKeyEngine engine = new KoreanKeyEngine(type);
            engine.press("ㄱ", 1);
            for (String command : new String[]{"@delete", "@enter", "@space", "@language", "@symbols", "@comma", "@period", "@left", "@right"}) {
                KoreanKeyEngine.Edit edit = engine.press(command, 2);
                assertEquals(0, edit.remove); assertEquals("", edit.append);
            }
            engine.reset();
            assertEquals(0, engine.press("ㄱ", 3).remove);
        }
    }

    @Test public void invalidOrClockReversedInputDoesNotOverwritePendingText() {
        KoreanKeyEngine engine = new KoreanKeyEngine(KoreanLayout.Type.CHEONJIIN);
        engine.press("ㄱㅋ", 100);
        assertEquals(0, engine.press("ㄱㅋ", 99).remove);
        engine.reset();
        assertEquals("", engine.press(null, 300).append);
    }

    @Test public void cheonjiinDeletionUndoesOneVowelStrokeAndContinuesItsPath() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㄱㅋ", "ㅣ", "ㆍ", "ㆍ");
        assertEquals("갸", typist.text());
        assertEquals("가", typist.erase().text());
        assertEquals("갸", typist.key("ㆍ").text());
        assertEquals("가", typist.erase().text());
        assertEquals("기", typist.erase().text());
        assertEquals("ㄱ", typist.erase().text());
        assertEquals("", typist.erase().text());
        assertNull(typist.engine.backspace(typist.time));
    }

    @Test public void consonantDeletionRestoresItsPreviousMultitapSelection() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㄱㅋ", "ㄱㅋ", "ㄱㅋ");
        assertEquals("ㄲ", typist.text());
        assertEquals("ㅋ", typist.erase().text());
        assertEquals("ㄲ", typist.key("ㄱㅋ").text());
    }

    @Test public void deletionRestoresPendingTwoDotOutputAtomically() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㆍ", "ㆍ", "ㅣ");
        assertEquals("ㅕ", typist.text());
        assertEquals("ㆍㆍ", typist.erase().text());
        assertEquals("ㆍ", typist.erase().text());
        assertEquals("", typist.erase().text());
        assertNull(typist.engine.backspace(typist.time));
    }

    @Test public void naratgeulDeletionUndoesModifiersAndRestoresTheirTargets() {
        Typist consonant = new Typist(KoreanLayout.Type.NARATGEUL).keys("ㄱ", "@stroke");
        assertEquals("ㅋ", consonant.text());
        assertEquals("ㄱ", consonant.erase().text());
        assertEquals("ㄲ", consonant.key("@tense").text());
        Typist vowel = new Typist(KoreanLayout.Type.NARATGEUL).keys("ㅇ", "ㅏㅓ", "ㅣ", "@stroke");
        assertEquals("얘", vowel.text());
        assertEquals("애", vowel.erase().text());
        assertEquals("아", vowel.erase().text());
        assertEquals("야", vowel.key("@stroke").text());
    }

    @Test public void timeoutPreservesDeletionHistoryButResetEndsIt() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).key("ㄱㅋ").pause().key("ㄱㅋ");
        assertEquals("ㄱㄱ", typist.text());
        assertEquals("ㄱ", typist.erase().text());
        assertEquals("", typist.erase().text());
        assertNull(typist.engine.backspace(typist.time));
        typist.keys("ㄱㅋ", "ㅣ");
        typist.engine.reset();
        assertNull(typist.engine.backspace(typist.time));
        assertEquals("기", typist.text());
    }

    @Test public void deletionAfterAReadingPauseRefreshesVowelSelectionTime() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㄱㅋ", "ㅣ", "ㆍ", "ㆍ");
        assertEquals("갸", typist.text());
        assertEquals("가", typist.pause().erase().text());
        assertEquals("갸", typist.key("ㆍ").text());
    }

    @Test public void undoAcrossTimeoutRestoresEarlierVowelStrokeHistoryAndContinuation() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN).keys("ㄱㅋ", "ㅣ", "ㆍ", "ㆍ");
        assertEquals("갼", typist.pause().key("ㄴㄹ").text());
        assertEquals("갸", typist.erase().text());
        assertEquals("가", typist.erase().text());
        assertEquals("갸", typist.key("ㆍ").text());
    }

    @Test public void deletionHistoryHasABoundedWindowAndLeavesOlderRawTextIntact() {
        Typist typist = new Typist(KoreanLayout.Type.CHEONJIIN);
        for (int i = 0; i < 140; i++) typist.key(i % 2 == 0 ? "ㄱㅋ" : "ㄴㄹ");
        for (int i = 0; i < 128; i++) typist.erase();
        assertEquals("ㄱㄴㄱㄴㄱㄴㄱㄴㄱㄴㄱㄴ", typist.text());
        assertNull(typist.engine.backspace(typist.time));
    }

    @Test public void layoutDefinitionsMatchReferenceAndExposeReachableControls() {
        assertEquals(KoreanLayout.Type.DUBEOL, KoreanLayout.fromId("not-a-layout").type);
        assertEquals(KoreanLayout.Type.DUBEOL, KoreanLayout.fromId(null).type);
        assertArrayEquals(new String[]{"ㅂㅈㄷㄱㅅㅗㅐㅔ", "ㅁㄴㅇㄹㅎㅓㅏㅣ", "ㅋㅌㅊㅍㅜㅡ"}, KoreanLayout.qwertyRows(KoreanLayout.Type.DANMOEUM, false));
        for (KoreanLayout.Type type : KoreanLayout.Type.values()) {
            KoreanLayout layout = KoreanLayout.fromId(type.name());
            assertEquals(type, layout.type);
            assertEquals(type == KoreanLayout.Type.DUBEOL || type == KoreanLayout.Type.DANMOEUM, layout.splitSupported);
            if (layout.qwerty) continue;
            StringBuilder tokens = new StringBuilder();
            for (KoreanLayout.Key[] row : KoreanLayout.rows(type)) for (KoreanLayout.Key key : row) {
                assertTrue(key.weight > 0); assertFalse(key.label.isEmpty());
                tokens.append(key.token).append(' ');
            }
            for (String command : new String[]{"@delete", "@enter", "@space", "@language", "@symbols"}) assertTrue(type + " " + command, tokens.toString().contains(command));
        }
    }
}
