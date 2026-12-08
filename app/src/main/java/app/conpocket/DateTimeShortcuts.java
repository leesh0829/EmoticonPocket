package app.conpocket;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Korean date/time text, evaluated using the instant supplied by the insertion action. */
public final class DateTimeShortcuts {
    public static final String DEFAULT_TIME = "a hh시 mm분 ss초";
    public static final String DEFAULT_DATE = "yyyy년 MM월 dd일 E요일";
    private static final ZonedDateTime VALIDATION_TIME = ZonedDateTime.of(
            2026, 12, 8, 13, 24, 35, 0, ZoneId.of("Asia/Seoul"));

    private DateTimeShortcuts() { }

    public static boolean valid(String pattern) {
        if (pattern == null || pattern.trim().isEmpty()) return false;
        try {
            formatter(pattern).format(VALIDATION_TIME);
            return true;
        } catch (IllegalArgumentException | DateTimeException invalid) {
            return false;
        }
    }

    public static String time(String pattern, ZonedDateTime now) {
        return format(pattern, DEFAULT_TIME, now);
    }

    public static String date(String pattern, ZonedDateTime now) {
        return format(pattern, DEFAULT_DATE, now);
    }

    private static String format(String pattern, String fallback, ZonedDateTime now) {
        if (valid(pattern)) {
            try { return formatter(pattern).format(now); }
            catch (IllegalArgumentException | DateTimeException invalid) { /* Stored patterns may be obsolete. */ }
        }
        return formatter(fallback).format(now);
    }

    private static DateTimeFormatter formatter(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.KOREAN);
    }
}
