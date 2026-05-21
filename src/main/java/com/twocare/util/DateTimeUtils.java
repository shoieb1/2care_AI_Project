package com.twocare.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Date and time parsing/formatting utilities.
 * Mirrors the Python utils.py functions.
 */
public final class DateTimeUtils {

    private DateTimeUtils() {}

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy")
    );

    private static final List<DateTimeFormatter> TIME_FORMATS = List.of(
            DateTimeFormatter.ofPattern("HH:mm"),
            DateTimeFormatter.ofPattern("hh:mm a"),
            DateTimeFormatter.ofPattern("hh:mma"),
            DateTimeFormatter.ofPattern("HH:mm:ss")
    );

    public static LocalDate parseDate(String dateStr) {
        for (DateTimeFormatter fmt : DATE_FORMATS) {
            try {
                return LocalDate.parse(dateStr, fmt);
            } catch (DateTimeParseException ignored) {}
        }
        return null;
    }

    public static LocalTime parseTime(String timeStr) {
        String trimmed = timeStr.strip();
        for (DateTimeFormatter fmt : TIME_FORMATS) {
            try {
                return LocalTime.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {}
        }
        return null;
    }

    public static String formatDateTimeFriendly(LocalDateTime dt) {
        return dt.format(DateTimeFormatter.ofPattern("EEEE, MMMM dd 'at' hh:mm a"));
    }

    public static String formatDateFriendly(LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("EEEE, MMMM dd, yyyy"));
    }

    public static String formatTimeFriendly(LocalTime t) {
        return t.format(DateTimeFormatter.ofPattern("h:mm a"));
    }

    public static String maskPhone(String phone) {
        if (phone.length() > 4) {
            return "x".repeat(phone.length() - 4) + phone.substring(phone.length() - 4);
        }
        return phone;
    }
}
