package com.bvs.readercompanion;

import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.LeadingMarginSpan;
import android.text.style.StyleSpan;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** One layout of a book at a fixed text area and font size. */
final class Pages {
    private static final int MAX_BLOCKS = 400;
    /** How far from a page to look for pictures to load in advance: about a page of short lines. */
    private static final int NEAR_BLOCKS = 40, NEAR_PICTURES = 2;

    enum Palette {
        DAY(0xFFF0E5CD, 0xFF000000, 0x80AAAAAA),
        NIGHT(0xFF101010, 0xFFD0B070, 0x80808080);

        final int background, text, highlight;

        Palette(int background, int text, int highlight) {
            this.background = background;
            this.text = text;
            this.highlight = highlight;
        }
    }

    record Page(Chunk chunk, int index) {
        PageBreaker.Page layout() { return chunk.pages.get(index); }

        Position start() {
            Position local = layout().start();
            return new Position(chunk.from + local.block, local.offset);
        }
    }

    record Number(int page, int total) {}

    final Book book;
    final int width, height, fontPx;
    final Palette palette;
    private final float density;
    private final Locale locale;
    private final int[] chunkStarts;
    private final LruCache<Integer, Chunk> cache = new LruCache<>(3);
    private volatile int[] pageStarts;

    Pages(Book book, int width, int height, int fontPx, float density, Palette palette) {
        this.book = book;
        this.width = width;
        this.height = height;
        this.fontPx = fontPx;
        this.density = density;
        this.palette = palette;
        locale = Locale.forLanguageTag(book.lang);

        int blocks = book.blocks.size();
        boolean[] chapter = new boolean[blocks];
        for (TocEntry entry : book.toc) {
            if (entry.block >= 0 && entry.block < blocks) chapter[entry.block] = true;
        }
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        int previous = 0;
        boolean pictures = true;   // only pictures since the last start: the heading below them stays with them
        for (int i = 1; i < blocks; i++) {
            pictures &= book.blocks.get(i - 1).kind == Block.IMAGE;
            if (i - previous == MAX_BLOCKS || chapter[i] || (book.blocks.get(i).kind == Block.HEADING && !pictures)) {
                starts.add(i);
                previous = i;
                pictures = true;
            }
        }
        starts.add(blocks);
        chunkStarts = starts.stream().mapToInt(Integer::intValue).toArray();
    }

    Page containing(Position position) {
        int block = Math.max(0, Math.min(position.block, book.blocks.size() - 1));
        int index = Arrays.binarySearch(chunkStarts, block);
        Chunk chunk = chunk(index >= 0 ? index : -index - 2);
        Position local = new Position(block - chunk.from, position.offset);
        return new Page(chunk, PageBreaker.pageOf(chunk.pages, local));
    }

    Page next(Page page) {
        Chunk chunk = page.chunk();
        if (page.index() + 1 < chunk.pages.size()) return new Page(chunk, page.index() + 1);
        return chunk.index + 1 < chunkStarts.length - 1 ? new Page(chunk(chunk.index + 1), 0) : null;
    }

    Page previous(Page page) {
        if (page.index() > 0) return new Page(page.chunk(), page.index() - 1);
        if (page.chunk().index == 0) return null;
        Chunk chunk = chunk(page.chunk().index - 1);
        return new Page(chunk, chunk.pages.size() - 1);
    }

    Number number(Page page) {
        int[] starts = pageStarts;
        return starts == null ? null : new Number(starts[page.chunk().index] + page.index() + 1, starts[starts.length - 1]);
    }

    /** Book page (from 1) where a chapter block begins, or -1 before the count or when the block starts no chunk. */
    int pageOfBlock(int block) {
        int[] starts = pageStarts;
        int index = Arrays.binarySearch(chunkStarts, block);
        return starts == null || index < 0 || index >= starts.length - 1 ? -1 : starts[index] + 1;
    }

    /** Called on the worker. Publish only a complete index, and leave the display cache warm. */
    boolean count() {
        int[] starts = new int[chunkStarts.length];
        for (int i = 0; i + 1 < starts.length; i++) {
            if (Thread.currentThread().isInterrupted()) return false;
            Chunk cached = cache.get(i);
            Chunk chunk = cached == null ? new Chunk(i) : cached;
            starts[i + 1] = starts[i] + chunk.pages.size();
        }
        pageStarts = starts;
        return true;
    }

    private Chunk chunk(int index) {
        Chunk existing = cache.get(index);
        if (existing != null) return existing;
        Chunk chunk = new Chunk(index);
        cache.put(index, chunk);
        return chunk;
    }

    /**
     * The size a picture is drawn at: a pixel of the file is one dp unless the picture has to shrink to the page. Below a
     * heading it leaves room for the heading, or the heading would be alone on its page.
     */
    PictureCache.Key picture(int block) {
        Picture picture = book.blocks.get(block).picture;
        float available = height - 2 * pictureGap();
        if (block > 0 && book.blocks.get(block - 1).kind == Block.HEADING) {
            StaticLayout heading = layout(book.blocks.get(block - 1));
            float left = available - heading.getHeight() - 2 * heading.getLineBottom(0);
            if (left > available / 2) available = left;
        }
        float scale = Math.min(density, Math.min((float) width / picture.width(), Math.max(1, available) / picture.height()));
        return new PictureCache.Key(picture, Math.max(1, Math.round(picture.width() * scale)),
                Math.max(1, Math.round(picture.height() * scale)));
    }

