package org.eink.inkprobe.notebook;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Narrow CTC prefix beam for the recognition model's frame probabilities. */
final class NotebookHandwritingCandidates {
    private static final int LIMIT = 6;
    private static final double FLOOR = Double.NEGATIVE_INFINITY;
    private static final Comparator<Path> ORDER = Comparator.comparingDouble(Path::weight).reversed()
        .thenComparing(path -> path.text);
    private static final Comparator<Path> CHINESE_ORDER =
        Comparator.comparingDouble(Path::chineseWeight).reversed().thenComparing(path -> path.text);

    private static final class Path {
        final String text;
        final int last;
        double blank = FLOOR, ink = FLOOR;

        Path(String text, int last) { this.text = text; this.last = last; }
        double weight() { return add(blank, ink); }

        double chineseWeight() {
            String trimmed = text.trim();
            // Prefer nearby Chinese readings of visually ambiguous shapes such as 一 or a dash.
            boolean chinese = !trimmed.isEmpty() && trimmed.codePoints()
                .allMatch(point -> Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN);
            return weight() + (chinese ? Math.log(2) : 0);
        }
    }

    static List<String> decode(FloatBuffer frames, int steps, List<String> alphabet, BooleanSupplier cancelled) {
        return decode(frames, steps, alphabet, cancelled, false);
    }

    static List<String> decode(FloatBuffer frames, int steps, List<String> alphabet, BooleanSupplier cancelled, boolean time) {
        int classes = alphabet.size();
        if (classes < 2 || steps < 1 || (long) steps * classes != frames.remaining())
            throw new IllegalArgumentException("Unexpected handwriting output");
        int[] strongest = new int[LIMIT];
        boolean[] allowed = new boolean[classes];
        for (int i = 1; i < classes; i++) allowed[i] = !time || NotebookAgendaTime.symbol(alphabet.get(i));
        Path empty = new Path("", 0);
        empty.blank = 0;
        List<Path> beam = new ArrayList<>();
        beam.add(empty);
        for (int frame = 0, start = frames.position(); frame < steps; frame++, start += classes) {
            if (cancelled.getAsBoolean()) return java.util.Collections.emptyList();
            for (int i = 0; i < LIMIT; i++) strongest[i] = 0;
            for (int symbol = 1; symbol < classes; symbol++) {
                if (!allowed[symbol]) continue;
                float probability = frames.get(start + symbol);
                if (!(probability > 0)) continue;
                for (int i = 0; i < LIMIT; i++) {
                    if (strongest[i] != 0 && frames.get(start + strongest[i]) >= probability) continue;
                    System.arraycopy(strongest, i, strongest, i + 1, LIMIT - i - 1);
                    strongest[i] = symbol;
                    break;
                }
            }
            Map<String, Path> next = new HashMap<>();
            double blank = log(frames.get(start));
            for (Path path : beam) {
                Path same = next.computeIfAbsent(path.text, text -> new Path(text, path.last));
                double weight = path.weight();
                same.blank = add(same.blank, weight + blank);
                // A repeated label only emits a second character after a blank.
                if (path.last != 0) same.ink = add(same.ink, path.ink + log(frames.get(start + path.last)));
                for (int symbol : strongest) {
                    if (symbol == 0) break;
                    double extension = symbol == path.last ? path.blank : weight;
                    if (extension == FLOOR) continue;
                    String text = path.text + alphabet.get(symbol);
                    if (time && !NotebookAgendaTime.prefix(text)) continue;
                    Path expanded = next.computeIfAbsent(text, value -> new Path(value, symbol));
                    expanded.ink = add(expanded.ink, extension + log(frames.get(start + symbol)));
                }
            }
            beam = new ArrayList<>(next.values());
            beam.sort(ORDER);
            if (beam.size() > LIMIT) beam.subList(LIMIT, beam.size()).clear();
        }
        double minimum = beam.get(0).weight() - 8;
        if (!time) beam.sort(CHINESE_ORDER);
        Set<String> result = new LinkedHashSet<>();
        for (Path path : beam) {
            String text = path.text.trim();
            if (!text.isEmpty() && path.weight() > FLOOR && path.weight() >= minimum) result.add(text);
        }
        return new ArrayList<>(result);
    }

    private static double log(float probability) { return probability > 0 ? Math.log(probability) : FLOOR; }

    private static double add(double a, double b) {
        if (a == FLOOR) return b;
        if (b == FLOOR) return a;
        return Math.max(a, b) + Math.log1p(Math.exp(-Math.abs(a - b)));
    }
}
