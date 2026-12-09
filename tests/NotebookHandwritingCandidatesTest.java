package org.eink.inkprobe.notebook;

import java.nio.FloatBuffer;
import java.util.Arrays;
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
        System.out.println("PASS Chinese handwriting decoding, repeated characters, alternatives and cancellation");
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
