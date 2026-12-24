package com.bvs.readercompanion;

import android.content.Context;
import android.content.SharedPreferences;

import io.github.bsamsonov.listenreadkit.ui.WordCard;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The night page has a key of its own. In the kit "night" is the theme of the whole app, which its screens would apply to
 * the card and the library; here they follow the system.
 */
final class PageNight {
    static final String KEY = "page_night", OLD_KEY = "night";

    private PageNight() {}

    /** The preferences of the app. Every screen takes them from here: a restored backup may bring the old key back. */
    static SharedPreferences settings(Context context) {
        SharedPreferences settings = context.getSharedPreferences(WordCard.PREFS, Context.MODE_PRIVATE);
        if (!settings.contains(OLD_KEY)) return settings;
        SharedPreferences.Editor edit = settings.edit();
        migrate(settings.getAll(), (key, value) -> {
            if (value == null) edit.remove(key);
            else edit.putBoolean(key, (Boolean) value);
        });
        edit.apply();
        return settings;
    }

    /** Writes what has to change; a null value removes the key. */
    static void migrate(Map<String, ?> preferences, BiConsumer<String, Object> write) {
        if (!preferences.containsKey(OLD_KEY)) return;
        if (!preferences.containsKey(KEY) && preferences.get(OLD_KEY) instanceof Boolean night) write.accept(KEY, night);
        write.accept(OLD_KEY, null);
    }
}
