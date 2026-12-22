package com.bvs.readercompanion;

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

    SettingsSnapshot(Map<String, ?> preferences) {
        for (String key : keys(preferences)) values.put(key, preferences.get(key));
    }

    /** The decks are found by their names: there is one for every language that has been used. */
    private static Set<String> keys(Map<String, ?> preferences) {
        Set<String> keys = new HashSet<>(DEFAULTS.keySet());
        keys.add(FOLDER);
        for (String key : preferences.keySet()) if (TargetLang.isDeckKey(key)) keys.add(key);
        return keys;
    }

    /** The dictionary of that language has been deleted since: there is nothing to go back to. */
    void forgetLanguage() { values.put(TargetLang.PREF, TargetLang.BUILT_IN); }

    String language() {
        Object lang = values.get(TargetLang.PREF);
        return lang == null ? TargetLang.BUILT_IN : (String) lang;
    }

    private Set<String> keysWith(Map<String, ?> preferences) {
        Set<String> keys = keys(preferences);
        keys.addAll(values.keySet());
        return keys;
    }

    boolean differsFrom(Map<String, ?> preferences) {
        for (String key : keysWith(preferences)) {
            Object before = values.get(key);
            Object after = preferences.get(key);
            Object fallback = TargetLang.isDeckKey(key) ? TargetLang.defaultDeckOf(key) : DEFAULTS.get(key);
            if (!Objects.equals(before == null ? fallback : before, after == null ? fallback : after)) return true;
        }
        return false;
    }

    /** A null value means that the preference did not exist when the screen opened. */
    void restore(Map<String, ?> preferences, BiConsumer<String, Object> write) {
        for (String key : keysWith(preferences)) write.accept(key, values.get(key));
    }
}
