package org.eink.inkprobe.notebook;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/** Offline word completion for the ASCII word directly before the caret. */
final class NotebookEnglishWords {
    static final String ASSET = "english-dictionary.dat";
    static final int CONTEXT_LENGTH = 34;
    private static final int MAX_SUGGESTIONS = 5;
    private final String[] words;
    private final int[] ranks;

    NotebookEnglishWords(InputStream compressed) throws IOException {
        List<String> entries = new ArrayList<>();
        List<Integer> frequencies = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(compressed), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("#")) continue;
                int separator = line.indexOf('\t');
                entries.add(line.substring(0, separator));
                frequencies.add(Integer.parseInt(line.substring(separator + 1)));
            }
        }
        words = entries.toArray(new String[0]);
        ranks = new int[words.length];
        for (int i = 0; i < ranks.length; i++) ranks[i] = frequencies.get(i);
    }

    static String prefix(CharSequence before, CharSequence after) {
        if (before == null || after == null || continuesWord(after)) return "";
        int end = before.length(), start = end;
        while (start > 0 && wordCharacter(before.charAt(start - 1))) start--;
        if (start > 0 && identifierCharacter(before.charAt(start - 1))) return "";
        while (start < end && before.charAt(start) == '\'') start++;
        return end - start <= 32 ? before.subSequence(start, end).toString() : "";
    }

    private static boolean continuesWord(CharSequence after) {
        return after.length() > 0 && (identifierCharacter(after.charAt(0))
            || after.charAt(0) == '\'' && after.length() > 1 && letter(after.charAt(1)));
    }

    private static boolean identifierCharacter(char value) {
        return letter(value) || value >= '0' && value <= '9' || value == '_';
    }

    private static boolean wordCharacter(char value) { return letter(value) || value == '\''; }

    private static boolean letter(char value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z';
    }

    List<String> complete(String prefix) {
        if (prefix.length() < 2) return Collections.emptyList();
        String lower = prefix.toLowerCase(Locale.ROOT);
        int start = Arrays.binarySearch(words, lower);
        start = start < 0 ? -start - 1 : start + 1;
        int[] best = new int[MAX_SUGGESTIONS];
        Arrays.fill(best, -1);
        for (int i = start; i < words.length && words[i].startsWith(lower); i++) {
            for (int place = 0; place < best.length; place++) {
                if (best[place] != -1 && ranks[best[place]] < ranks[i]) continue;
                System.arraycopy(best, place, best, place + 1, best.length - place - 1);
                best[place] = i;
                break;
            }
        }
        boolean capitals = !prefix.equals(lower) && prefix.equals(prefix.toUpperCase(Locale.ROOT));
        List<String> result = new ArrayList<>();
        for (int index : best) {
            if (index < 0) break;
            String suffix = words[index].substring(prefix.length());
            result.add(prefix + (capitals ? suffix.toUpperCase(Locale.ROOT) : suffix));
        }
        return result;
    }
}
