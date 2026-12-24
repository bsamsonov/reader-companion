package com.bvs.readercompanion;

import java.util.Map;
import java.util.Objects;

/** The Day / Night choice of the whole app, the key "night": true, false, or null (no key) to follow the system. */
final class ThemeChoice {
    private ThemeChoice() {}

    static Boolean of(Map<String, ?> preferences) {
        return preferences.get(SettingsActivity.NIGHT) instanceof Boolean night ? night : null;
    }

    /** The choice of the option at {@code index} in the settings: System, Day, Night. */
    static Boolean at(int index) { return index == 0 ? null : index == 2; }

    /** The option which shows the choice. */
    static int index(Boolean choice) { return choice == null ? 0 : choice ? 2 : 1; }

    /** What a tap on "Night" chooses: the opposite of what is on the screen, never "as the system". */
    static boolean toggled(boolean shownNight) { return !shownNight; }

    /** No choice and Day differ even while the screen looks the same: "Undo changes" has to bring back the former. */
    static boolean changed(Boolean before, Boolean now) { return !Objects.equals(before, now); }
}
