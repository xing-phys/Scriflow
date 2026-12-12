package org.eink.inkprobe.notebook;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class NotebookHandwritingCandidatesTest {
    private static final List<String> ALPHABET = Arrays.asList("", "人", "中", "文", " ");

    public static void main(String[] args) {
        assert decode(new int[]{2, 2, 0, 3, 3}).get(0).equals("中文");
        assert decode(new int[]{1, 1, 0, 1, 1}).get(0).equals("人人");
        assert decode(new int[]{1, 1, 1}).get(0).equals("人");
        assert decode(new int[]{0, 0, 0}).isEmpty();
        assert decode(new int[]{4, 0, 4}).isEmpty();
        List<String> alternatives = NotebookHandwritingCandidates.decode(
            FloatBuffer.wrap(new float[]{.01f, .01f, .49f, .47f, .02f}), 1, ALPHABET, () -> false);
        assert alternatives.get(0).equals("中") && alternatives.get(1).equals("文");
        List<String> horizontal = NotebookHandwritingCandidates.decode(FloatBuffer.wrap(new float[]{0, .4f, .6f}),
            1, Arrays.asList("", "一", "—"), () -> false);
        assert horizontal.equals(Arrays.asList("一", "—"));
        assert NotebookHandwritingCandidates.decode(FloatBuffer.wrap(new float[]{0, 1, 0, 0, 0}),
            1, ALPHABET, () -> true).isEmpty();
        try {
            NotebookHandwritingCandidates.decode(FloatBuffer.wrap(new float[3]), 1, ALPHABET, () -> false);
            throw new AssertionError("Mismatched output accepted");
        } catch (IllegalArgumentException expected) { }
        agendaTime();
        System.out.println("PASS Chinese handwriting decoding, repeated characters, alternatives and cancellation");
    }

    private static void agendaTime() {
        checkTime("11:50 AM - 13:05 PM", 710, 785);
        checkTime("０９：０５–１１：４２", 545, 702);
        checkTime("1:30 — 2:00 p.m.", 810, 840);
        checkTime("12:00 AM-12:00 PM", 0, 720);
        checkTime("7:45", 465, null);
        for (String invalid : Arrays.asList("", "11:5", "25:00", "11:61", "13:05 AM", "18:00-17:30", "10:00-") ) {
            assert NotebookAgendaTime.fromCandidates(Collections.singletonList(invalid)) == null : invalid;
        }
        assert NotebookAgendaTime.prefix("11:50 A");
        assert NotebookAgendaTime.prefix("11:50 AM - 13:0");
        assert !NotebookAgendaTime.prefix("29:00");
        List<String> alphabet = Arrays.asList("", "1", ":", "5", "0", "中");
        int[] symbols = {1, 0, 1, 2, 5, 4};
        FloatBuffer frames = FloatBuffer.allocate(symbols.length * alphabet.size());
        for (int i = 0; i < symbols.length; i++) {
            for (int s = 0; s < alphabet.size(); s++) {
                float probability = i == 4 ? (s == 5 ? .7f : s == 3 ? .3f : 0) : (symbols[i] == s ? 1 : 0);
                frames.put(probability);
            }
        }
        frames.flip();
        List<String> decoded = NotebookHandwritingCandidates.decode(frames, symbols.length, alphabet, () -> false, true);
        assert decoded.get(0).equals("11:50") : decoded;
    }

    private static void checkTime(String text, int start, Integer end) {
        NotebookAgendaTime result = NotebookAgendaTime.fromCandidates(Collections.singletonList(text));
        assert result != null && result.start == start && java.util.Objects.equals(result.end, end) : text;
    }

    private static List<String> decode(int[] symbols) {
        FloatBuffer frames = FloatBuffer.allocate(symbols.length * ALPHABET.size());
        for (int symbol : symbols) {
            for (int index = 0; index < ALPHABET.size(); index++) frames.put(index == symbol ? 1 : 0);
        }
        frames.flip();
        return NotebookHandwritingCandidates.decode(frames, symbols.length, ALPHABET, () -> false);
    }
}
