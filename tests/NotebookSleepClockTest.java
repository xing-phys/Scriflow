package org.eink.inkprobe.notebook;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.WeekFields;
import java.util.Locale;

public final class NotebookSleepClockTest {
    public static void main(String[] args) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 18, 22, 18, 59);
        NotebookSleepClock clock = new NotebookSleepClock(now, Locale.US, false);
        assert clock.time.equals("10:18") && clock.date.endsWith("PM");
        assert clock.minuteDegrees == 108 && clock.hourDegrees == 309;
        assert clock.firstCell == 2 && clock.today == 18 && clock.rows() == 5;
        assert new NotebookSleepClock(now.plusSeconds(1), Locale.US, true).time.equals("22:19");
        NotebookSleepClock midnight = new NotebookSleepClock(LocalDateTime.of(2027, 1, 1, 0, 0), Locale.US, false);
        assert midnight.time.equals("12:00") && midnight.date.endsWith("AM") && midnight.today == 1;
        assert midnight.hourDegrees == 0 && midnight.minuteDegrees == 0;
        for (Locale locale : new Locale[]{Locale.US, Locale.UK, Locale.CHINA}) {
            for (int i = 0; i < 12 * 28; i++) {
                YearMonth month = YearMonth.of(2024, 1).plusMonths(i);
                LocalDate last = month.atEndOfMonth();
                NotebookSleepClock end = new NotebookSleepClock(last.atStartOfDay(), locale, true);
                assert end.days == month.lengthOfMonth() && end.today == end.days;
                assert end.rows() >= 4 && end.rows() <= 6;
                assert (end.firstCell + end.days - 1) % 7 == last.get(WeekFields.of(locale).dayOfWeek()) - 1;
                assert end.time.equals("00:00");
            }
        }
        for (int lock = 0; lock < 4; lock++) {
            for (int panel = 0; panel < 4; panel++) {
                int turns = NotebookSleepClock.turns(lock, panel);
                assert turns >= 0 && turns < 4 && (turns + panel) % 4 == lock;
            }
        }
        System.out.println("Sleep clock passed minute, calendar, 12/24 hour and rotation checks.");
    }
}
