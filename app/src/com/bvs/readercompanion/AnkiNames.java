package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.TargetLang;

/** The names the readers of the app already have in Anki: the kit must go on using them. */
final class AnkiNames {
    static final String DECK = "English::Books", MODEL = "Reader Companion (English)", TAGS = "english books";

    private AnkiNames() {}

    /** The note type of a translation language: "Reader Companion (English-German)" for de. */
    static String model(String lang) {
        return TargetLang.isBuiltIn(lang) ? MODEL : "Reader Companion (English-" + TargetLang.english(lang) + ")";
    }
}
