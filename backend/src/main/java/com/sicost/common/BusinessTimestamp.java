package com.sicost.common;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

public final class BusinessTimestamp {
    private static final DateTimeFormatter SEOUL_DISPLAY = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private BusinessTimestamp() {}

    public static Instant instant(LocalDateTime seoulTime) {
        return seoulTime.atZone(TimeConfiguration.SEOUL).toInstant();
    }

    public static LocalDateTime seoul(Instant instant) {
        return LocalDateTime.ofInstant(instant, TimeConfiguration.SEOUL);
    }

    public static Instant parse(String value) {
        String iso = value.replace(' ', 'T');
        if (iso.endsWith("Z") || iso.matches(".*[+-]\\d{2}:\\d{2}$")) {
            return OffsetDateTime.parse(iso).toInstant();
        }
        if (iso.matches(".*T.*[+-]\\d{2}$")) {
            return OffsetDateTime.parse(iso + ":00").toInstant();
        }
        return instant(LocalDateTime.parse(iso));
    }

    public static String normalizeUtcText(String value) {
        return value == null ? null : parse(value).toString();
    }

    public static String seoulText(OffsetDateTime value) {
        return value == null ? "–" : SEOUL_DISPLAY.format(seoul(value.toInstant()));
    }

    public static String utcText(LocalDateTime seoulTime) {
        return seoulTime == null ? null : instant(seoulTime).toString();
    }
}
