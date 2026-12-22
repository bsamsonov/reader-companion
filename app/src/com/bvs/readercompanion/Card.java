package com.bvs.readercompanion;

/** One card; fields as in the owner's other deck. Plain text, no HTML. */
final class Card {
    final String word, ipa, translation, example, source;
    /** The language of the translation. */
    final String lang;

    Card(String word, String ipa, String translation, String example, String source, String lang) {
        this.word = word;
        this.ipa = ipa;
        this.translation = translation;
        this.example = example;
        this.source = source;
        this.lang = lang;
    }
}
