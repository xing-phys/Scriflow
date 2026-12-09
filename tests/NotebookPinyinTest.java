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
        first(pinyin, "nihaovvv", "你好", 5);
        first(pinyin, "ni'hao'vvv", "你好", 7);
        first(pinyin, "woxiangqubeijing", "我想去北京", 16);
        first(pinyin, "wo'xiang'qu'bei'jing", "我想去北京", 20);
        first(pinyin, "woxiangqubeijingwoxiangqubeijingwoxiangqubeijing", "我想去北京我想去北京我想去北京", 48);
        first(pinyin, "zhonggr", "中国人", 7);
        first(pinyin, "zhong'g'ren", "中国人", 11);
        assert pinyin.candidates("zg").stream().anyMatch(candidate -> candidate.word.equals("中国") && candidate.consumed == 2);
        assert pinyin.candidates("").isEmpty();
        assert pinyin.candidates("vvvvvv").isEmpty();
        assert pinyin.candidates("xi'an").stream().noneMatch(candidate -> candidate.word.equals("先"));
        List<NotebookPinyin.Candidate> homophones = pinyin.candidates("shi");
        assert homophones.stream().map(candidate -> candidate.word).distinct().count() == homophones.size();
        assert homophones.size() <= 36;
        String usual = homophones.get(1).word;
        String history = NotebookPinyin.remember("", "shi", usual);
        history = NotebookPinyin.remember(history, "shi", usual);
        history = NotebookPinyin.remember(history, "shi", homophones.get(0).word);
        assert NotebookPinyin.personalize(homophones, "shi", history).get(0).word.equals(usual);
        assert NotebookPinyin.personalize(pinyin.candidates("nihao"), "nihao", history).get(0).word.equals("你好");
        for (int i = 0; i < 300; i++) history = NotebookPinyin.remember(history, "nihao", "你好");
        assert history.split("\n").length == 256;
        assert !history.contains("shi\t");
        System.out.println("PASS Pinyin phrases, continuous sentences, mixed initials, explicit boundaries, and candidate ranking");
    }

    private static void first(NotebookPinyin pinyin, String typed, String expected, int consumed) {
        List<NotebookPinyin.Candidate> candidates = pinyin.candidates(typed);
        assert !candidates.isEmpty() : typed;
        NotebookPinyin.Candidate first = candidates.get(0);
        assert first.word.equals(expected) && first.consumed == consumed : typed + " produced " + first.word + " / " + first.consumed;
    }
}
