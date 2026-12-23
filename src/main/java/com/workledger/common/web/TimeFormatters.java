package com.workledger.common.web;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Instant formatting helper exposed to Thymeleaf templates as {@code @timeFmt}. */
@Component("timeFmt")
public class TimeFormatters {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter TIME_ONLY =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    public String dateTime(Instant instant) {
        return instant == null ? "" : DATE_TIME.format(instant);
    }

    public String time(Instant instant) {
        return instant == null ? "" : TIME_ONLY.format(instant);
    }

    public String iso(Instant instant) {
        return instant == null ? "" : instant.toString();
    }

    /** Minutes to "Hh Mm". */
    public String hoursMinutes(Number minutes) {
        if (minutes == null) {
            return "0h 00m";
        }
        long total = minutes.longValue();
        return (total / 60) + "h " + String.format("%02d", total % 60) + "m";
    }
}
