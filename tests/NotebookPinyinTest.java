package org.eink.inkprobe.notebook;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

public final class NotebookPinyinTest {
    public static void main(String[] args) throws Exception {
        NotebookPinyin pinyin;
        try (InputStream input = Files.newInputStream(Paths.get("app/src/main/assets", NotebookPinyin.ASSET))) {
            pinyin = new NotebookPinyin(input);
        }
        first(pinyin, "nihao", "你好", 5);
        first(pinyin, "zhongwen", "中文", 8);
        first(pinyin, "xi'an", "西安", 5);
        first(pinyin, "ni'hao", "你好", 6);
        first(pinyin, "niha", "你好", 4);
        first(pinyin, "nihaoma", "你好吗", 7);
        first(pinyin, "nihaozzz", "你好", 5);
        first(pinyin, "ni'hao'zzz", "你好", 7);
        assert pinyin.candidates("").isEmpty();
        assert pinyin.candidates("zzzzzz").isEmpty();
        assert pinyin.candidates("xi'an").stream().noneMatch(candidate -> candidate.word.equals("先"));
        List<NotebookPinyin.Candidate> homophones = pinyin.candidates("shi");
        assert homophones.stream().map(candidate -> candidate.word).distinct().count() == homophones.size();
        assert homophones.size() <= 36;
        System.out.println("PASS Pinyin phrases, incomplete spellings, explicit boundaries, and candidate ranking");
    }

    private static void first(NotebookPinyin pinyin, String typed, String expected, int consumed) {
        List<NotebookPinyin.Candidate> candidates = pinyin.candidates(typed);
        assert !candidates.isEmpty() : typed;
        NotebookPinyin.Candidate first = candidates.get(0);
        assert first.word.equals(expected) && first.consumed == consumed : typed + " produced " + first.word + " / " + first.consumed;
    }
}
