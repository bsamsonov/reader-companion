package com.bvs.readercompanion;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class TocDialog {
    private TocDialog() {}

    static Dialog show(Activity a, Book book, IntUnaryOperator pageOfBlock, Position current,
                       Pages.Palette palette, Consumer<Position> go) {
        if (book.toc.isEmpty()) {
            return new AlertDialog.Builder(a).setTitle(R.string.toc_title).setMessage(R.string.toc_empty)
                    .setNegativeButton(R.string.close, null).show();
        }

        TocTree tree = new TocTree(book.toc, current.block);
        Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.setTitle(R.string.toc_title);
        boolean night = palette == Pages.Palette.NIGHT;
        int divider = 0x40000000 | (palette.text & 0x00FFFFFF);
        PaperLayout content = new PaperLayout(a, palette, dialog::dismiss);
        content.setOrientation(LinearLayout.VERTICAL);
        Ui.BarShade shade = new Ui.BarShade();
        content.setForeground(shade);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            shade.setInsets(safe);
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });

        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(Ui.dp(a, 64));
        header.setPaddingRelative(0, 0, Ui.dp(a, 12), 0);
        header.setBackgroundColor(night ? 0x12FFFFFF : 0x2B000000);
        TextView back = label(a, 28, palette.text);
        back.setGravity(Gravity.CENTER);
        back.setText("←");
        back.setContentDescription(a.getText(R.string.toc_back));
        back.setBackground(ripple(divider));
        back.setOnClickListener(v -> dialog.dismiss());
        back.setFocusable(true);
        header.addView(back, Ui.dp(a, 56), MATCH_PARENT);
        TextView heading = label(a, 22, palette.text);
        heading.setText(R.string.toc_title);
        heading.setAccessibilityHeading(true);
        header.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        content.addView(header, MATCH_PARENT, WRAP_CONTENT);

        ListView list = new ListView(a);
        list.setDivider(new ColorDrawable(divider));
        list.setDividerHeight(Ui.dp(a, 1));
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setItemsCanFocus(true);
        Ui.scrollbar(list, palette.text);
        List<TocTree.Node> initial = tree.visible();
        BaseAdapter rows = new BaseAdapter() {
            private List<TocTree.Node> visible = initial;

            @Override public int getCount() { return visible.size(); }
            @Override public TocTree.Node getItem(int index) { return visible.get(index); }
            @Override public long getItemId(int index) { return index; }

            @Override public View getView(int index, View recycled, ViewGroup parent) {
                ChapterRow row = recycled == null ? new ChapterRow(parent.getContext(), palette, divider) : (ChapterRow) recycled;
                TocTree.Node node = getItem(index);
                row.bind(node, pageOfBlock.applyAsInt(node.entry.block), node == tree.current, () -> {
                    tree.toggle(node);
                    visible = tree.visible();
                    notifyDataSetChanged();
                }, () -> {
                    dialog.dismiss();
                    go.accept(new Position(node.entry.block, 0));
                });
                return row;
            }
        };
        list.setAdapter(rows);
        content.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        int selected = initial.indexOf(tree.current);
        if (selected >= 0) {
            list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                                     int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    if (bottom <= top) return;
                    list.removeOnLayoutChangeListener(this);
                    int third = (bottom - top) / 3;
                    list.post(() -> list.setSelectionFromTop(selected, third));   // not inside the layout pass
                }
            });
        }

        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(palette.background));
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.BLACK);         // as in the reader
        window.setNavigationBarColor(Color.BLACK);
        window.setNavigationBarContrastEnforced(false);
        // An opaque full-screen window: the reader's brightness would no longer apply under it.
        window.getAttributes().screenBrightness = a.getWindow().getAttributes().screenBrightness;
        dialog.setContentView(content);
        window.setLayout(MATCH_PARENT, MATCH_PARENT);
        dialog.show();
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        window.getInsetsController().setSystemBarsAppearance(0, bars);
        return dialog;
    }

    private static TextView label(Context context, int sizeSp, int color) {
        TextView view = new TextView(context);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private static RippleDrawable ripple(int color) {
        return ripple(color, null);
    }

    private static RippleDrawable ripple(int color, ColorDrawable content) {
        return new RippleDrawable(ColorStateList.valueOf(color), content, new ColorDrawable(Color.WHITE));
    }

    private static final class ChapterRow extends LinearLayout {
        private final TextView marker, title, page;
        private final int rippleColor, shade;

        ChapterRow(Context context, Pages.Palette palette, int rippleColor) {
            super(context);
            this.rippleColor = rippleColor;
            // Bold alone is not enough: with the system "bold font" on, normal text is already bold.
            shade = palette == Pages.Palette.NIGHT ? 0x1FFFFFFF : 0x1F000000;
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(context, 56));
            setBackground(ripple(rippleColor));
            marker = label(context, 20, palette == Pages.Palette.NIGHT ? 0xFF7FAF6F : 0xFF4E8F4E);
            marker.setGravity(Gravity.CENTER);
            marker.setBackground(ripple(rippleColor));
            addView(marker, Ui.dp(context, 48), MATCH_PARENT);
            title = label(context, 20, palette.text);
            addView(title, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
            page = label(context, 18, palette.text);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            params.setMarginStart(Ui.dp(context, 12));
            addView(page, params);
        }

        void bind(TocTree.Node node, int pageNumber, boolean active, Runnable toggle, Runnable go) {
            Context context = getContext();
            setPaddingRelative(Ui.dp(context, 20 * Math.min(node.depth, 6)), Ui.dp(context, 4),
                    Ui.dp(context, 12), Ui.dp(context, 4));
            setOnClickListener(v -> go.run());
            setFocusable(true);
            marker.setText(node.hasChildren ? (node.expanded ? "▾" : "▸") : "•");
            marker.setOnClickListener(node.hasChildren ? v -> toggle.run() : null);
            marker.setClickable(node.hasChildren);
            marker.setFocusable(node.hasChildren);
            marker.setImportantForAccessibility(node.hasChildren ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
            marker.setContentDescription(node.hasChildren
                    ? context.getString(node.expanded ? R.string.toc_collapse : R.string.toc_expand, node.entry.title)
                    : null);
            setBackground(ripple(rippleColor, active ? new ColorDrawable(shade) : null));
            Typeface weight = active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
            title.setTypeface(weight);
            title.setText(node.entry.title);
            page.setTypeface(weight);
            page.setVisibility(pageNumber < 0 ? GONE : VISIBLE);
            if (pageNumber >= 0) page.setText(Integer.toString(pageNumber));
        }
    }

    private static final class PaperLayout extends LinearLayout {
        private final Bitmap paper;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF bounds = new RectF();
        private final Runnable dismiss;

        PaperLayout(Context context, Pages.Palette palette, Runnable dismiss) {
            super(context);
            this.dismiss = dismiss;
            setBackgroundColor(palette.background);
            paper = palette == Pages.Palette.DAY ? BitmapFactory.decodeResource(getResources(), R.drawable.bg_paper) : null;
            setWillNotDraw(paper == null);
        }

        @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
            super.onSizeChanged(w, h, oldWidth, oldHeight);
            if (paper == null) return;
            float scale = Math.max((float) w / paper.getWidth(), (float) h / paper.getHeight());
            float width = paper.getWidth() * scale, height = paper.getHeight() * scale;
            bounds.set((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (paper != null) canvas.drawBitmap(paper, null, bounds, paint);
        }

        @Override protected void onConfigurationChanged(Configuration config) {
            super.onConfigurationChanged(config);
            dismiss.run();
        }
    }
}
