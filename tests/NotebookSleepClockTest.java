package org.eink.inkprobe.notebook;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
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
        checkSleepUpdates();
        checkUninterruptedSleep();
        System.out.println("Sleep clock passed alarm, rollover, late delivery, calendar, 12/24 hour and rotation checks.");
    }

    private static void checkUninterruptedSleep() {
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        LocalDate date = LocalDate.of(2026, 12, 31);
        long lock = date.atTime(12, 21, 56).atZone(zone).toInstant().toEpochMilli();
        class Screen {
            NotebookSleepClock clock;
            long alarm;
            int frames;
            void draw(long now) {
                assert alarm > now : "Next minute must already be armed when painting";
                NotebookSleepClock next = NotebookSleepClock.at(now, zone, Locale.US, true, clock);
                assert next != clock;
                clock = next;
                frames++;
            }
            void schedule(long at) {
                assert alarm == 0 : "Two outstanding alarms";
                alarm = at;
            }
        }
        Screen screen = new Screen();
        NotebookSleepTicker ticker = new NotebookSleepTicker(screen::draw, screen::schedule, () -> screen.alarm = 0);
        ticker.refresh(lock, false);
        assert screen.clock.time.equals("12:21");
        // The only input after lock is the previously armed one-shot alarm.
        // Keep going through midnight and the next month without a system time tick.
        for (int minute = 1; minute <= 24 * 60; minute++) {
            long delivered = screen.alarm;
            assert delivered == lock + minute * 60000L - 56000L + 250;
            screen.alarm = 0;
            ticker.refresh(delivered, true);
            if (minute == 1) assert screen.clock.time.equals("12:22");
            if (minute == 2) assert screen.clock.time.equals("12:23");
            assert screen.clock.date.equals(date.atTime(12, 21).plusMinutes(minute).toLocalDate());
        }
        assert screen.frames == 1441 && screen.clock.time.equals("12:21");
        ticker.stop();
        assert screen.alarm == 0;
    }

    private static void checkSleepUpdates() {
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        long midnight = LocalDate.of(2026, 2, 17).atStartOfDay(zone).toInstant().toEpochMilli();
        class Display {
            NotebookSleepClock clock;
            int frames, alarms, cancels;
            long pending;

            void draw(long now) {
                NotebookSleepClock next = NotebookSleepClock.at(now, zone, Locale.US, true, clock);
                if (next != clock) frames++;
                clock = next;
            }
            void set(long at) { pending = at; alarms++; }
            void cancel() { pending = 0; cancels++; }
        }
        Display screen = new Display();
        NotebookSleepTicker ticker = new NotebookSleepTicker(screen::draw, screen::set, screen::cancel);
        ticker.refresh(midnight - 75000, false);
        assert screen.pending == midnight - 60000 + 250 && screen.clock.time.equals("23:58");
        assert screen.clock.month.occasions[15].equals("除夕");
        NotebookSleepClock.Month before = screen.clock.month;
        // A slightly early alarm should still see the new minute. There are no
        // system ticks or other callbacks here to correct a stale reading.
        ticker.refresh(screen.pending - 3, true);
        assert screen.clock.time.equals("23:59") && screen.clock.month == before;
        assert screen.pending == midnight + 250 && screen.frames == 2;
        ticker.refresh(screen.pending - 1, true);
        assert screen.clock.time.equals("00:00") && screen.clock.today == 17;
        assert screen.clock.hourDegrees == 0 && screen.clock.minuteDegrees == 0;
        assert screen.clock.month.lunarDate.equals("丙午 正月初一");
        assert screen.clock.month.occasions[screen.clock.today - 1].equals("春节");
        assert screen.pending == midnight + 60000 + 250;
        ticker.refresh(midnight + 300, false);
        assert screen.frames == 3 && screen.alarms == 3;

        ticker.refresh(midnight + 9 * 60000 + 3210, true);
        assert screen.clock.time.equals("00:09") && screen.clock.minuteDegrees == 54;
        assert screen.pending == midnight + 10 * 60000 + 250 && screen.frames == 4;
        // Changing the wall clock backwards must replace the later alarm.
        ticker.refresh(midnight - 1, false);
        assert screen.pending == midnight + 250 && screen.clock.time.equals("23:59");
        ticker.refresh(midnight - 1, true);
        assert screen.pending == midnight + 250 && screen.alarms == 6 && screen.frames == 5;
        ticker.stop();
        ticker.stop();
        ticker.refresh(midnight, true);
        assert screen.cancels == 1 && screen.pending == 0 && screen.frames == 5 && screen.alarms == 6;

        long newYear = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli();
        NotebookSleepClock east = NotebookSleepClock.at(newYear, zone, Locale.US, true, screen.clock);
        NotebookSleepClock west = NotebookSleepClock.at(newYear, ZoneId.of("UTC"), Locale.US, true, east);
        assert east.today == 1 && east.month.occasions[0].equals("元旦");
        assert west.today == 31 && west.time.equals("16:00") && west.date.getYear() == 2026;
        assert NotebookSleepClock.at(newYear, zone, Locale.US, false, east).time.equals("12:00");
    }
}
