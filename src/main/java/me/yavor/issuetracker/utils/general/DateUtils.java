package me.yavor.issuetracker.utils.general;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public class DateUtils {
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    /** A stored UTC timestamp as an instant, which is sent with a trailing "Z". */
    public static Instant toInstant(LocalDateTime utc) {
        return utc == null
                ? null
                : utc.toInstant(ZoneOffset.UTC);
    }

    public static String nowFormatted() {
        return now().format(DATE_TIME_FORMATTER);
    }
}
