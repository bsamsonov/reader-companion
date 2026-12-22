package com.bvs.readercompanion;

import java.util.Arrays;

final class TargetLangTest {
    public static void main(String[] args) {
        // The names existing users have in Anki and in the settings.
        eq("deck", TargetLang.deckKey("ru"));
        eq("English::Books", TargetLang.defaultDeck("ru"));
        eq("Reader Companion (English)", TargetLang.model("ru"));
        eq("[EN -> RU, RU -> EN]", Arrays.toString(TargetLang.templates("ru")));

        eq("deck_uk", TargetLang.deckKey("uk"));
        eq("English::Books (Ukrainian)", TargetLang.defaultDeck("uk"));
        eq("Reader Companion (English-German)", TargetLang.model("de"));
        eq("[EN -> UK, UK -> EN]", Arrays.toString(TargetLang.templates("uk")));
        eq(true, TargetLang.isDeckKey("deck_pl") && TargetLang.isDeckKey("deck") && !TargetLang.isDeckKey("dict_lang"));
        System.out.println("TargetLangTest: OK");
    }

    private static void eq(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
