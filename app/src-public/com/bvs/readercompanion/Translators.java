package com.bvs.readercompanion;

import android.app.Activity;

import io.github.bsamsonov.listenreadkit.ui.MyMemorySource;
import io.github.bsamsonov.listenreadkit.ui.TranslationSettings;
import io.github.bsamsonov.listenreadkit.ui.TranslationSource;

import java.util.Map;

/** This class can be replaced by an extension with a translation source of your own. */
final class Translators {
    private Translators() {}

    static TranslationSource source(Activity activity) { return new MyMemorySource(activity); }

    static TranslationSettings settings() { return MyMemorySource.settings(); }

    /** The keys of {@link #settings()} with their defaults, so that "Undo changes" brings them back too. */
    static Map<String, Object> undoDefaults() { return Map.of("mymemory", true); }
}
