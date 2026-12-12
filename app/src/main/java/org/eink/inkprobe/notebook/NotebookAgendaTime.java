package org.eink.inkprobe.notebook;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The time grammar shared by pen recognition and conversion to planner minutes. */
final class NotebookAgendaTime {
    private static final String CLOCK = "(2[0-3]|[01]?[0-9]):([0-5][0-9])(?:([AP])\\.?M\\.?)?";
    private static final Pattern TIME = Pattern.compile(CLOCK + "(?:-" + CLOCK + ")?");
    final int start;
    final Integer end;

    private NotebookAgendaTime(int start, Integer end) {
        this.start = start;
        this.end = end;
    }

    static boolean symbol(String value) {
        return normalize(value).codePoints().allMatch(c -> "0123456789:APM.-".indexOf(c) >= 0);
    }

    static boolean prefix(String value) {
        Matcher text = TIME.matcher(normalize(value));
        return text.matches() || text.hitEnd();
    }

    static NotebookAgendaTime fromCandidates(List<String> words) {
        for (String word : words) {
            Matcher text = TIME.matcher(normalize(word));
            if (!text.matches()) continue;
            // A trailing AM/PM can qualify the entire range, as in 1:30–2:00 PM.
            String startHalf = text.group(3), endHalf = text.group(6);
            if (startHalf == null && endHalf != null && isTwelveHour(text.group(1)) && isTwelveHour(text.group(4)))
                startHalf = endHalf;
            int start = minutes(text.group(1), text.group(2), startHalf);
            Integer end = text.group(4) == null ? null : minutes(text.group(4), text.group(5), endHalf);
            if (start < 0 || end != null && end <= start) return null;
            return new NotebookAgendaTime(start, end);
        }
        return null;
    }

    private static boolean isTwelveHour(String value) {
        int hour = Integer.parseInt(value);
        return hour >= 1 && hour <= 12;
    }

    private static int minutes(String hours, String minutes, String half) {
        int hour = Integer.parseInt(hours);
        if (half != null) {
            boolean pm = half.equals("P");
            if (hour >= 1 && hour <= 12) hour = hour % 12 + (pm ? 12 : 0);
            // Accept a redundant matching label on an unambiguous 24-hour time, such as 13:05 PM.
            else if (pm != (hour >= 12)) return -1;
        }
        return hour * 60 + Integer.parseInt(minutes);
    }

    private static String normalize(String value) {
        StringBuilder line = new StringBuilder(value.length());
        Normalizer.normalize(value, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).codePoints().forEach(c -> {
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) return;
            int digit = Character.digit(c, 10);
            if (digit >= 0) line.append(digit);
            else if ("‐‑‒–—−~一".indexOf(c) >= 0) line.append('-');
            else if (c == 'O') line.append('0');
            else if (c == 'I' || c == 'L' || c == '|') line.append('1');
            else if (c == ';') line.append(':');
            else line.appendCodePoint(c);
        });
        return line.toString();
    }
}
