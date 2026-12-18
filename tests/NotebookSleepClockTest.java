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
        assert clock.time.equals("10:18") && clock.period.equals("PM") && clock.weekday.equals("Friday");
        assert clock.minuteDegrees == 108 && clock.hourDegrees == 309;
        assert clock.firstCell == 2 && clock.today == 18 && clock.rows() == 5;
        assert new NotebookSleepClock(now.plusSeconds(1), Locale.US, true).time.equals("22:19");
        NotebookSleepClock midnight = new NotebookSleepClock(LocalDateTime.of(2027, 1, 1, 0, 0), Locale.US, false);
        assert midnight.time.equals("12:00") && midnight.period.equals("AM") && midnight.today == 1;
        assert midnight.hourDegrees == 0 && midnight.minuteDegrees == 0;
        NotebookSleepClock.Month spring = new NotebookSleepClock.Month(LocalDate.of(2026, 2, 17), Locale.US);
        assert spring.lunarDate.equals("丙午 正月初一") && spring.lunarDays[16].equals("正月");
        assert spring.occasions[15].equals("除夕") && spring.occasions[16].equals("春节");
        assert spring.chalkNumbers && spring.numbers[27].equals("28");
        NotebookSleepClock.Month march = new NotebookSleepClock.Month(LocalDate.of(2026, 3, 20), Locale.CHINA);
        assert march.occasions[19].equals("龙抬头 春分") && march.lunarDays[19].equals("初二");
        NotebookSleepClock.Month leap = new NotebookSleepClock.Month(LocalDate.of(2025, 7, 25), Locale.US);
        assert leap.lunarDays[24].equals("闰六月");
        NotebookSleepClock.Month past = new NotebookSleepClock.Month(LocalDate.of(1900, 12, 31), Locale.US);
        assert past.lunarDate.isEmpty() && past.occasions[30].isEmpty() && past.lunarDays[30].isEmpty();
        for (Locale locale : new Locale[]{Locale.US, Locale.UK, Locale.CHINA}) {
            for (int i = 0; i < 12 * 28; i++) {
                YearMonth month = YearMonth.of(2024, 1).plusMonths(i);
                LocalDate last = month.atEndOfMonth();
                NotebookSleepClock end = new NotebookSleepClock(last.atStartOfDay(), locale, true);
                assert end.days == month.lengthOfMonth() && end.today == end.days;
                assert end.rows() >= 4 && end.rows() <= 6;
                assert (end.firstCell + end.days - 1) % 7 == last.get(WeekFields.of(locale).dayOfWeek()) - 1;
                assert end.time.equals("00:00") && end.period.isEmpty();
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
