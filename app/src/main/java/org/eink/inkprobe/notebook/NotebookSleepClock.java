package org.eink.inkprobe.notebook;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.Locale;

/** Minute-resolution, local civil time. No scheduler or device wakeup belongs to the clock. */
final class NotebookSleepClock {
    final String time, date, month;
    final String[] weekdays = new String[7];
    final int today, days, firstCell;
    final float hourDegrees, minuteDegrees;

    NotebookSleepClock(LocalDateTime now, Locale locale, boolean use24Hour) {
        LocalDate day = now.toLocalDate();
        time = now.format(DateTimeFormatter.ofPattern(use24Hour ? "HH:mm" : "h:mm", locale));
        String label = day.format(DateTimeFormatter.ofPattern("EEEE  ·  d MMMM", locale));
        if (!use24Hour) label += "  ·  " + now.format(DateTimeFormatter.ofPattern("a", locale));
        date = label.toUpperCase(locale);
        month = day.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale));
        today = day.getDayOfMonth();
        days = day.lengthOfMonth();
        DayOfWeek start = WeekFields.of(locale).getFirstDayOfWeek();
        firstCell = Math.floorMod(day.withDayOfMonth(1).getDayOfWeek().getValue() - start.getValue(), 7);
        for (int i = 0; i < 7; i++) weekdays[i] = start.plus(i).getDisplayName(TextStyle.NARROW_STANDALONE, locale);
        minuteDegrees = now.getMinute() * 6;
        hourDegrees = (now.getHour() % 12) * 30 + now.getMinute() / 2f;
    }

    int rows() { return (firstCell + days + 6) / 7; }

    // Android rotation constants are quarter turns. A landscape screen at lock
    // can become a portrait window when the firmware starts its sleep display.
    static int turns(int atLock, int window) { return Math.floorMod(atLock - window, 4); }
}
