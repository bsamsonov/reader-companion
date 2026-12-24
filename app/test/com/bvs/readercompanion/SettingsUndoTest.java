package com.bvs.readercompanion;

import java.util.HashMap;
import java.util.Map;

import static com.bvs.readercompanion.BooksTest.eq;

/** "Undo changes" and the controls of the translation source. */
final class SettingsUndoTest {
    public static void main(String[] args) {
        Map<String, Object> extra = Map.of("mymemory", true);
        Map<String, Object> settings = new HashMap<>();
        SettingsSnapshot original = new SettingsSnapshot(settings, extra);
        settings.put("mymemory", true);   // as the default
        eq(false, original.differsFrom(settings));
        settings.put("mymemory", false);
        eq(true, original.differsFrom(settings));
        restore(original, settings);
        eq(Map.of(), settings);

        settings.put("mymemory", false);
        SettingsSnapshot off = new SettingsSnapshot(settings, extra);
        settings.put("mymemory", true);
        eq(true, off.differsFrom(settings));
        restore(off, settings);
        eq(Map.of("mymemory", false), settings);
        System.out.println("SettingsUndoTest: OK");
    }

    private static void restore(SettingsSnapshot snapshot, Map<String, Object> settings) {
        snapshot.restore(Map.copyOf(settings), (key, value) -> {
            if (value == null) settings.remove(key);
            else settings.put(key, value);
        });
    }
}
