package org.eink.inkprobe.notebook;

import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.Locale;

/** Minute-resolution, local civil time. No scheduler or device wakeup belongs to the clock. */
final class NotebookSleepClock {
    final String time, weekday, period;
    final LocalDate date;
    final Month month;
    private final LocalDateTime minute;
    private final Locale locale;
    private final boolean use24Hour;

    // Reuse the whole month of annotations across minute ticks.
    static final class Month {
        final String[] numbers, lunarDays, occasions;
        final boolean chalkNumbers;
        final String lunarDate;

        Month(LocalDate date, Locale locale) {
            NumberFormat number = NumberFormat.getIntegerInstance(locale);
            chalkNumbers = number.format(0).equals("0");
            int length = date.lengthOfMonth();
            numbers = new String[length];
            lunarDays = new String[length];
            occasions = new String[length];
            for (int i = 0; i < length; i++) {
                NotebookDesktopLunarCalendar.Day lunar = NotebookDesktopLunarCalendar.forDate(date.withDayOfMonth(i + 1));
                numbers[i] = number.format(i + 1);
                lunarDays[i] = lunar.dayLabel;
                occasions[i] = lunar.occasions();
            }
            lunarDate = NotebookDesktopLunarCalendar.forDate(date).fullDate();
        }
    }

    final String[] weekdays = new String[7];
    final int today, days, firstCell;
    final float hourDegrees, minuteDegrees;

    // The alarm and Android time broadcasts can arrive together. Reuse the
    // rendered minute and only rebuild the calendar on a date or locale change.
    static NotebookSleepClock at(long millis, ZoneId zone, Locale locale, boolean use24Hour, NotebookSleepClock old) {
        LocalDateTime now = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone).truncatedTo(ChronoUnit.MINUTES);
        if (old != null && now.equals(old.minute) && locale.equals(old.locale) && use24Hour == old.use24Hour) return old;
        return new NotebookSleepClock(now, locale, use24Hour, old);
    }

    NotebookSleepClock(LocalDateTime now, Locale locale, boolean use24Hour) {
        this(now, locale, use24Hour, null);
    }

    private NotebookSleepClock(LocalDateTime now, Locale locale, boolean use24Hour, NotebookSleepClock old) {
        minute = now.truncatedTo(ChronoUnit.MINUTES);
        this.locale = locale;
        this.use24Hour = use24Hour;
        LocalDate day = now.toLocalDate();
        month = old != null && day.equals(old.date) && locale.equals(old.locale) ? old.month : new Month(day, locale);
        time = now.format(DateTimeFormatter.ofPattern(use24Hour ? "HH:mm" : "h:mm", locale));
        date = day;
        weekday = day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
        period = use24Hour ? "" : now.format(DateTimeFormatter.ofPattern("a", locale));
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
