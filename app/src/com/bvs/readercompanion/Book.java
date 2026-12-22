package com.bvs.readercompanion;

import java.util.List;

final class Book {
    final String title, author, lang;
    final List<Block> blocks;
    final List<TocEntry> toc;

    Book(String title, String author, String lang, List<Block> blocks, List<TocEntry> toc) {
        this.title = title;
        this.author = author;
        this.lang = lang;
        this.blocks = List.of(blocks.toArray(new Block[0]));
        this.toc = List.of(toc.toArray(new TocEntry[0]));
    }

    /**
     * A place as text to keep: the number of the text blocks before it, pictures not counted, and the offset in the text. So a
     * place saved by a version without pictures stays right. A picture is "N:-k": k pictures before the text block N.
     */
    String save(Position position) {
        int text = 0;
        for (int i = 0; i < position.block; i++) if (blocks.get(i).kind != Block.IMAGE) text++;
        int pictures = 0;
        for (int i = position.block; i < blocks.size() && blocks.get(i).kind == Block.IMAGE; i++) pictures++;
        return text + ":" + (pictures > 0 ? -pictures : position.offset);
    }

    /** The place from {@link #save}, null if the value is not a place. */
    Position restore(String value) {
        int split = value.indexOf(':'), number, offset;
        try {
            number = Integer.parseInt(value.substring(0, Math.max(0, split)));
            offset = Integer.parseInt(value.substring(split + 1));
        } catch (NumberFormatException error) {
            return null;
        }
        int block = 0, text = 0;
        while (block < blocks.size() && (blocks.get(block).kind == Block.IMAGE || text++ < number)) block++;
        if (offset >= 0) return new Position(Math.min(block, Math.max(0, blocks.size() - 1)), offset);
        // There may be fewer pictures than before: some did not fit in the storage.
        while (offset < 0 && block > 0 && blocks.get(block - 1).kind == Block.IMAGE) {
            block--;
            offset++;
        }
        return new Position(Math.min(block, Math.max(0, blocks.size() - 1)), 0);
    }
}