    /** Air above and below a picture. */
    int pictureGap() { return Math.min(fontPx / 2, height / 8); }

    /** The pictures of the pages after and before this one, without laying those pages out. */
    List<PictureCache.Key> near(Page page) {
        List<PictureCache.Key> found = new ArrayList<>();
        List<PageBreaker.Rows> rows = page.layout().rows();
        near(page.chunk().from + rows.get(rows.size() - 1).block() + 1, 1, found);
        near(page.start().block - 1, -1, found);
        return found;
    }

    private void near(int block, int step, List<PictureCache.Key> found) {
        int left = NEAR_PICTURES;
        for (int i = 0; i < NEAR_BLOCKS && left > 0 && block >= 0 && block < book.blocks.size(); i++, block += step) {
            if (book.blocks.get(block).kind != Block.IMAGE) continue;
            found.add(picture(block));
            left--;
        }
    }

    private StaticLayout layout(Block block) { return layout(block, width, fontPx, palette, locale); }

    /** Also for the font sample in the settings: it must look like the page on every firmware. */
    static StaticLayout layout(Block block, int width, int fontPx, Palette palette, Locale locale) {
        TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        paint.setColor(palette.text);
        paint.setTextLocale(locale);
        boolean bold = block.kind == Block.HEADING || block.kind == Block.SUBTITLE;
        // Typeface.create(DEFAULT, BOLD) stays regular with Samsung system fonts; an explicit weight works.
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? 700 : 400, block.kind == Block.EPIGRAPH));
        float scale = block.kind == Block.HEADING ? switch (block.level) {
            case 1 -> 1.3f;
            case 2 -> 1.15f;
            default -> 1f;
        } : 1f;
        paint.setTextSize(fontPx * scale);

        SpannableString text = new SpannableString(block.text);
        if (block.kind == Block.PARAGRAPH && text.length() > 0) {
            text.setSpan(new LeadingMarginSpan.Standard(Math.round(1.2f * fontPx), 0),
                    0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (int i = 0; i < block.styles.length; i += 3) {
            int style = block.styles[i + 2];
            text.setSpan(new StyleSpan(style), block.styles[i], block.styles[i + 1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        StaticLayout.Builder builder = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setIncludePad(false)
                .setUseLineSpacingFromFallbacks(true)
                .setLineSpacing(0, 1f);
        switch (block.kind) {
            case Block.PARAGRAPH -> builder.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
                    .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
            case Block.HEADING, Block.SUBTITLE -> builder.setAlignment(Layout.Alignment.ALIGN_CENTER);
            case Block.POEM -> builder.setIndents(new int[]{indent(2f * fontPx, 1, width)}, null);
            case Block.EPIGRAPH -> builder.setIndents(new int[]{indent(0.3f * width, 1, width)}, null);
            case Block.CITE -> {
                int margin = indent(1.5f * fontPx, 2, width);
                builder.setIndents(new int[]{margin}, new int[]{margin});
            }
        }
        return builder.build();
    }

    private static int indent(float pixels, int sides, int width) {
        return Math.min(Math.round(pixels), (width - 1) / sides);
    }

    final class Chunk implements PageBreaker.Lines {
        final int index, from;
        /** Null for a picture. */
        final StaticLayout[] layouts;
        final PictureCache.Key[] pictures;
        final List<PageBreaker.Page> pages;

        private Chunk(int index) {
            this.index = index;
            from = chunkStarts[index];
            layouts = new StaticLayout[chunkStarts[index + 1] - from];
            pictures = new PictureCache.Key[layouts.length];
            for (int i = 0; i < layouts.length; i++) {
                Block block = book.blocks.get(from + i);
                if (block.kind == Block.IMAGE) pictures[i] = picture(from + i);
                else layouts[i] = layout(block);
            }
            pages = PageBreaker.breakPages(this, height, this::heading);
        }

        boolean justified(int block) { return book.blocks.get(from + block).kind == Block.PARAGRAPH; }
        private boolean heading(int block) { return book.blocks.get(from + block).kind == Block.HEADING; }
        private int lineHeight(int block) { return layouts[block].getLineBottom(0); }
        int gapAfter(int block) { return heading(block) ? Math.round(lineHeight(block) * 0.5f) : 0; }

        int pictureGap() { return Pages.this.pictureGap(); }

        @Override public int blocks() { return layouts.length; }
        @Override public int lines(int block) { return layouts[block] == null ? 1 : layouts[block].getLineCount(); }
        @Override public int start(int block, int line) { return layouts[block] == null ? 0 : layouts[block].getLineStart(line); }
        @Override public int gapBefore(int block) { return heading(block) ? lineHeight(block) : 0; }

        @Override public int height(int block, int line) {
            StaticLayout l = layouts[block];
            if (l == null) return pictures[block].height() + 2 * pictureGap();
            int height = l.getLineBottom(line) - l.getLineTop(line);
            return line + 1 == l.getLineCount() ? height + gapAfter(block) : height;
        }
    }
}
