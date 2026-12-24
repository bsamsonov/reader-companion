package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.core.TargetLang;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Base64;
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
        savedByOldVersion();
        System.out.println("SettingsSnapshotTest: OK");
    }

    /** Saved by 0.20.1, which had no controls of the translation source: the screen may be restored after an update. */
    private static final String SAVED_BY_0_20_1 =
            "rO0ABXNyAChjb20uYnZzLnJlYWRlcmNvbXBhbmlvbi5TZXR0aW5nc1NuYXBzaG90AAAAAAAAAAECAAFMAAZ2YWx1ZXN0ABNMamF2" +
            "YS91dGlsL0hhc2hNYXA7eHBzcgARamF2YS51dGlsLkhhc2hNYXAFB9rBwxZg0QMAAkYACmxvYWRGYWN0b3JJAAl0aHJlc2hvbGR4" +
            "cD9AAAAAAAAMdwgAAAAQAAAAB3QAB2ZvbnRfcHhzcgARamF2YS5sYW5nLkludGVnZXIS4qCk94GHOAIAAUkABXZhbHVleHIAEGph" +
            "dmEubGFuZy5OdW1iZXKGrJUdC5TgiwIAAHhwAAAAWnQACmJyaWdodG5lc3NzcgAPamF2YS5sYW5nLkZsb2F02u3Jots88OwCAAFG" +
            "AAV2YWx1ZXhxAH4ABz8AAAB0AAZmb2xkZXJ0ABtjb250ZW50Oi8vYm9va3MvdHJlZS9mb2xkZXJ0AAVuaWdodHNyABFqYXZhLmxh" +
            "bmcuQm9vbGVhbs0gcoDVnPruAgABWgAFdmFsdWV4cAF0AARkZWNrdAAKVm9jYWJ1bGFyeXQACWRpY3RfbGFuZ3B0AAlvcGVuX2xh" +
            "c3RweA==";

    private static void savedByOldVersion() throws Exception {
        SettingsSnapshot old;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(SAVED_BY_0_20_1)))) {
            old = (SettingsSnapshot) in.readObject();
        }
        Map<String, Object> saved = Map.of(NIGHT, true, FONT_PX, 90, BRIGHTNESS, .5f,
                FOLDER, "content://books/tree/folder", PREF_DECK, "Vocabulary");
        Map<String, Object> settings = new HashMap<>(saved);
        eq(false, old.differsFrom(settings));
        // The keys of the translation source depend on the build.
        for (String key : Translators.undoDefaults().keySet()) {
            settings.put(key, "changed");
            eq(true, old.differsFrom(settings));
            settings.remove(key);
            eq(false, old.differsFrom(settings));
        }
        for (String key : Translators.undoDefaults().keySet()) settings.put(key, "changed");
        settings.put(FONT_PX, 70);
        settings.remove(PREF_DECK);
        restore(old, settings);
        eq(saved, settings);
        eq(false, old.differsFrom(settings));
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
