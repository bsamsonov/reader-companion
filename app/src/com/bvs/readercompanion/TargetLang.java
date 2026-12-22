package com.bvs.readercompanion;

import android.content.SharedPreferences;

import java.util.Locale;

/** What depends on the language of the translations. Russian is built in and keeps the names of the versions which had only it. */
final class TargetLang {
    static final String BUILT_IN = "ru", BUILT_IN_NAME = "Русский";
    static final String PREF = "dict_lang", PREF_DECK = "deck";
    private static final String DEFAULT_DECK = "English::Books", MODEL = "Reader Companion (English)";

    private TargetLang() {}

    static String deckKey(String lang) { return lang.equals(BUILT_IN) ? PREF_DECK : PREF_DECK + "_" + lang; }

    static boolean isDeckKey(String key) { return key.equals(PREF_DECK) || key.startsWith(PREF_DECK + "_"); }

    static String defaultDeckOf(String key) { return defaultDeck(key.equals(PREF_DECK) ? BUILT_IN : key.substring(PREF_DECK.length() + 1)); }

    /** Beside the Russian deck and not inside it: studying a deck in Anki brings the cards of the decks inside it too. */
    static String defaultDeck(String lang) {
        return lang.equals(BUILT_IN) ? DEFAULT_DECK : DEFAULT_DECK + " (" + english(lang) + ")";
    }

    static String deck(SharedPreferences settings, String lang) { return settings.getString(deckKey(lang), defaultDeck(lang)); }

    /** A note type of its own: Anki looks for duplicates within one, and a word may be learned in two languages. */
    static String model(String lang) {
        return lang.equals(BUILT_IN) ? MODEL : "Reader Companion (English-" + english(lang) + ")";
    }

    static String[] templates(String lang) {
        String code = lang.toUpperCase(Locale.ROOT);
        return new String[]{"EN -> " + code, code + " -> EN"};
    }

    /** "Ukrainian" for uk. */
    static String english(String lang) { return Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH); }
}
