package com.bvs.readercompanion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;

import io.github.bsamsonov.listenreadkit.core.Words;

import java.util.ArrayList;
import java.util.List;

final class PageView extends View {
    /** Lines of a block of text, or a picture: then {@code layout} is null. */
    private record Slice(int block, StaticLayout layout, PictureCache.Key picture, int pictureGap,
            int first, int end, int y, boolean justified) {
        int top() { return layout == null ? 0 : layout.getLineTop(first); }
        int bottom() { return layout == null ? picture.height() + 2 * pictureGap : layout.getLineTop(end); }
    }

    private final Runnable viewportChanged;
    private final Bitmap paper;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint paint = new Paint();
    private final TextPaint header = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final PictureCache pictures = new PictureCache(this::pictureLoaded);
    private final Paint picturePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF pictureBounds = new RectF();
    private final Rect textArea = new Rect();
    private final RectF paperBounds = new RectF();
    private final RectF wordBounds = new RectF();
    private final List<Slice> slices = new ArrayList<>();
    private Insets insets = Insets.NONE;
    private Pages.Palette palette;
    private String title = "";
    private String number = "…";
    private Position selection;
    private Words selectedWord;
    private int headerLine, headerPad;
    /** Pages recorded for the slide: the one on the screen, the next one to its right, the previous one to its left. */
    private final RenderNode currentNode = new RenderNode("page"), nextNode = new RenderNode("next"),
            previousNode = new RenderNode("previous");
    private boolean sliding, hasNext, hasPrevious;
    private List<Slice> nextSlices = List.of(), previousSlices = List.of();
    private String nextNumber = "", previousNumber = "";
    private float slideOffset;

    PageView(Context context, Pages.Palette palette, Runnable viewportChanged) {
        super(context);
        this.viewportChanged = viewportChanged;
        paper = BitmapFactory.decodeResource(getResources(), R.drawable.bg_paper);
        setPalette(palette);
    }

    void setPalette(Pages.Palette palette) {
        this.palette = palette;
        header.setColor(palette.text);
        // At night pictures keep their colors but not their brightness.
        picturePaint.setColorFilter(palette == Pages.Palette.NIGHT ? new LightingColorFilter(0xFF999999, 0) : null);
        invalidate();
    }

    void setInsets(Insets insets) {
        if (this.insets.equals(insets)) return;
        this.insets = insets;
        updateViewport();
    }

    int textWidth() { return textArea.width(); }
    int textHeight() { return textArea.height(); }
    int safeHeight() { return getHeight() - insets.top - insets.bottom; }

    int safeTop() { return insets.top; }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        float scale = Math.max((float) w / paper.getWidth(), (float) h / paper.getHeight());
        float width = paper.getWidth() * scale;
        float height = paper.getHeight() * scale;
        paperBounds.set((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2);
        updateViewport();
    }

    void updateViewport() {
        header.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
        int sides = Ui.dp(getContext(), 10);
        int vertical = Ui.dp(getContext(), 7);
        // Air above and below the line: a taller strip is easier to hit.
        headerPad = Ui.dp(getContext(), 10);   // 4 dp was too narrow to hit (Boris, 15.12)
        headerLine = insets.top + headerPad + (int) Math.ceil(header.descent() - header.ascent()) + headerPad;
        textArea.set(insets.left + sides, headerLine + 1 + vertical,
                getWidth() - insets.right - sides, getHeight() - insets.bottom - vertical);
        endSlide();
        viewportChanged.run();
        invalidate();
    }

    void show(Pages.Page page, String title, Pages.Number number) {
        this.title = title;
        slices.clear();
        highlight(null, null);
        setNumber(number);
        if (page != null) slices.addAll(slicesOf(page));
    }

    private List<Slice> slicesOf(Pages.Page page) {
        List<Slice> list = new ArrayList<>();
        Pages.Chunk chunk = page.chunk();
        int y = 0;
        for (PageBreaker.Rows rows : page.layout().rows()) {
            int block = rows.block();
            if (!list.isEmpty()) y += chunk.gapBefore(block);
            StaticLayout layout = chunk.layouts[block];
            int end = rows.firstLine() + rows.lineCount();
            Slice slice = new Slice(chunk.from + block, layout, chunk.pictures[block], chunk.pictureGap(), rows.firstLine(), end, y, chunk.justified(block));
            list.add(slice);
            y += slice.bottom() - slice.top();
            if (end == chunk.lines(block)) y += chunk.gapAfter(block);
        }
        if (list.size() == 1 && list.get(0).layout() == null) {   // alone on its page: in the middle
            Slice only = list.get(0);
            int middle = Math.max(0, (textArea.height() - only.bottom()) / 2);
            list.set(0, new Slice(only.block(), null, only.picture(), only.pictureGap(), 0, 1, middle, false));
        }
        return list;
    }

