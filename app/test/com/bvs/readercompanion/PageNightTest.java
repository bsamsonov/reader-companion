package com.bvs.readercompanion;

import java.util.HashMap;
import java.util.Map;

import static com.bvs.readercompanion.BooksTest.eq;

final class PageNightTest {
    public static void main(String[] args) {
        eq(Map.of("page_night", true), migrated(Map.of("night", true)));
        eq(Map.of("page_night", false), migrated(Map.of("night", false)));
        // A restored backup brings the old key back: the later choice stays, the key goes.
        eq(Map.of("page_night", false), migrated(Map.of("night", true, "page_night", false)));
        eq(Map.of("page_night", true), migrated(Map.of("page_night", true)));
        eq(Map.of("deck", "d"), migrated(Map.of("deck", "d")));
        eq(Map.of(), migrated(Map.of("night", "yes")));
        eq("page_night", SettingsActivity.NIGHT);
        System.out.println("PageNightTest: OK");
    }

    private static Map<String, Object> migrated(Map<String, Object> preferences) {
        Map<String, Object> result = new HashMap<>(preferences);
        PageNight.migrate(preferences, (key, value) -> {
            if (value == null) result.remove(key);
            else result.put(key, value);
        });
        return result;
    }
}
