package com.bvs.readercompanion;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Shared styling for the reader and the word card; the colors are in res/values*. */
final class Ui {
    private Ui() {}

    static int dp(Context c, int n) { return (int) (n * c.getResources().getDisplayMetrics().density); }

    static void screenBackground(Activity activity) {
        Window window = activity.getWindow();
        int color = activity.getColor(R.color.background);
        window.setBackgroundDrawableResource(R.color.background);
        window.setStatusBarColor(color);
        window.setStatusBarContrastEnforced(false);
        darkBarIcons(window, Color.luminance(color) > .5f, false);
    }

    /** The window is drawn under the system bars; the content pads itself with {@link #safeInsets}. */
    static void edgeToEdge(Window window) {
        if (Build.VERSION.SDK_INT >= 30) {
            Api30.edgeToEdge(window);
            return;
        }
        // Android 10: the same through the old system UI flags.
        View decor = window.getDecorView();
        decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /**
     * What system bars and the display cutout cover, plus the keyboard when {@code ime}. On Android 10 the system window
     * insets: they include the keyboard, and in portrait the cutout lies inside the status bar (the default cutout mode
     * keeps the window off it in landscape).
     */
    static Insets safeInsets(WindowInsets insets, boolean ime) {
        if (Build.VERSION.SDK_INT >= 30) return Api30.safeInsets(insets, ime);
        return insets.getSystemWindowInsets();
    }

    /** Dark icons on the status bar (for a light background) or light ones; the navigation bar's too when {@code nav}. */
    static void darkBarIcons(Window window, boolean dark, boolean nav) {
        if (Build.VERSION.SDK_INT >= 30) {
            Api30.darkBarIcons(window, dark, nav);
            return;
        }
        View decor = window.getDecorView();
        int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (nav ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        int flags = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(dark ? flags | mask : flags & ~mask);
    }

    /**
     * A thin rounded scroll thumb in the text colour, a third opaque, at the very edge and without a track: the system one
     * is pale and wide and ran over the page numbers of the contents.
     */
    static void scrollbar(View view, int textColor) {
        Context c = view.getContext();
        GradientDrawable thumb = new GradientDrawable();
        thumb.setColor((textColor & 0x00FFFFFF) | 0x55000000);
        thumb.setCornerRadius(dp(c, 2));
        view.setVerticalScrollbarThumbDrawable(new InsetDrawable(thumb, dp(c, 1), 0, dp(c, 2), 0));
        view.setVerticalScrollbarTrackDrawable(null);
        view.setScrollBarSize(dp(c, 6));
        view.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
    }

    static GradientDrawable rounded(Context c, int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(c.getColor(color));
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static void tint(View control) {
        Context c = control.getContext();
        int accent = c.getColor(R.color.accent), muted = c.getColor(R.color.muted);
        // At 80% opacity both tracks retain at least 3:1 contrast on the day and night backgrounds.
        int activeTrack = (accent & 0x00FFFFFF) | 0xCC000000;
        int inactiveTrack = (muted & 0x00FFFFFF) | 0xCC000000;
        int[] disabled = {-android.R.attr.state_enabled};
        if (control instanceof Switch toggle) {
            int[][] states = {disabled, {android.R.attr.state_checked}, {}};
            toggle.setThumbTintList(new ColorStateList(states, new int[]{muted, accent, muted}));
            // Replace the stock track's low opacity so it does not compound with the tint.
            toggle.setTrackTintMode(PorterDuff.Mode.SRC);
            toggle.setTrackTintList(new ColorStateList(states, new int[]{inactiveTrack, activeTrack, inactiveTrack}));
        } else if (control instanceof SeekBar slider) {
            int[][] states = {disabled, {}};
            slider.setThumbTintList(new ColorStateList(states, new int[]{muted, accent}));
            ColorStateList progress = new ColorStateList(states, new int[]{inactiveTrack, activeTrack});
            slider.setProgressTintList(progress);
            slider.setSecondaryProgressTintList(progress);
            slider.setProgressBackgroundTintMode(PorterDuff.Mode.SRC);
            slider.setProgressBackgroundTintList(ColorStateList.valueOf(inactiveTrack));
        }
    }

    /** The top of a screen: an arrow back and the name. */
    static LinearLayout header(Activity a, int title) {
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(a, 64));
        header.setPaddingRelative(0, 0, dp(a, 8), 0);
        Button back = button(a, false);
        back.setText("←");
        back.setTextSize(28);
        back.setTextColor(a.getColor(R.color.text));
        back.setPadding(0, 0, 0, 0);
        back.setContentDescription(a.getText(R.string.toc_back));
        back.setOnClickListener(v -> a.finish());
        header.addView(back, dp(a, 56), dp(a, 56));
        TextView heading = new TextView(a);
        heading.setTextSize(22);
        heading.setTextColor(a.getColor(R.color.text));
        heading.setText(title);
        heading.setAccessibilityHeading(true);
        header.addView(heading, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return header;
    }

    static final int MAIN = 0, SECOND = 1, PLAIN = 2, OUTLINE = 3;
    /** Height in dp of the buttons pressed on the run. */
    static final int BIG = 64;

    static Button button(Context c, boolean main) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setMaxLines(1);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        style(b, main ? MAIN : PLAIN);
        return b;
    }

    static Button bigButton(Context c, boolean main) {
        Button b = button(c, main);
        b.setTextSize(20);
        style(b, main ? MAIN : SECOND);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    /** MAIN is filled, SECOND pale, PLAIN only text, OUTLINE text in a thin frame. */
    static void style(Button b, int style) {
        if (Integer.valueOf(style).equals(b.getTag())) return;
        b.setTag(style);
        Context c = b.getContext();
        boolean main = style == MAIN;
        int on = c.getColor(main ? R.color.on_accent : R.color.accent);
        int off = c.getColor(R.color.muted);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{main ? on : off, on}));
        GradientDrawable shape = rounded(c, R.color.accent, 22);
        shape.setColor(main ? new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{off, c.getColor(R.color.accent)})
                : ColorStateList.valueOf(style == SECOND ? c.getColor(R.color.selected) : 0));
        if (style == OUTLINE) shape.setStroke(dp(c, 1), c.getColor(R.color.accent));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.selected)), shape,
                rounded(c, R.color.accent, 22)));
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
    }

    /** The icon next to the text, not at the edge of a wide button; as high as the capitals, in the color of the text. */
    static CharSequence withIcon(Context c, int icon, String text) {
        SpannableString s = new SpannableString("i  " + text);
        Drawable d = c.getDrawable(icon).mutate();
        d.setTint(c.getColor(R.color.on_accent));
        d.setBounds(0, 0, dp(c, 24), dp(c, 24));
        s.setSpan(new ImageSpan(d, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** "Hit": the strongest of the short ones that need no permission. Silent if the phone's touch vibration is off. */
    static void buzz(View v) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }

    /**
     * Black under the status and navigation bars, as in Cool Reader. A view's foreground, drawn over the page: since
     * Android 15 an edge-to-edge window's bar colours are ignored.
     */
    static final class BarShade extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint();
        private int top, bottom;

        BarShade() { paint.setColor(Color.BLACK); }

        void setInsets(Insets insets) {
            top = insets.top;
            bottom = insets.bottom;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (top > 0) canvas.drawRect(b.left, b.top, b.right, b.top + top, paint);
            if (bottom > 0) canvas.drawRect(b.left, b.bottom - bottom, b.right, b.bottom, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
