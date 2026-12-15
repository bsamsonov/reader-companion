package com.bvs.readercompanion;

import android.annotation.TargetApi;
import android.graphics.Insets;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Calls that exist since Android 11, made only when it runs; the Android 10 variants are at the callers. */
@TargetApi(30)
final class Api30 {
    private Api30() {}

    static void edgeToEdge(Window window) { window.setDecorFitsSystemWindows(false); }

    static Insets safeInsets(WindowInsets insets, boolean ime) {
        int types = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
        return insets.getInsets(ime ? types | WindowInsets.Type.ime() : types);
    }

    static void darkBarIcons(Window window, boolean dark, boolean nav) {
        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | (nav ? WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0);
        window.getInsetsController().setSystemBarsAppearance(dark ? mask : 0, mask);
    }

    static void matchPending(Bundle query) {
        query.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE);
    }
}
