package org.eink.inkprobe.notebook;

import java.time.LocalDate;

/** Chinese calendar annotations for a civil Gregorian date. All names are in simplified Chinese. */
final class NotebookDesktopLunarCalendar {
    static final class Day {
        final String yearName, lunarDate, dayLabel, festival, solarTerm;

        private Day(String yearName, String lunarDate, String dayLabel, String festival, String solarTerm) {
            this.yearName = yearName;
            this.lunarDate = lunarDate;
            this.dayLabel = dayLabel;
            this.festival = festival;
            this.solarTerm = solarTerm;
        }

        String fullDate() {
            return lunarDate.isEmpty() ? "" : yearName + " " + lunarDate;
        }

        String occasions() {
            return solarTerm.equals("清明") ? festival : joinNames(festival, solarTerm);
        }
    }

    private static final Day UNSUPPORTED = new Day("", "", "", "", "");
    private static final String STEMS = "甲乙丙丁戊己庚辛壬癸";
    private static final String BRANCHES = "子丑寅卯辰巳午未申酉戌亥";
    private static final String[] MONTHS = {
        "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月"
    };
    private static final String[] DAYS = {
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
    };
    private static final String[] TERMS = {
        "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨", "立夏", "小满", "芒种", "夏至",
        "小暑", "大暑", "立秋", "处暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"
    };

    static Day forDate(LocalDate date) {
        int year = date.getYear();
        if (year < NotebookDesktopLunarTable.FIRST_YEAR || year > NotebookDesktopLunarTable.LAST_YEAR)
            return UNSUPPORTED;
        int gregorianMonth = date.getMonthValue();
        int month = (gregorianMonth - 1) * 2;
        int monthDay = date.getDayOfMonth();
        String term = monthDay == NotebookDesktopLunarTable.termDay(year, month) ? TERMS[month]
            : monthDay == NotebookDesktopLunarTable.termDay(year, month + 1) ? TERMS[month + 1] : "";

        int yearOfNewYear = year;
        int lunarYear = NotebookDesktopLunarTable.lunarYear(year);
        int offset = date.getDayOfYear() - newYearDay(lunarYear);
        if (offset < 0) {
            yearOfNewYear--;
            lunarYear = NotebookDesktopLunarTable.lunarYear(yearOfNewYear);
            offset = date.getDayOfYear() + LocalDate.of(yearOfNewYear, 1, 1).lengthOfYear() - newYearDay(lunarYear);
        }
        int leapMonth = (lunarYear >>> 6) & 15;
        int longMonths = lunarYear >>> 10;
        int monthIndex = 0;
        int length = 29 + (longMonths & 1);
        while (offset >= length) {
            offset -= length;
            monthIndex++;
            length = 29 + ((longMonths >>> monthIndex) & 1);
        }
        boolean leap = leapMonth != 0 && monthIndex == leapMonth;
        int monthNumber = leapMonth != 0 && monthIndex >= leapMonth ? monthIndex : monthIndex + 1;
        int day = offset + 1;
        String monthName = (leap ? "闰" : "") + MONTHS[monthNumber - 1];
        String dayName = DAYS[offset];

        boolean lastDay = monthIndex == (leapMonth == 0 ? 11 : 12) && day == length;
        String festival = lastDay ? "除夕" : leap ? "" : lunarFestival(monthNumber, day);
        if (term.equals("清明")) festival = joinNames(festival, "清明节");
        festival = joinNames(festival, fixedFestival(gregorianMonth, monthDay));
        int cycle = Math.floorMod(yearOfNewYear - 1984, 60); // The lunar year beginning in 1984 was 甲子.
        String yearName = STEMS.substring(cycle % 10, cycle % 10 + 1) + BRANCHES.charAt(cycle % 12);
        return new Day(yearName, monthName + dayName, day == 1 ? monthName : dayName, festival, term);
    }

    private static int newYearDay(int encoded) { return encoded & 63; }

    private static String lunarFestival(int month, int day) {
        switch (month * 100 + day) {
            case 101: return "春节";
            case 115: return "元宵节";
            case 202: return "龙抬头";
            case 303: return "上巳节";
            case 505: return "端午节";
            case 707: return "七夕节";
            case 715: return "中元节";
            case 815: return "中秋节";
            case 909: return "重阳节";
            case 1015: return "下元节";
            case 1208: return "腊八节";
            default: return "";
        }
    }

    private static String fixedFestival(int month, int day) {
        if (day != 1) return "";
        switch (month) {
            case 1: return "元旦";
            case 5: return "劳动节";
            case 10: return "国庆节";
            default: return "";
        }
    }

    private static String joinNames(String first, String second) {
        if (first.isEmpty()) return second;
        return second.isEmpty() ? first : first + " " + second;
    }

    private NotebookDesktopLunarCalendar() { }
}
