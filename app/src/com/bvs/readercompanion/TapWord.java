package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.Words;

/** The word of the kit at a place in the text; the kit gives only the word which follows it. */
final class TapWord {
    private TapWord() {}

    /** The word at {@code offset} or right before it (a tap on the last half of a letter); null if none. */
    static Words at(String text, int offset) {
        for (int from = offset; from >= offset - 1; from--) {
            Words word = Words.next(text, from);
            if (word != null && word.start <= from) return word;
        }
        return null;
    }
}
