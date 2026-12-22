package com.bvs.readercompanion;

final class Block {
    static final int PARAGRAPH = 0, HEADING = 1, SUBTITLE = 2, POEM = 3,
            EPIGRAPH = 4, CITE = 5, EMPTY = 6, IMAGE = 7;
    static final int BOLD = 1, ITALIC = 2;

    final int kind, level;
    final String text;
    final int[] styles;
    /** Of an IMAGE block, null in the others. */
    final Picture picture;

    Block(int kind, int level, String text, int[] styles) {
        this.kind = kind;
        this.level = level;
        this.text = text;
        this.styles = styles;
        picture = null;
    }

    Block(Picture picture) {
        kind = IMAGE;
        level = 0;
        text = "";
        styles = new int[0];
        this.picture = picture;
    }
}
