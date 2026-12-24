package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.TargetLang;

import java.util.Arrays;

import static com.bvs.readercompanion.BooksTest.eq;

final class AnkiNamesTest {
    public static void main(String[] args) {
        // The names existing users have in Anki and in the settings, as the card configuration gives to the kit.
        eq("deck", TargetLang.deckKey("ru"));
        eq("English::Books", TargetLang.defaultDeck(AnkiNames.DECK, "ru"));
        eq("Reader Companion (English)", AnkiNames.model("ru"));
        eq("[EN -> RU, RU -> EN]", Arrays.toString(TargetLang.templates("ru")));

        eq("deck_uk", TargetLang.deckKey("uk"));
        eq("English::Books (Ukrainian)", TargetLang.defaultDeck(AnkiNames.DECK, "uk"));
        eq("Reader Companion (English-German)", AnkiNames.model("de"));
        eq("Reader Companion (English-Ukrainian)", AnkiNames.model("uk"));
        eq("[EN -> UK, UK -> EN]", Arrays.toString(TargetLang.templates("uk")));
        eq(true, TargetLang.isDeckKey("deck_pl") && TargetLang.isDeckKey("deck") && !TargetLang.isDeckKey("dict_lang"));

        eq("english books", AnkiNames.TAGS);
        System.out.println("AnkiNamesTest: OK");
    }
}
