package com.bvs.readercompanion;

import java.util.HashMap;
import java.util.Map;

import static com.bvs.readercompanion.BooksTest.eq;

/** The theme of the whole app: the key, the menu and "Undo changes". */
final class ThemeChoiceTest {
    public static void main(String[] args) {
        eq("night", SettingsActivity.NIGHT);   // the key of the kit and of the earlier versions of the app
        eq(null, ThemeChoice.of(Map.of()));
        eq(true, ThemeChoice.of(Map.of("night", true)));
        eq(false, ThemeChoice.of(Map.of("night", false)));

        eq(false, ThemeChoice.toggled(true));
        eq(true, ThemeChoice.toggled(false));

        Map<String, Object> settings = new HashMap<>();
        SettingsSnapshot none = new SettingsSnapshot(settings);
        eq(null, none.night());
        eq(false, ThemeChoice.changed(none.night(), ThemeChoice.of(settings)));
        settings.put("night", false);
        eq(true, ThemeChoice.changed(none.night(), ThemeChoice.of(settings)));
        SettingsSnapshot day = new SettingsSnapshot(settings);
        eq(false, day.night());
        eq(false, ThemeChoice.changed(day.night(), ThemeChoice.of(settings)));
        settings.remove("night");
        eq(true, ThemeChoice.changed(day.night(), ThemeChoice.of(settings)));
        System.out.println("ThemeChoiceTest: OK");
    }
}
