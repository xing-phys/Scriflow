package org.eink.inkprobe.notebook;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.WeekFields;
import java.util.Locale;

public final class NotebookDeskClockTest {
    public static void main(String[] args) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 18, 22, 18, 59);
        NotebookDeskClock clock = new NotebookDeskClock(now, Locale.US, false);
        assert clock.time.equals("10:18") && clock.period.equals("PM") && clock.weekday.equals("Friday");
        assert clock.minuteDegrees == 108 && clock.hourDegrees == 309;
        assert clock.firstCell == 2 && clock.today == 18 && clock.rows() == 5;
        assert new NotebookDeskClock(now.plusSeconds(1), Locale.US, true).time.equals("22:19");
        NotebookDeskClock midnight = new NotebookDeskClock(LocalDateTime.of(2027, 1, 1, 0, 0), Locale.US, false);
        assert midnight.time.equals("12:00") && midnight.period.equals("AM") && midnight.today == 1;
        assert midnight.hourDegrees == 0 && midnight.minuteDegrees == 0;
        NotebookDeskClock.Month spring = new NotebookDeskClock.Month(LocalDate.of(2026, 2, 17), Locale.US);
        assert spring.lunarDate.equals("丙午 正月初一") && spring.lunarDays[16].equals("正月");
        assert spring.occasions[15].equals("除夕") && spring.occasions[16].equals("春节");
        assert spring.chalkNumbers && spring.numbers[27].equals("28");
        NotebookDeskClock.Month march = new NotebookDeskClock.Month(LocalDate.of(2026, 3, 20), Locale.CHINA);
        assert march.occasions[19].equals("龙抬头 春分") && march.lunarDays[19].equals("初二");
        NotebookDeskClock.Month leap = new NotebookDeskClock.Month(LocalDate.of(2025, 7, 25), Locale.US);
        assert leap.lunarDays[24].equals("闰六月");
        NotebookDeskClock.Month past = new NotebookDeskClock.Month(LocalDate.of(1900, 12, 31), Locale.US);
        assert past.lunarDate.isEmpty() && past.occasions[30].isEmpty() && past.lunarDays[30].isEmpty();
        for (Locale locale : new Locale[]{Locale.US, Locale.UK, Locale.CHINA}) {
            for (int i = 0; i < 12 * 28; i++) {
                YearMonth month = YearMonth.of(2024, 1).plusMonths(i);
                LocalDate last = month.atEndOfMonth();
                NotebookDeskClock end = new NotebookDeskClock(last.atStartOfDay(), locale, true);
                assert end.days == month.lengthOfMonth() && end.today == end.days;
                assert end.rows() >= 4 && end.rows() <= 6;
                assert (end.firstCell + end.days - 1) % 7 == last.get(WeekFields.of(locale).dayOfWeek()) - 1;
                assert end.time.equals("00:00") && end.period.isEmpty();
            }
        }
        checkMinutes();
        System.out.println("Desk Clock passed minute scheduling, midnight, clock changes, calendar and 12/24 hour checks.");
    }

    private static void checkMinutes() {
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        long midnight = LocalDate.of(2026, 2, 17).atStartOfDay(zone).toInstant().toEpochMilli();
        assert NotebookDeskClock.untilNextMinute(midnight - 1) == 1;
        assert NotebookDeskClock.untilNextMinute(midnight) == 60_000;
        assert NotebookDeskClock.untilNextMinute(midnight + 3_210) == 56_790;
        NotebookDeskClock eve = NotebookDeskClock.at(midnight - 1, zone, Locale.US, true, null);
        assert eve.time.equals("23:59") && eve.month.occasions[eve.today - 1].equals("除夕");
        NotebookDeskClock day = NotebookDeskClock.at(midnight, zone, Locale.US, true, eve);
        assert day.time.equals("00:00") && day.today == 17 && day.month != eve.month;
        assert day.month.lunarDate.equals("丙午 正月初一") && day.month.occasions[16].equals("春节");
        assert NotebookDeskClock.at(midnight + 59_999, zone, Locale.US, true, day) == day;

        // A delayed callback or resume jumps to the current time without replaying ticks.
        long late = midnight + 9 * 60_000 + 3_210;
        NotebookDeskClock next = NotebookDeskClock.at(late, zone, Locale.US, true, day);
        assert next.month == day.month && next.time.equals("00:09") && next.minuteDegrees == 54;
        assert late + NotebookDeskClock.untilNextMinute(late) == midnight + 10 * 60_000;
        assert NotebookDeskClock.at(midnight - 1, zone, Locale.US, true, next).time.equals("23:59");
        NotebookDeskClock west = NotebookDeskClock.at(midnight, ZoneId.of("UTC"), Locale.US, true, day);
        assert west.today == 16 && west.time.equals("16:00") && west.month != day.month;
        NotebookDeskClock twelve = NotebookDeskClock.at(midnight, zone, Locale.US, false, day);
        assert twelve.time.equals("12:00") && twelve.period.equals("AM");
        NotebookDeskClock noon = NotebookDeskClock.at(midnight + 12 * 60 * 60_000, zone, Locale.US, false, twelve);
        assert noon.time.equals("12:00") && noon.period.equals("PM") && noon.month == twelve.month;
        NotebookDeskClock british = NotebookDeskClock.at(midnight, zone, Locale.UK, true, day);
        assert british.firstCell == 6 && british.weekdays[0].equals("M");

        long now = midnight - 3_810;
        NotebookDeskClock previous = eve;
        for (int i = 0; i < 1440; i++) {
            now += NotebookDeskClock.untilNextMinute(now);
            assert now == midnight + i * 60_000L;
            NotebookDeskClock tick = NotebookDeskClock.at(now, zone, Locale.US, true, previous);
            assert tick != previous && tick.today == 17 && tick.minuteDegrees == 6 * (i % 60);
            if (i != 0) assert tick.month == previous.month;
            previous = tick;
        }
        assert previous.time.equals("23:59");
    }
}
