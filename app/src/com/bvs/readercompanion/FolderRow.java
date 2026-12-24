package com.bvs.readercompanion;

import android.app.Activity;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The folder of the library over the list of its books: the name and "Change"; the whole row is pressed. */
final class FolderRow extends LinearLayout {
    private final TextView path, change;
    private final ImageView icon;
    private final int pressed;

    FolderRow(Activity activity, Runnable choose) {
        super(activity);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(Ui.dp(activity, 48));
        int side = Ui.dp(activity, 16);
        setPadding(side, 0, side, 0);

        icon = new ImageView(activity);
        icon.setImageResource(R.drawable.kit_ic_folder);
        icon.setColorFilter(activity.getColor(R.color.accent));
        LayoutParams iconParams = new LayoutParams(Ui.dp(activity, 24), Ui.dp(activity, 24));
        iconParams.setMarginEnd(Ui.dp(activity, 12));
        addView(icon, iconParams);

        path = new TextView(activity);
        path.setTextSize(14);
        path.setTextColor(activity.getColor(R.color.muted));
        path.setMaxLines(2);
        path.setEllipsize(TextUtils.TruncateAt.END);
        addView(path, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        change = new TextView(activity);
        change.setText(R.string.library_change_folder);
        change.setTextSize(15);
        change.setTextColor(activity.getColor(R.color.accent));
        LayoutParams changeParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        changeParams.setMarginStart(Ui.dp(activity, 12));
        addView(change, changeParams);

        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        pressed = ripple.resourceId;
        setOnClickListener(v -> choose.run());
        setChangeable(false);
    }

    /** The name of the folder, or what stands for it. */
    void show(String name) { path.setText(getContext().getString(R.string.library_path, name)); }

    /** Off while the big button offers the same: without a folder, or with one that cannot be read. */
    void setChangeable(boolean on) {
        icon.setVisibility(on ? VISIBLE : GONE);
        change.setVisibility(on ? VISIBLE : GONE);
        setClickable(on);
        setFocusable(on);
        setBackgroundResource(on ? pressed : 0);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (isClickable()) info.setClassName(Button.class.getName());
    }
}
