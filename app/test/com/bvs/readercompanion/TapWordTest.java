package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.Words;

import static com.bvs.readercompanion.BooksTest.eq;

final class TapWordTest {
    public static void main(String[] args) {
        String text = "Go, well-fed cat.";
        eq("Go", word(text, 0));
        eq("Go", word(text, 2));   // the last half of a letter
        eq(null, word(text, 3));
        eq("well-fed", word(text, 8));
        eq("cat", word(text, 16));
        eq(null, word(text, 17));
        eq(null, word(text, -1));
        eq(null, word("", 0));
        System.out.println("TapWordTest: OK");
    }

    private static String word(String text, int offset) {
        Words word = TapWord.at(text, offset);
        return word == null ? null : word.word();
    }
}
