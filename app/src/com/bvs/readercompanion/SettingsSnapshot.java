package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.TargetLang;

import java.io.Serializable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

import static com.bvs.readercompanion.SettingsActivity.*;

final class SettingsSnapshot implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Map<String, Object> DEFAULTS = Map.of(NIGHT, false, OPEN_LAST, true,
            BRIGHTNESS, -1f, FONT_PX, DEFAULT_FONT_PX, TargetLang.PREF, TargetLang.BUILT_IN);
    private final HashMap<String, Object> values = new HashMap<>();
    /** Keys of the controls of the translation source, with their defaults. */
    private final HashMap<String, Object> extra;

    SettingsSnapshot(Map<String, ?> preferences) { this(preferences, Map.of()); }

    SettingsSnapshot(Map<String, ?> preferences, Map<String, ?> extraDefaults) {
        extra = new HashMap<>(extraDefaults);
        for (String key : keys(preferences)) values.put(key, preferences.get(key));
    }

    /**
     * A snapshot saved by a version without {@link #extra} is read with null there. What it did not know about was absent
     * then, so it gets the current defaults and no values.
     */
    private Object readResolve() {
        if (extra != null) return this;
        SettingsSnapshot current = new SettingsSnapshot(Map.of(), Translators.undoDefaults());
        current.values.putAll(values);
        return current;
    }

    /** The decks are found by their names: there is one for every language that has been used. */
    private Set<String> keys(Map<String, ?> preferences) {
        Set<String> keys = new HashSet<>(DEFAULTS.keySet());
        keys.addAll(extra.keySet());
        keys.add(FOLDER);
        for (String key : preferences.keySet()) if (TargetLang.isDeckKey(key)) keys.add(key);
        return keys;
    }

    private static String defaultDeckOf(String key) {
        String lang = key.equals(TargetLang.PREF_DECK) ? TargetLang.BUILT_IN : key.substring(TargetLang.PREF_DECK.length() + 1);
        return TargetLang.defaultDeck(AnkiNames.DECK, lang);
    }

    /** The dictionary of that language has been deleted since: there is nothing to go back to. */
    void forgetLanguage() { values.put(TargetLang.PREF, TargetLang.BUILT_IN); }

    String language() {
        Object lang = values.get(TargetLang.PREF);
        return lang == null ? TargetLang.BUILT_IN : (String) lang;
    }

    /** The theme chosen when the screen opened; null: none. {@link #differsFrom} takes that for day. */
    Boolean night() { return ThemeChoice.of(values); }

    private Set<String> keysWith(Map<String, ?> preferences) {
        Set<String> keys = keys(preferences);
        keys.addAll(values.keySet());
        return keys;
    }

    boolean differsFrom(Map<String, ?> preferences) {
        for (String key : keysWith(preferences)) {
            Object before = values.get(key);
            Object after = preferences.get(key);
            Object fallback = TargetLang.isDeckKey(key) ? defaultDeckOf(key) : DEFAULTS.getOrDefault(key, extra.get(key));
            if (!Objects.equals(before == null ? fallback : before, after == null ? fallback : after)) return true;
        }
        return false;
    }

    /** A null value means that the preference did not exist when the screen opened. */
    void restore(Map<String, ?> preferences, BiConsumer<String, Object> write) {
        for (String key : keysWith(preferences)) write.accept(key, values.get(key));
    }
}
