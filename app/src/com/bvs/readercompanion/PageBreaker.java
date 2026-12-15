package com.bvs.readercompanion;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** Breaks one chunk from its beginning. All block indices here are local to that chunk. */
final class PageBreaker {
    interface Lines {
        int blocks();
        int lines(int block);
        int height(int block, int line);
        int start(int block, int line);
        int gapBefore(int block);
    }

    record Rows(int block, int firstLine, int lineCount) {}
    record Page(Position start, List<Rows> rows) {}

    private PageBreaker() {}

    static List<Page> breakPages(Lines lines, int pageHeight, IntPredicate heading) {
        List<Page> pages = new ArrayList<>();
        List<Rows> rows = new ArrayList<>();
        long remaining = pageHeight;
        for (int block = 0; block < lines.blocks(); block++) {
            int count = lines.lines(block);
            long nextLine = heading.test(block) && block + 1 < lines.blocks()
                    ? (long) lines.gapBefore(block + 1) + lines.height(block + 1, 0) : 0;
            long headingAndNext = nextLine;
            if (nextLine > 0) {
                for (int line = 0; line < count; line++) headingAndNext += lines.height(block, line);
            }

            int first = 0;
            for (int line = 0; line < count; line++) {
                int height = lines.height(block, line);
                int gap = line == 0 && !rows.isEmpty() ? lines.gapBefore(block) : 0;
                long needed = height;
                // Keep a whole heading with the next line when they fit on an empty page.
                // For an unusually long heading, try to keep at least its last line with the next.
                if (line == 0 && headingAndNext > 0 && headingAndNext <= pageHeight) {
                    needed = headingAndNext;
                } else if (line == count - 1 && height + nextLine <= pageHeight) {
                    needed += nextLine;
                }
                if (needed + gap > remaining && (!rows.isEmpty() || line > first)) {
                    if (line > first) rows.add(new Rows(block, first, line - first));
                    pages.add(page(lines, rows));
                    rows = new ArrayList<>();
                    remaining = pageHeight;
                    first = line;
                    gap = 0;
                }
                // Even a line taller than the viewport consumes one page and advances the break.
                remaining = Math.max(0, remaining - height - gap);
            }
            if (count > first) rows.add(new Rows(block, first, count - first));
        }
        if (!rows.isEmpty()) pages.add(page(lines, rows));
        return List.of(pages.toArray(new Page[0]));
    }

    /** Index of the page which holds the position: the last one that starts not after it. */
    static int pageOf(List<Page> pages, Position position) {
        int low = 0;
        int high = pages.size();
        while (low + 1 < high) {
            int middle = (low + high) / 2;
            if (pages.get(middle).start().compareTo(position) <= 0) low = middle;
            else high = middle;
        }
        return low;
    }

    private static Page page(Lines lines, List<Rows> rows) {
        Rows first = rows.get(0);
        return new Page(new Position(first.block(), lines.start(first.block(), first.firstLine())),
                List.of(rows.toArray(new Rows[0])));
    }
}
