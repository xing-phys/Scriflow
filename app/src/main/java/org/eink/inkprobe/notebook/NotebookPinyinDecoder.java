package org.eink.inkprobe.notebook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Joins dictionary words across a composition and matches abbreviated syllables. */
final class NotebookPinyinDecoder {
    private static final int WORDS_PER_SPELLING = 4, PATHS_PER_OFFSET = 6;
    private static final double INITIAL_PENALTY = 1.1, AMBIGUOUS_CHARACTER_PENALTY = 4.0;

    private static final class Syllable {
        final String spelling;
        final int initialLength, depth;
        Map<Character, List<Syllable>> children;
        List<Word> words;

        Syllable(String spelling, int depth) {
            this.spelling = spelling;
            this.depth = depth;
            this.initialLength = spelling.startsWith("zh") || spelling.startsWith("ch") || spelling.startsWith("sh") ? 2 : 1;
        }

        Syllable child(String spelling) {
            if (children == null) children = new HashMap<>();
            List<Syllable> choices = children.computeIfAbsent(spelling.charAt(0), key -> new ArrayList<>());
            for (Syllable existing : choices) if (existing.spelling.equals(spelling)) return existing;
            Syllable added = new Syllable(spelling, depth + 1);
            choices.add(added);
            return added;
        }
    }

    private static final class Word {
        final String text;
        final double weight;

        Word(String text, double weight) {
            this.text = text;
            this.weight = weight;
        }
    }

    private static final class Path {
        final String text;
        final double weight;
        final boolean recognized;

        Path(String text, double weight, boolean recognized) {
            this.text = text;
            this.weight = weight;
            this.recognized = recognized;
        }
    }

    private final Syllable root = new Syllable("", 0);
    private final double totalWeight;

    NotebookPinyinDecoder(long totalFrequency) {
        totalWeight = Math.log(Math.max(1, totalFrequency));
    }

    // Entries with identical spellings arrive in descending frequency order.
    void add(String spelling, String word, int frequency) {
        Syllable node = root;
        for (String syllable : spelling.split("'")) node = node.child(syllable);
        if (node.words == null) node.words = new ArrayList<>();
        if (node.words.size() < WORDS_PER_SPELLING)
            node.words.add(new Word(word, Math.log(Math.max(1, frequency)) - totalWeight));
    }

    List<NotebookPinyin.Candidate> decode(String input, boolean allowInitials) {
        List<List<Path>> paths = new ArrayList<>(Collections.nCopies(input.length() + 1, Collections.emptyList()));
        paths.set(input.length(), Collections.singletonList(new Path("", 0, false)));
        for (int start = input.length() - 1; start >= 0; start--) {
            if (input.charAt(start) == '\'') continue;
            List<Path> best = new ArrayList<>();
            search(root, input, start, allowInitials, 0, paths, best);
            paths.set(start, best);
        }
        List<NotebookPinyin.Candidate> result = new ArrayList<>();
        for (Path path : paths.get(0)) {
            if (path.recognized) result.add(new NotebookPinyin.Candidate(path.text, input.length()));
        }
        return result;
    }

    private void search(Syllable node, String input, int offset, boolean allowInitials, int abbreviated,
            List<List<Path>> paths, List<Path> best) {
        if (offset < input.length() && input.charAt(offset) == '\'') offset++;
        if (node.words != null && !paths.get(offset).isEmpty()) {
            boolean ambiguousCharacter = node.depth == 1 && abbreviated != 0;
            double penalty = INITIAL_PENALTY * abbreviated + (ambiguousCharacter ? AMBIGUOUS_CHARACTER_PENALTY : 0.0);
            for (Word word : node.words) {
                for (Path suffix : paths.get(offset)) {
                    double weight = word.weight + suffix.weight - penalty;
                    if (best.size() < PATHS_PER_OFFSET || weight > best.get(best.size() - 1).weight)
                        keep(best, new Path(word.text + suffix.text, weight, !ambiguousCharacter || suffix.recognized));
                }
            }
        }
        if (node.children == null || offset == input.length()) return;
        List<Syllable> children = node.children.get(input.charAt(offset));
        if (children == null) return;
        for (Syllable child : children) {
            int length = child.spelling.length();
            if (input.startsWith(child.spelling, offset))
                search(child, input, offset + length, allowInitials, abbreviated, paths, best);
            if (allowInitials && length > 1)
                search(child, input, offset + 1, true, abbreviated + 1, paths, best);
            if (allowInitials && child.initialLength == 2 && length > 2
                    && input.regionMatches(offset, child.spelling, 0, 2))
                search(child, input, offset + 2, true, abbreviated + 1, paths, best);
        }
    }

    private static void keep(List<Path> best, Path choice) {
        for (int i = 0; i < best.size(); i++) {
            Path existing = best.get(i);
            if (!existing.text.equals(choice.text)) continue;
            if (existing.weight >= choice.weight) return;
            best.remove(i);
            break;
        }
        int at = 0;
        while (at < best.size() && choice.weight <= best.get(at).weight) at++;
        best.add(at, choice);
        if (best.size() > PATHS_PER_OFFSET) best.remove(PATHS_PER_OFFSET);
    }
}
