package app.conpocket;

import org.junit.Test;
import static org.junit.Assert.*;
import static app.conpocket.CursorNavigator.Direction.*;

public class CursorNavigatorTest {
    @Test public void upAndDownPreserveCodePointColumnAcrossLogicalLines() {
        String text = "abcd\n가😀나\nxy";
        assertEquals(2, CursorNavigator.move(text, 8, UP));
        assertEquals(12, CursorNavigator.move(text, 8, DOWN));
        assertEquals(8, CursorNavigator.move(text, 2, DOWN));
    }
    @Test public void arrowsMoveOneCharacterWithoutSplittingSurrogates() {
        assertEquals(1, CursorNavigator.move("가😀나", 3, LEFT));
        assertEquals(3, CursorNavigator.move("가😀나", 1, RIGHT));
        assertEquals(0, CursorNavigator.move("가😀나", 0, LEFT));
        assertEquals(4, CursorNavigator.move("가😀나", 4, RIGHT));
    }
    @Test public void homeAndEndStayOnTheCurrentLine() {
        String text = "첫줄\n둘째 줄\n마지막";
        assertEquals(3, CursorNavigator.move(text, 5, LINE_START));
        assertEquals(7, CursorNavigator.move(text, 5, LINE_END));
        assertEquals(3, CursorNavigator.move(text, 7, LINE_START));
        assertEquals(7, CursorNavigator.move(text, 7, LINE_END));
    }
    @Test public void emptyAndTrailingLinesAreHandled() {
        assertEquals(0, CursorNavigator.move("", 0, LINE_END));
        assertEquals(2, CursorNavigator.move("가\n", 2, LINE_START));
        assertEquals(2, CursorNavigator.move("가\n", 2, LINE_END));
        assertEquals(0, CursorNavigator.move("가", -100, LEFT));
        assertEquals(1, CursorNavigator.move("가", 100, RIGHT));
    }
}
