package com.bvs.readercompanion;

import java.io.File;
import java.util.Locale;

final class BookDump {
    private static final String[] KINDS = {
            "PARAGRAPH", "HEADING", "SUBTITLE", "POEM", "EPIGRAPH", "CITE", "EMPTY"
    };

    public static void main(String[] args) throws Exception {
        for (String path : args) {
            File file = new File(path);
            Books.Format format = Books.format(file);
            long start = System.nanoTime();
            Book book = Books.open(file);
            double ms = (System.nanoTime() - start) / 1_000_000.0;
            System.out.printf(Locale.ROOT, "%s | %s | %.1f ms%n", file.getName(), format, ms);
            System.out.printf("title=%s | author=%s | lang=%s%n", book.title, book.author, book.lang);
            int[] kinds = new int[KINDS.length];
            int styles = 0;
            for (Block block : book.blocks) {
                kinds[block.kind]++;
                styles += block.styles.length / 3;
            }
            System.out.printf("blocks=%d", book.blocks.size());
            for (int i = 0; i < kinds.length; i++) System.out.printf(" %s=%d", KINDS[i], kinds[i]);
            System.out.printf(" | styles=%d%n", styles);
            System.out.printf("toc=%d%n", book.toc.size());
            for (TocEntry entry : book.toc.subList(0, Math.min(30, book.toc.size()))) {
                System.out.printf("%s%s [block %d]%n", "  ".repeat(entry.level - 1), entry.title, entry.block);
            }
            int first = Math.min(5, book.blocks.size());
            for (int i = 0; i < first; i++) printBlock(i, book.blocks.get(i));
            for (int i = Math.max(first, book.blocks.size() - 3); i < book.blocks.size(); i++) {
                printBlock(i, book.blocks.get(i));
            }
            System.out.println();
        }
    }

    private static void printBlock(int index, Block block) {
        String text = block.text;
        if (text.codePointCount(0, text.length()) > 100) text = text.substring(0, text.offsetByCodePoints(0, 99)) + "…";
        System.out.printf("[%d] %s %s%n", index, KINDS[block.kind], text);
    }
}