    // ---------------------------------------------------------------- slide between pages

    /** Records the page on the screen to move it as a whole. False where the view cannot draw recorded pages. */
    boolean beginSlide() {
        if (sliding) return true;
        if (slices.isEmpty() || getWidth() <= 0 || !isHardwareAccelerated()) return false;
        record(currentNode, slices, number);
        hasNext = hasPrevious = false;
        nextSlices = previousSlices = List.of();
        slideOffset = 0;
        sliding = true;
        return true;
    }

    /** The page next to the one on the screen: after it ({@code next}) or before it. */
    void setNeighbor(boolean next, Pages.Page page, Pages.Number number) {
        if (!sliding) return;
        List<Slice> list = slicesOf(page);
        String text = numberText(number);
        record(next ? nextNode : previousNode, list, text);
        if (next) {
            hasNext = true;
            nextSlices = list;
            nextNumber = text;
        } else {
            hasPrevious = true;
            previousSlices = list;
            previousNumber = text;
        }
    }

    /** A recorded page has only the pictures which were ready then. */
    private void pictureLoaded() {
        if (sliding) {
            record(currentNode, slices, number);
            if (hasNext) record(nextNode, nextSlices, nextNumber);
            if (hasPrevious) record(previousNode, previousSlices, previousNumber);
        }
        invalidate();
    }

    /** Loads the pictures of the pages beside the one on the screen, so they do not appear late after a page turn. */
    void prepare(List<PictureCache.Key> near) {
        for (PictureCache.Key key : near) pictures.get(key);
    }

    /** For another book. */
    void clearPictures() { pictures.clear(); }

    void close() { pictures.close(); }

    /** The page on the screen is {@code offset} pixels to the right of its place, the neighbors follow it. */
    void slide(float offset) {
        slideOffset = offset;
        invalidate();
    }

    void endSlide() {
        if (!sliding) return;
        sliding = false;
        hasNext = hasPrevious = false;
        invalidate();
    }

    private void record(RenderNode node, List<Slice> list, String numberText) {
        node.setPosition(0, 0, getWidth(), getHeight());
        Canvas canvas = node.beginRecording();
        try {
            drawBackground(canvas);
            drawPage(canvas, list, numberText, false);
        } finally {
            node.endRecording();
        }
    }

    private void drawSlide(Canvas canvas) {
        drawBackground(canvas);
        drawNode(canvas, currentNode, slideOffset);
        if (hasNext) drawNode(canvas, nextNode, slideOffset + getWidth());
        if (hasPrevious) drawNode(canvas, previousNode, slideOffset - getWidth());
    }

    private void drawNode(Canvas canvas, RenderNode node, float x) {
        if (x <= -getWidth() || x >= getWidth()) return;
        canvas.save();
        canvas.translate(x, 0);
        canvas.drawRenderNode(node);
        canvas.restore();
    }

    void setNumber(Pages.Number number) {
        this.number = numberText(number);
        invalidate();
    }

    private static String numberText(Pages.Number number) {
        return number == null ? "…" : number.page() + " / " + number.total();
    }

    void highlight(Position position, Words word) {
        selection = position;
        selectedWord = word;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (sliding) {
            drawSlide(canvas);
            return;
        }
        drawBackground(canvas);
        drawPage(canvas, slices, number, true);
    }

    private void drawBackground(Canvas canvas) {
        canvas.drawColor(palette.background);
        if (palette == Pages.Palette.DAY) canvas.drawBitmap(paper, null, paperBounds, bitmapPaint);
    }

    private void drawPage(Canvas canvas, List<Slice> list, String numberText, boolean live) {
        if (list.isEmpty()) return;
        drawHeader(canvas, numberText);
        canvas.save();
        canvas.clipRect(textArea);
        for (Slice slice : list) {
            int y = textArea.top + slice.y();
            canvas.save();
            canvas.clipRect(textArea.left, y, textArea.right, y + slice.bottom() - slice.top());
            canvas.translate(textArea.left, y - slice.top());
            if (slice.layout() == null) {
                drawPicture(canvas, slice);
                canvas.restore();
                continue;
            }
            // Day and night differ in colors only: repaint the layout instead of building it again.
            slice.layout().getPaint().setColor(palette.text);
            if (live && selection != null && slice.block() == selection.block) drawSelection(canvas, slice);
            slice.layout().draw(canvas);
            canvas.restore();
        }
        canvas.restore();
    }

