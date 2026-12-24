package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.TargetLang;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.HashMap;
import java.util.Map;

import static com.bvs.readercompanion.BooksTest.eq;
import static com.bvs.readercompanion.SettingsActivity.*;
import static io.github.bsamsonov.listenreadkit.core.TargetLang.PREF_DECK;

final class SettingsSnapshotTest {
    public static void main(String[] args) throws Exception {
        Map<String, Object> defaults = Map.of(NIGHT, false, OPEN_LAST, true, BRIGHTNESS, -1f,
                PREF_DECK, "English::Books", FONT_PX, DEFAULT_FONT_PX, TargetLang.PREF, "ru", "deck_uk", "English::Books (Ukrainian)");
        Map<String, Object> changes = Map.of(NIGHT, true, OPEN_LAST, false, BRIGHTNESS, .73f,
                PREF_DECK, "Vocabulary", FONT_PX, 90, FOLDER, "content://books/tree/folder",
                TargetLang.PREF, "uk", "deck_uk", "Слова");

        Map<String, Object> settings = new HashMap<>();
        settings.put("unrelated", "before");
        SettingsSnapshot original = new SettingsSnapshot(settings);
        eq(false, original.differsFrom(defaults));
        for (var change : changes.entrySet()) {
            String key = change.getKey();
            settings.put(key, change.getValue());
            eq(true, original.differsFrom(settings));
            settings.remove(key);
            eq(false, original.differsFrom(settings));
        }

        settings.putAll(changes);
        SettingsSnapshot custom = roundTrip(new SettingsSnapshot(settings));
        settings.putAll(defaults);
        settings.remove(FOLDER);
        settings.put("unrelated", "after");
        eq(true, custom.differsFrom(settings));
        restore(custom, settings);
        eq(false, custom.differsFrom(settings));
        for (var change : changes.entrySet()) eq(change.getValue(), settings.get(change.getKey()));
        eq("after", settings.get("unrelated"));

        restore(original, settings);
        eq(Map.of("unrelated", "after"), settings);
        eq(false, original.differsFrom(settings));

        SettingsSnapshot deleted = new SettingsSnapshot(Map.of(TargetLang.PREF, "uk"));
        eq("uk", deleted.language());
        eq(true, deleted.differsFrom(Map.of(TargetLang.PREF, "ru")));
        deleted.forgetLanguage();
        eq("ru", deleted.language());
        eq(false, deleted.differsFrom(Map.of(TargetLang.PREF, "ru")));
        eq("ru", original.language());
        System.out.println("SettingsSnapshotTest: OK");
    }

    private static void restore(SettingsSnapshot snapshot, Map<String, Object> settings) {
        snapshot.restore(Map.copyOf(settings), (key, value) -> {
            if (value == null) settings.remove(key);
            else settings.put(key, value);
        });
    }

    private static SettingsSnapshot roundTrip(SettingsSnapshot snapshot) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(snapshot);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (SettingsSnapshot) in.readObject();
        }
    }
}
