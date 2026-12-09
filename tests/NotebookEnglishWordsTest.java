package org.eink.inkprobe.notebook;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

public final class NotebookEnglishWordsTest {
    public static void main(String[] args) throws Exception {
        NotebookEnglishWords words;
        try (InputStream asset = Files.newInputStream(Paths.get("app/src/main/assets", NotebookEnglishWords.ASSET))) {
            words = new NotebookEnglishWords(asset);
        }
        assert words.complete("q").isEmpty();
        assert words.complete("ZZZXXX").isEmpty();
        assert words.complete("quantu").get(0).equals("quantum");
        assert words.complete("Quantu").get(0).equals("Quantum");
        assert words.complete("QUANTU").get(0).equals("QUANTUM");
        List<String> suggestions = words.complete("thi");
        assert suggestions.size() == 5;
        assert suggestions.get(0).equals("this");
        assert suggestions.stream().allMatch(word -> word.startsWith("thi") && word.length() > 3);
        assert NotebookEnglishWords.prefix("say 'Quantu", ".").equals("Quantu");
        assert NotebookEnglishWords.prefix("hello don'", "").equals("don'");
        assert NotebookEnglishWords.prefix("你好sig", "").equals("sig");
        assert NotebookEnglishWords.prefix("hello sig", "'").equals("sig");
        assert NotebookEnglishWords.prefix("hello sig", "nal").isEmpty();
        assert NotebookEnglishWords.prefix("hello sig", "'s").isEmpty();
        assert NotebookEnglishWords.prefix("variable_sig", "").isEmpty();
        assert NotebookEnglishWords.prefix("n", null).isEmpty();
        System.out.println("PASS English frequency ranking, capitalization and safe caret boundaries");
    }
}
