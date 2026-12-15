package com.bvs.readercompanion;

import android.annotation.TargetApi;
import android.app.Activity;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

@TargetApi(33)
final class PredictiveBack {
    private PredictiveBack() {}

    static Runnable register(Activity activity, Runnable action) {
        OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
        OnBackInvokedCallback callback = action::run;
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
    }
}
