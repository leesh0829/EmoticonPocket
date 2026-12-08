package app.conpocket;

final class CursorNavigator {
    enum Direction { LEFT, RIGHT, UP, DOWN, SMART_UP, SMART_DOWN, LINE_START, LINE_END }
    static int move(String text, int position, Direction direction) {
        int cursor = Math.max(0, Math.min(text.length(), position));
        return switch (direction) {
            case UP, DOWN -> vertical(text, cursor, direction == Direction.UP);
            case SMART_UP -> {
                int start = text.lastIndexOf('\n', cursor - 1) + 1;
                yield cursor == start ? vertical(text, cursor, true) : start;
            }
            case SMART_DOWN -> {
                int end = text.indexOf('\n', cursor);
                if (end < 0) end = text.length();
                yield cursor == end ? vertical(text, cursor, false) : end;
            }
            case LEFT -> cursor == 0 ? 0 : text.offsetByCodePoints(cursor, -1);
            case RIGHT -> cursor == text.length() ? cursor : text.offsetByCodePoints(cursor, 1);
            case LINE_START -> text.lastIndexOf('\n', cursor - 1) + 1;
            case LINE_END -> {
                int end = text.indexOf('\n', cursor);
                yield end < 0 ? text.length() : end;
            }
        };
    }
    private static int vertical(String text, int cursor, boolean up) {
        int start = text.lastIndexOf('\n', cursor - 1) + 1;
        int column = text.codePointCount(start, cursor);
        int targetStart, targetEnd;
        if (up) {
            if (start == 0) return 0;
            targetEnd = start - 1; targetStart = text.lastIndexOf('\n', targetEnd - 1) + 1;
        } else {
            int end = text.indexOf('\n', cursor);
            if (end < 0) return text.length();
            targetStart = end + 1; targetEnd = text.indexOf('\n', targetStart);
            if (targetEnd < 0) targetEnd = text.length();
        }
        return text.offsetByCodePoints(targetStart, Math.min(column, text.codePointCount(targetStart, targetEnd)));
    }
}
