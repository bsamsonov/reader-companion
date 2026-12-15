package com.bvs.readercompanion;

final class TocEntry {
    final String title;
    final int level, block;

    TocEntry(String title, int level, int block) {
        this.title = title;
        this.level = level;
        this.block = block;
    }
}