    private void drawPicture(Canvas canvas, Slice slice) {
        PictureCache.Key key = slice.picture();
        Bitmap bitmap = pictures.get(key);
        if (bitmap == null) return;
        float left = (textArea.width() - key.width()) / 2;
        pictureBounds.set(left, slice.pictureGap(), left + key.width(), slice.pictureGap() + key.height());
        if (bitmap.hasAlpha() && palette == Pages.Palette.NIGHT) {
            // Black lines on a transparent background would be lost on the night page.
            paint.setColor(0xFF999999);
            canvas.drawRect(pictureBounds, paint);
        }
        canvas.drawBitmap(bitmap, null, pictureBounds, picturePaint);
    }

    private void drawHeader(Canvas canvas, String numberText) {
        // The menu hint: three dots drawn as circles, bolder than the 11 sp "⋮" glyph, which was hard to see.
        float density = getResources().getDisplayMetrics().density;
        float dot = 1.8f * density, step = 5.5f * density;
        int gap = Ui.dp(getContext(), 10);
        float menuX = textArea.right - dot - density;
        float numberX = menuX - dot - gap - header.measureText(numberText);
        float available = numberX - textArea.left - gap;
        float baseline = insets.top + headerPad - header.ascent();
        float middle = baseline + (header.ascent() + header.descent()) / 2;
        canvas.save();
        canvas.clipRect(textArea.left, insets.top, textArea.right, headerLine + 1);
        if (available > 0) {
            CharSequence trimmed = TextUtils.ellipsize(title, header, available, TextUtils.TruncateAt.END);
            canvas.drawText(trimmed, 0, trimmed.length(), textArea.left, baseline, header);
        }
        canvas.drawText(numberText, numberX, baseline, header);
        paint.setColor(palette.text);
        for (int i = -1; i <= 1; i++) canvas.drawCircle(menuX, middle + i * step, dot, header);
        canvas.drawRect(textArea.left, headerLine, textArea.right, headerLine + 1, paint);
        canvas.restore();
    }

    /**
     * Top and bottom of the highlighted word or phrase on the current page, in view coordinates; null if it is not on the page.
     * The word card is placed and sized by it so that it never covers the word.
     */
    float[] selectionSpan() {
        if (selection == null || selectedWord == null) return null;
        float top = Float.POSITIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        for (Slice slice : slices) {
            if (slice.block() != selection.block) continue;
            float shift = textArea.top + slice.y() - slice.top();
            for (int line = slice.first(); line < slice.end(); line++) {
                if (!wordBounds(slice, line, selectedWord)) continue;
                top = Math.min(top, wordBounds.top + shift);
                bottom = Math.max(bottom, wordBounds.bottom + shift);
            }
        }
        return top > bottom ? null : new float[] {top, bottom};
    }

    private void drawSelection(Canvas canvas, Slice slice) {
        paint.setColor(palette.highlight);
        for (int line = slice.first(); line < slice.end(); line++) {
            if (wordBounds(slice, line, selectedWord)) canvas.drawRect(wordBounds, paint);
        }
    }

    /**
     * The strip of the menu over the whole width: at least 48 dp from the top of the safe area, below the line of the running
     * title too. A word there still wins over the menu: the caller asks for the word first.
     */
    boolean inMenuZone(float y) { return y < Math.max(insets.top + Ui.dp(getContext(), 48), headerLine + 1); }

    /**
     * The running title and the air under it down to the first line of text: here the menu wins even over a word, so the
     * strip is easy to hit. Taps on the system status bar above never reach the app.
     */
    boolean inHeader(float y) { return y < textArea.top + Ui.dp(getContext(), 2); }

    /** The word under the finger; null between and around words. */
    Position wordAt(float x, float y) {
        if (x < textArea.left || x >= textArea.right || y < textArea.top || y >= textArea.bottom) return null;
        for (Slice slice : slices) {
            float top = y - textArea.top - slice.y() + slice.top();
            if (top < slice.top() || top >= slice.bottom()) continue;
            if (slice.layout() == null) return null;
            return nearestWord(slice, slice.layout().getLineForVertical((int) top), x - textArea.left, true);
        }
        return null;
    }

