package com.bvs.readercompanion;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

import static com.bvs.readercompanion.SettingsActivity.*;
import static com.bvs.readercompanion.WordCard.DEFAULT_DECK;
import static com.bvs.readercompanion.WordCard.PREF_DECK;

final class SettingsSnapshot implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Map<String, Object> DEFAULTS = Map.of(NIGHT, false, OPEN_LAST, true,
            BRIGHTNESS, -1f, PREF_DECK, DEFAULT_DECK, FONT_PX, DEFAULT_FONT_PX);
    private final HashMap<String, Object> values = new HashMap<>();

    SettingsSnapshot(Map<String, ?> preferences) {
        for (String key : DEFAULTS.keySet()) values.put(key, preferences.get(key));
        values.put(FOLDER, preferences.get(FOLDER));
    }

    boolean differsFrom(Map<String, ?> preferences) {
        if (!Objects.equals(values.get(FOLDER), preferences.get(FOLDER))) return true;
        for (var entry : DEFAULTS.entrySet()) {
            Object before = values.get(entry.getKey());
            Object after = preferences.get(entry.getKey());
            Object fallback = entry.getValue();
            if (!Objects.equals(before == null ? fallback : before, after == null ? fallback : after)) return true;
        }
        return false;
    }

    /** A null value means that the preference did not exist when the screen opened. */
    void restore(BiConsumer<String, Object> write) { values.forEach(write); }
}
