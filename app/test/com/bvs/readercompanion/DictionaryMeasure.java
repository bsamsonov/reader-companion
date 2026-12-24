package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.WordDict;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Run with dict.tsv followed by UTF-8 word lists or texts. Output is TSV, one row per distinct word. */
final class DictionaryMeasure {
    // Match the corpus tokenizer used in the dictionary research.
    private static final Pattern WORD = Pattern.compile("[A-Za-z]+(?:['’][a-z]+)?");

    public static void main(String[] args) throws IOException {
        if (args.length < 2) throw new IllegalArgumentException("Usage: DictionaryMeasure dict.tsv words-or-text.txt ...");
        WordDict dict = new WordDict(Path.of(args[0]).toFile());
        Map<String, Integer> frequencies = new TreeMap<>();
        for (int i = 1; i < args.length; i++) {
            Matcher tokens = WORD.matcher(Files.readString(Path.of(args[i])));
            while (tokens.find()) frequencies.merge(tokens.group().toLowerCase(Locale.ROOT).replace('’', '\''), 1, Integer::sum);
        }
        System.out.println("word\tcount\tfound\theadwords_in_order");
        for (Map.Entry<String, Integer> word : frequencies.entrySet()) {
            List<WordDict.Entry> entries = dict.lookup(word.getKey());
            System.out.print(word.getKey() + "\t" + word.getValue() + "\t" + !entries.isEmpty());
            for (WordDict.Entry entry : entries) System.out.print("\t" + entry.headword);
            System.out.println();
        }
    }
}
