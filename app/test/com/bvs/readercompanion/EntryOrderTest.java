package com.bvs.readercompanion;

import com.bvs.readercompanion.WordDict.Entry;
import com.bvs.readercompanion.WordDict.Sense;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class EntryOrderTest {
    public static void main(String[] args) throws IOException {
        Path tsv = Files.createTempFile("entry-order-test", ".tsv");
        try {
            Files.writeString(tsv, """
                    a dream	a dream			мечта
                    a phantom	a phantom			призрак
                    dream	dream	noun		сон
                    dream	dream	verb		мечтать
                    find	find	verb		находить
                    fly	fly	noun		муха
                    fly	fly	verb		летать
                    found	found	verb		основывать
                    give up	give up	verb		бросить
                    i	I	pronoun		я
                    i	i	noun		ай
                    may	May	proper_noun		май
                    may	May	proper_noun		Майя
                    may	may	verb		мочь
                    may	may	noun		боярышник
                    official	official	adjective		официальный
                    official	official	noun		должностное лицо
                    polish	Polish	adjective		польский
                    polish	polish	verb		полировать
                    sally	Sally			Салли
                    sally	sally	noun		вылазка
                    the officials	the officials			бюрократия
                    train	train	noun		поезд
                    train of thought	train of thought	noun		ход мыслей
                    ulster	Ulster	proper_noun		Ольстер
                    us	us	pronoun		нам
                    us	US	proper_noun		США
                    """);
            WordDict dict = new WordDict(tsv.toFile());
            expect(dict, "As in a dream.", "dream", "dream", "сон", "a dream");
            expect(dict, "Among the officials.", "officials", "official", "должностное лицо", "the officials");
            expect(dict, "You may go.", "may", "may", "мочь", "May");
            expect(dict, "We met in May.", "May", "May", "май", "may");
            expect(dict, "May I?", "May", "may", "мочь", "May");
            expect(dict, "He stopped. May I?", "May", "may", "мочь", "May");
            expect(dict, "He asked, “May I?”", "May", "may", "мочь", "May");
            expect(dict, "(May I?)", "May", "may", "мочь", "May");
            expect(dict, "— May I?", "May", "may", "мочь", "May");
            expect(dict, "WE MAY GO", "MAY", "may", "мочь", "May");
            expect(dict, "He flew to the US.", "US", "US", "США", "us");
            expect(dict, "GIVE US TIME", "US", "us", "нам", "US");
            expect(dict, "He shouted, “GIVE US TIME!”", "US", "us", "нам", "US");
            expect(dict, "“GIVE US,” he shouted.", "US", "us", "нам", "US");
            expect(dict, "The US, I said.", "US", "US", "США", "us");
            expect(dict, "They visited the US, UK and France.", "US", "US", "США", "us");
            expect(dict, "The post-WWII US economy grew.", "US", "US", "США", "us");
            expect(dict, "“IT’S US,” he shouted.", "US", "us", "нам", "US");
            expect(dict, "He gave us time.", "us", "us", "нам", "US");
            expect(dict, "Mr. May arrived.", "May", "May", "май", "may");
            expect(dict, "A sally.", "sally", "sally", "вылазка", "Sally");
            expect(dict, "I met Sally.", "Sally", "Sally", "Салли", "sally");
            expect(dict, "Polish workers arrived.", "Polish", "Polish", "польский", "polish");
            expect(dict, "I'm ready.", "I'm", "I", "я", "i");
            expect(dict, "I'M READY.", "I'M", "I", "я", "i");
            expect(dict, "He said I’ll go.", "I’ll", "I", "я", "i");
            expect(dict, "Sally forth!", "Sally", "sally", "вылазка", "Sally");
            expect(dict, "He said, \"May I?\"", "May", "may", "мочь", "May");
            expect(dict, "\"Hello,\" May said.", "May", "May", "май", "may");
            expect(dict, "\"Hello.\" May I?", "May", "may", "мочь", "May");
            expect(dict, "He wore an ulster.", "ulster", "Ulster", "Ольстер");
            expect(dict, "I saw a phantom.", "phantom", "a phantom", "призрак");
            expect(dict, "He gave up.", "gave", "give up", "бросить");
            expect(dict, "His train of thought.", "train", "train of thought", "ход мыслей", "train");
            expect(dict, "He found it.", "found", "find", "находить", "found");
            expect(dict, "He flew away.", "flew", "fly", "летать");
            stability();
        } finally {
            Files.deleteIfExists(tsv);
        }
        System.out.println("EntryOrderTest: OK");
    }

    private static void expect(WordDict dict, String text, String word, String first, String translation, String... rest)
            throws IOException {
        Words words = Words.at(text, text.indexOf(word));
        List<Entry> entries = new ArrayList<>();
        List<String> keys = new ArrayList<>(words.expressions());
        keys.add(words.word());
        for (String key : keys) for (Entry entry : dict.lookup(key)) {
            if (entries.stream().noneMatch(e -> e.headword.equals(entry.headword))) entries.add(entry);
        }
        List<Entry> original = List.copyOf(entries);
        EntryOrder.sort(words, entries);
        List<String> expected = new ArrayList<>(List.of(first));
        expected.addAll(List.of(rest));
        check(text, expected, entries.stream().map(e -> e.headword).toList());
        check(text, translation, entries.get(0).senses.get(0).translations);
        check(text, original.size(), entries.size());
        // Entries and their lists of senses must be the very same objects.
        if (!entries.containsAll(original)) throw new AssertionError("Lost entry in " + text);
    }

    private static void stability() {
        Sense ordinary = new Sense("noun", "", "");
        Sense name = new Sense("proper_noun", "", "");
        Entry a = new Entry("a cat", List.of(ordinary));
        Entry the = new Entry("the cat", List.of(ordinary));
        Entry phrase = new Entry("cat and dog", List.of(ordinary));
        Entry otherPhrase = new Entry("cat and mouse", List.of(ordinary));
        Entry capital = new Entry("Cat", List.of(name));
        Entry common = new Entry("cat", List.of(ordinary));
        Entry base = new Entry("cats", List.of(ordinary));
        List<Entry> entries = new ArrayList<>(List.of(a, phrase, capital, base, otherPhrase, the, common));
        EntryOrder.sort(Words.at("a cat", 2), entries);
        check("stable order", List.of(phrase, otherPhrase, base, common, capital, a, the), entries);
    }

    private static void check(String label, Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }
}
