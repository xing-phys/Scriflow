package org.eink.inkprobe.notebook;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** Offline, frequency-ranked lookup with optional explicit syllable boundaries. */
final class NotebookPinyin {
    static final String ASSET = "pinyin-dictionary.dat";
    static final int MAX_INPUT = 64;
    private static final int MAX_CANDIDATES = 36, MAX_COMPLETIONS = 6;
    private static final int HISTORY_SIZE = 256;

    static String remember(String history, String spelling, String word) {
        String updated = spelling + "\t" + word + "\n" + history;
        int end = -1;
        for (int i = 0; i < HISTORY_SIZE; i++) {
            end = updated.indexOf('\n', end + 1);
            if (end < 0) return updated;
        }
        return updated.substring(0, end + 1);
    }

    static List<Candidate> personalize(List<Candidate> candidates, String input, String history) {
        if (history.isEmpty() || candidates.size() < 2) return candidates;
        Map<String, Integer> scores = new HashMap<>();
        String[] selections = history.split("\n");
        for (int i = 0; i < selections.length; i++) {
            // The newest choice breaks frequency ties.
            scores.putIfAbsent(selections[i], HISTORY_SIZE - i);
            scores.merge(selections[i], HISTORY_SIZE, Integer::sum);
        }
        List<Candidate> ranked = new ArrayList<>(candidates);
        ranked.sort(Comparator.<Candidate>comparingInt(candidate -> candidate.consumed == input.length()
            ? scores.getOrDefault(input + "\t" + candidate.word, 0) : 0).reversed());
        return ranked;
    }
    private static final Comparator<Entry> COMPLETION_ORDER = Comparator
        .comparingInt((Entry entry) -> entry.letters.length())
        .thenComparing(Comparator.comparingInt((Entry entry) -> entry.frequency).reversed())
        .thenComparing(entry -> entry.word);

    static final class Candidate {
        final String word;
        final int consumed;

        Candidate(String word, int consumed) {
            this.word = word;
            this.consumed = consumed;
        }
    }

    private static final class Entry {
        final String word, spelling, letters;
        final int frequency;

        Entry(String spelling, int frequency, String word) {
            this.spelling = spelling;
            this.letters = spelling.replace("'", "");
            this.frequency = frequency;
            this.word = word;
        }

        boolean fits(String input, int length) {
            int spelled = 0;
            for (int i = 0; i < length; i++) {
                if (input.charAt(i) == '\'') {
                    if (spelled == spelling.length()) return i == length - 1;
                    if (spelling.charAt(spelled++) != '\'') return false;
                } else {
                    if (spelling.charAt(spelled) == '\'') spelled++;
                    spelled++;
                }
            }
            return true;
        }
    }

    private final Entry[] entries;
    private final NotebookPinyinDecoder decoder;

    NotebookPinyin(InputStream compressed) throws IOException {
        List<Entry> words = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(compressed), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                int first = line.indexOf('\t'), second = line.indexOf('\t', first + 1);
                words.add(new Entry(line.substring(0, first), Integer.parseInt(line.substring(first + 1, second)),
                    line.substring(second + 1)));
            }
        }
        entries = words.toArray(new Entry[0]);
        long totalFrequency = 0;
        for (Entry entry : entries) totalFrequency += entry.frequency;
        decoder = new NotebookPinyinDecoder(totalFrequency);
        for (Entry entry : entries) decoder.add(entry.spelling, entry.word, entry.frequency);
    }

    List<Candidate> candidates(String input) {
        String letters = input.replace("'", "");
        if (letters.isEmpty() || input.length() > MAX_INPUT) return Collections.emptyList();

        List<Candidate> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        addExact(letters, input, input.length(), result, seen);
        boolean exact = !result.isEmpty();
        if (result.size() < MAX_CANDIDATES) addCompletions(letters, input, result, seen);
        if (!exact && letters.length() > 1 && result.size() < MAX_CANDIDATES) {
            List<Candidate> whole = decoder.decode(input, false);
            if (whole.isEmpty()) whole = decoder.decode(input, true);
            for (Candidate candidate : whole) {
                if (result.size() >= MAX_CANDIDATES) break;
                if (seen.add(candidate.word)) result.add(candidate);
            }
        }

        // For a phrase outside the dictionary, let the user pick its longest
        // recognized prefix and leave the remaining syllables in the keyboard.
        for (int end = input.length() - 1; end > 0 && result.size() < MAX_CANDIDATES; end--) {
            String prefix = input.substring(0, end).replace("'", "");
            if (prefix.isEmpty() || prefix.equals(letters)) continue;
            int count = result.size();
            addExact(prefix, input, end, result, seen);
            if (result.size() > count) break;
        }
        return result;
    }

    private void addExact(String letters, String input, int consumed, List<Candidate> result, Set<String> seen) {
        for (int i = lowerBound(letters); i < entries.length && result.size() < MAX_CANDIDATES; i++) {
            Entry entry = entries[i];
            if (!entry.letters.equals(letters)) break;
            if (entry.fits(input, consumed) && seen.add(entry.word)) result.add(new Candidate(entry.word, consumed));
        }
    }

    private void addCompletions(String letters, String input, List<Candidate> result, Set<String> seen) {
        int limit = Math.min(MAX_COMPLETIONS, MAX_CANDIDATES - result.size());
        PriorityQueue<Entry> best = new PriorityQueue<>(limit, COMPLETION_ORDER.reversed());
        for (int i = lowerBound(letters); i < entries.length; i++) {
            Entry entry = entries[i];
            if (!entry.letters.startsWith(letters)) break;
            if (entry.letters.equals(letters) || seen.contains(entry.word) || !entry.fits(input, input.length())) continue;
            if (best.size() < limit) best.add(entry);
            else if (COMPLETION_ORDER.compare(entry, best.peek()) < 0) {
                best.poll();
                best.add(entry);
            }
        }
        List<Entry> sorted = new ArrayList<>(best);
        sorted.sort(COMPLETION_ORDER);
        for (Entry entry : sorted)
            if (seen.add(entry.word)) result.add(new Candidate(entry.word, input.length()));
    }

    private int lowerBound(String letters) {
        int start = 0, end = entries.length;
        while (start < end) {
            int middle = (start + end) >>> 1;
            if (entries[middle].letters.compareTo(letters) < 0) start = middle + 1;
            else end = middle;
        }
        return start;
    }
}
