package com.bvs.readercompanion;

import android.app.Activity;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The look of the settings: headings of sections, names of settings and rows that open something. */
final class SettingsRows {
    private final Activity activity;

    SettingsRows(Activity activity) { this.activity = activity; }

    /** The heading of a section. */
    TextView heading(int text) {
        TextView heading = name(text);
        heading.setTextSize(20);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setPadding(0, Ui.dp(activity, 16), 0, Ui.dp(activity, 8));
        heading.setAccessibilityHeading(true);
        return heading;
    }

    /** The name of a setting. */
    TextView name(int text) {
        TextView name = new TextView(activity);
        name.setText(text);
        style(name);
        return name;
    }

    void style(TextView name) {
        name.setTextSize(16);
        name.setTextColor(activity.getColor(R.color.text));
    }

    /** What is chosen now; the accent color says that it can be changed. */
    TextView value() {
        TextView value = new TextView(activity);
        styleValue(value);
        return value;
    }

    void styleValue(TextView value) {
        value.setTextSize(15);
        value.setTextColor(activity.getColor(R.color.accent));
    }

    /** Something to read, not to press. */
    TextView note() {
        TextView note = new TextView(activity);
        note.setTextSize(14);
        note.setTextColor(activity.getColor(R.color.muted));
        return note;
    }

    /** A name with {@code below} under it, if any; the whole row is pressed. */
    LinearLayout row(int title, TextView below, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(activity, 48));
        row.addView(name(title));
        if (below != null) row.addView(below);
        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setOnClickListener(v -> action.run());
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        return row;
    }
}