    /**
     * The word of this block nearest to the finger, for stretching a selection: above the block's lines on this page
     * it is the first word there, below them the last one. Null if there is no word to take.
     */
    Position wordNear(float x, float y, int block) {
        for (Slice slice : slices) {
            if (slice.block() != block) continue;
            float top = y - textArea.top - slice.y() + slice.top();
            // Just beyond the line ends: a huge coordinate would swallow the pixel differences in float.
            if (top < slice.top()) return nearestWord(slice, slice.first(), -1f, false);
            if (top >= slice.bottom()) return nearestWord(slice, slice.end() - 1, slice.layout().getWidth() + 1f, false);
            return nearestWord(slice, slice.layout().getLineForVertical((int) top), x - textArea.left, false);
        }
        return null;
    }

    /** {@code strict}: only if {@code left} is between the first and the last word of the line. */
    private Position nearestWord(Slice slice, int line, float left, boolean strict) {
        StaticLayout layout = slice.layout();
        int from = layout.getLineStart(line);
        int to = layout.getLineVisibleEnd(line);
        int offset = layout.getOffsetForHorizontal(line, left);
        String text = layout.getText().toString();
        Words nearest = null;
        float distance = Float.POSITIVE_INFINITY;
        float first = Float.POSITIVE_INFINITY;
        float last = Float.NEGATIVE_INFINITY;
        for (Words word = Words.next(text, from); word != null && word.start < to; word = Words.next(text, word.end)) {
            if (!wordBounds(slice, line, word)) continue;
            first = Math.min(first, wordBounds.left);
            last = Math.max(last, wordBounds.right);
            float d = Math.max(0, Math.max(wordBounds.left - left, left - wordBounds.right));
            if (d < distance || (d == distance && word.start <= offset && offset < word.end)) {
                distance = d;
                nearest = word;
            }
        }
        if (nearest == null || (strict && (left < first || left > last))) return null;
        return new Position(slice.block(), Math.max(from, nearest.start));
    }

    private boolean wordBounds(Slice slice, int line, Words word) {
        StaticLayout layout = slice.layout();
        int start = Math.max(word.start, layout.getLineStart(line));
        int end = Math.min(word.end, layout.getLineVisibleEnd(line));
        if (start >= end) return false;
        // Every line of a paragraph but its last one is stretched to the whole width.
        boolean stretched = slice.justified() && line < layout.getLineCount() - 1
                && layout.getParagraphDirection(line) > 0
                && layout.getText().charAt(layout.getLineEnd(line) - 1) != '\n';
        float extra = stretched ? spaceStretch(layout, line) : 0;
        float a = layout.getPrimaryHorizontal(start) + extra * spaces(layout.getText(), layout.getLineStart(line), start);
        float b;
        if (end < layout.getLineEnd(line)) {
            b = layout.getPrimaryHorizontal(end) + extra * spaces(layout.getText(), layout.getLineStart(line), end);
        } else if (extra > 0) {
            b = layout.getWidth();                       // broken by a hyphen at the right edge of a stretched line
        } else {
            b = layout.getParagraphDirection(line) < 0 ? layout.getLineLeft(line) : layout.getLineRight(line);
        }
        wordBounds.set(Math.min(a, b), layout.getLineTop(line), Math.max(a, b), layout.getLineBottom(line));
        return true;
    }

    /**
     * How much wider each space of a justified line is drawn than {@link StaticLayout#getPrimaryHorizontal} says:
     * it does not count the stretching. Where it does, the line ends at the edge already and this is zero.
     */
    private float spaceStretch(StaticLayout layout, int line) {
        CharSequence text = layout.getText();
        int from = layout.getLineStart(line);
        int to = layout.getLineVisibleEnd(line);
        int spaces = spaces(text, from, to);
        if (spaces == 0) return 0;
        float end = layout.getPrimaryHorizontal(to - 1) + layout.getPaint().measureText(text, to - 1, to);
        // A word broken between lines gets a hyphen which is not in the text.
        char last = text.charAt(to - 1);
        if (to == layout.getLineEnd(line) && (last == '\u00ad'
                || Character.isLetter(last) && Character.isLetter(text.charAt(to)))) {
            end += layout.getPaint().measureText("-");
        }
        return Math.max(0, layout.getWidth() - end) / spaces;
    }

    private static int spaces(CharSequence text, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) if (text.charAt(i) == ' ') count++;
        return count;
    }
}
