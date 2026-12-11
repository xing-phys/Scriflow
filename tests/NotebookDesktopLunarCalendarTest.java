package org.eink.inkprobe.notebook;

import java.time.LocalDate;
import java.time.Year;
import java.util.HashSet;
import java.util.Set;

/** Checks offline Chinese calendar annotations against published conversion dates. */
public final class NotebookDesktopLunarCalendarTest {
    private static int checks;

    public static void main(String[] args) {
        day("1901-01-01", "冬月十一", "元旦", "");
        day("2020-10-01", "八月十五", "中秋节 国庆节", "");
        day("2024-02-09", "腊月三十", "除夕", "");
        day("2025-07-25", "闰六月初一", "", "");
        day("2026-02-16", "腊月廿九", "除夕", "");
        day("2026-02-17", "正月初一", "春节", "");
        day("2026-03-03", "正月十五", "元宵节", "");
        day("2026-03-20", "二月初二", "龙抬头", "春分");
        day("2026-04-05", "二月十八", "清明节", "清明");
        day("2026-05-01", "三月十五", "劳动节", "");
        day("2026-06-19", "五月初五", "端午节", "");
        day("2026-08-19", "七月初七", "七夕节", "");
        day("2026-09-25", "八月十五", "中秋节", "");
        day("2026-10-18", "九月初九", "重阳节", "");
        day("2026-12-02", "十月廿四", "", "");
        day("2033-12-22", "闰冬月初一", "", "");
        day("2034-02-19", "正月初一", "春节", "");
        day("2100-12-31", "腊月初一", "", "");
        day("1900-12-31", "", "", "");
        day("2101-01-01", "", "", "");
        equal(data("2025-07-25").dayLabel, "闰六月", "Month start label");
        equal(data("2026-09-25").dayLabel, "十五", "Ordinary day label");
        equal(data("2026-04-05").occasions(), "清明节", "Display Qingming once");
        equal(data("2026-03-20").occasions(), "龙抬头 春分", "Keep distinct occasions");
        equal(data("1984-02-02").yearName, "甲子", "The cycle opens on Lunar New Year");
        equal(data("2025-07-25").yearName, "乙巳", "A leap month uses the same year");
        equal(data("2026-02-16").yearName, "乙巳", "New Year's Eve uses the previous lunar year");
        equal(data("2026-02-17").yearName, "丙午", "Lunar New Year advances the cycle");
        equal(data("2044-07-01").yearName, "甲子", "The cycle repeats after sixty years");
        equal(data("1900-12-31").yearName, "", "The year is empty outside table coverage");

        // Gregorian-Lunar Calendar Conversion Table of 2026, Hong Kong Observatory.
        String[] terms = {"小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨", "立夏", "小满", "芒种", "夏至",
            "小暑", "大暑", "立秋", "处暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"};
        int[] dates = {5, 20, 4, 18, 5, 20, 5, 20, 5, 21, 5, 21, 7, 23, 7, 23, 7, 23, 8, 23, 7, 22, 7, 22};
        for (int term = 0; term < terms.length; term++) {
            LocalDate date = LocalDate.of(2026, term / 2 + 1, dates[term]);
            equal(NotebookDesktopLunarCalendar.forDate(date).solarTerm, terms[term], date.toString());
        }

        // Every supported year should have all terms, a Lunar New Year, and no calendar gaps.
        for (int year = 1901; year <= 2100; year++) {
            Set<String> namedTerms = new HashSet<>();
            int springFestivals = 0;
            Year gregorianYear = Year.of(year);
            for (int date = 1; date <= gregorianYear.length(); date++) {
                NotebookDesktopLunarCalendar.Day day = NotebookDesktopLunarCalendar.forDate(gregorianYear.atDay(date));
                check(!day.lunarDate.isEmpty() && !day.dayLabel.isEmpty(), "Calendar gap in " + year);
                if (!day.solarTerm.isEmpty()) check(namedTerms.add(day.solarTerm), "Repeated term in " + year);
                if (day.festival.equals("春节")) springFestivals++;
            }
            check(namedTerms.size() == 24 && springFestivals == 1, "Incomplete year " + year);
        }
        System.out.println("NotebookDesktopLunarCalendar: " + checks + " assertions passed.");
    }

    private static NotebookDesktopLunarCalendar.Day data(String date) {
        return NotebookDesktopLunarCalendar.forDate(LocalDate.parse(date));
    }

    private static void day(String date, String lunarDate, String festival, String term) {
        NotebookDesktopLunarCalendar.Day day = data(date);
        equal(day.lunarDate, lunarDate, date + " lunar date");
        equal(day.festival, festival, date + " festival");
        equal(day.solarTerm, term, date + " solar term");
    }

    private static void equal(String actual, String expected, String label) {
        check(actual.equals(expected), label + " expected \"" + expected + "\" but got \"" + actual + "\"");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
