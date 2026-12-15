package com.bvs.readercompanion;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.bvs.readercompanion.BooksTest.eq;

final class PageBreakerTest {
    private record BlockLines(int gap, int[] heights) {}

    public static void main(String[] args) {
        wholeLinesAndGaps();
        headingMovesWithFollowingLine();
        tallHeadingKeepsItsLastLine();
        oversizedLinesStandAlone();
        stableBoundaries();
        System.out.println("PageBreakerTest: ok");
    }

    private static void wholeLinesAndGaps() {
        List<PageBreaker.Page> actual = pages(20, Set.of(), block(50, 7), block(6, 7, 5, 9), block(17, 6));
        eq(List.of(
                page(0, 0, rows(0, 0, 1), rows(1, 0, 1)),
                page(1, 1, rows(1, 1, 2)),
                page(2, 0, rows(2, 0, 1))), actual);
        eq(List.of(page(0, 0, rows(0, 0, 1), rows(1, 0, 1))),
                pages(20, Set.of(), block(30, 10), block(0, 10)));
        eq(List.of(), pages(20, Set.of()));
    }

    private static void headingMovesWithFollowingLine() {
        eq(List.of(
                page(0, 0, rows(0, 0, 1)),
                page(1, 0, rows(1, 0, 2), rows(2, 0, 1)),
                page(2, 1, rows(2, 1, 1))),
                pages(20, Set.of(1), block(0, 7), block(2, 5, 5), block(3, 7, 6)));
    }

    private static void tallHeadingKeepsItsLastLine() {
        eq(List.of(
                page(0, 0, rows(0, 0, 1)),
                page(0, 1, rows(0, 1, 1), rows(1, 0, 1))),
                pages(20, Set.of(0), block(10, 10, 10), block(0, 8)));
        eq(List.of(page(0, 0, rows(0, 0, 1)), page(1, 0, rows(1, 0, 1))),
                pages(20, Set.of(0), block(0, 15), block(0, 10)));
        eq(List.of(page(0, 0, rows(0, 0, 1))), pages(20, Set.of(0), block(5, 10)));
    }

    private static void oversizedLinesStandAlone() {
        eq(List.of(
                page(0, 0, rows(0, 0, 1)),
                page(1, 0, rows(1, 0, 1)),
                page(1, 1, rows(1, 1, 1)),
                page(1, 2, rows(1, 2, 1))),
                pages(20, Set.of(), block(0, 3), block(4, 21, 40, 4)));
    }

    /** What Pages relies on: the page found from any place of a forward pass is that page, and the one before it. */
    private static void stableBoundaries() {
        BlockLines[] chunk = {block(0, 7, 4, 6, 19, 8), block(6, 13, 5), block(5, 4, 6), block(0, 30),
                block(2, 3, 3, 3, 3, 3, 3, 3, 3), block(4, 9, 9)};
        Set<Integer> headings = Set.of(1, 5);
        for (int height = 5; height <= 60; height++) {
            List<PageBreaker.Page> forward = pages(height, headings, chunk);
            List<PageBreaker.Page> reopened = pages(height, headings, chunk);   // the chunk is built anew
            int line = 0;
            int block = 0;
            for (int i = 0; i < forward.size(); i++) {
                List<Position> places = new ArrayList<>();
                for (PageBreaker.Rows rows : forward.get(i).rows()) {
                    for (int n = 0; n < rows.lineCount(); n++) {
                        // Every line of the chunk is on exactly one page, in order.
                        eq(block, rows.block());
                        eq(line, rows.firstLine() + n);
                        places.add(new Position(block, line * 17));
                        places.add(new Position(block, line * 17 + 16));
                        if (++line == chunk[block].heights().length) {
                            line = 0;
                            block++;
                        }
                    }
                }
                eq(i, PageBreaker.pageOf(reopened, places.get(places.size() / 2)));
                for (Position place : places) eq(i, PageBreaker.pageOf(reopened, place));
                if (i + 1 < forward.size()) {
                    int next = PageBreaker.pageOf(reopened, forward.get(i + 1).start());
                    eq(forward.get(i), reopened.get(next - 1));
                }
            }
            eq(chunk.length, block);
        }
    }

    private static BlockLines block(int gap, int... heights) { return new BlockLines(gap, heights); }
    private static PageBreaker.Rows rows(int block, int start, int count) {
        return new PageBreaker.Rows(block, start, count);
    }

    private static PageBreaker.Page page(int block, int line, PageBreaker.Rows... rows) {
        return new PageBreaker.Page(new Position(block, line * 17), List.of(rows));
    }

    private static List<PageBreaker.Page> pages(int height, Set<Integer> headings, BlockLines... blocks) {
        return PageBreaker.breakPages(new PageBreaker.Lines() {
            @Override public int blocks() { return blocks.length; }
            @Override public int lines(int block) { return blocks[block].heights().length; }
            @Override public int height(int block, int line) { return blocks[block].heights()[line]; }
            @Override public int start(int block, int line) { return line * 17; }
            @Override public int gapBefore(int block) { return blocks[block].gap(); }
        }, height, headings::contains);
    }
}
