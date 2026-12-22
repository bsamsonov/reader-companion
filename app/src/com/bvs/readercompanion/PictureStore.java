package com.bvs.readercompanion;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Writes the pictures of one book into its folder. The files get numbers of our own: names inside books are not trusted.
 * A picture that is broken or does not fit is left out, the book opens without it.
 */
final class PictureStore {
    private static final long MAX_FILE = 64L << 20, MAX_TOTAL = 512L << 20, MIN_FREE = 64L << 20;

    private final File dir;
    /** By the name inside the book; null for those which could not be read. */
    private final Map<String, Picture> pictures = new HashMap<>();
    private int files;
    private long total;

    PictureStore(File dir) { this.dir = dir; }

    boolean tried(String name) { return pictures.containsKey(name); }

    Picture get(String name) { return pictures.get(name); }

    /** The caller closes the stream. */
    Picture save(String name, InputStream in) {
        Output out = new Output(name);
        byte[] buffer = new byte[16384];
        try {
            int count;
            while (!out.failed && (count = in.read(buffer)) != -1) out.write(buffer, count);
        } catch (IOException broken) {
            out.failed = true;
        }
        return out.finish();
    }

    /** Takes base64 text char by char, so the text of a large picture is never in memory. */
    Markup.Raw base64(String name) {
        return new Markup.Raw() {
            private final Output out = new Output(name);
            private final byte[] bytes = new byte[12288];
            private int length, bits, digits;
            private boolean entity;

            @Override public void put(char c) {
                if (out.failed) return;
                if (entity || c == '&') {      // a line end written as &#13;
                    entity = c != ';';
                    return;
                }
                int value = c >= 'A' && c <= 'Z' ? c - 'A' : c >= 'a' && c <= 'z' ? c - 'a' + 26
                        : c >= '0' && c <= '9' ? c - '0' + 52 : c == '+' ? 62 : c == '/' ? 63 : -1;
                if (value < 0) return;
                bits = bits << 6 | value;
                if (++digits < 4) return;
                add(bits >> 16);
                add(bits >> 8);
                add(bits);
                bits = digits = 0;
            }

            private void add(int value) {
                bytes[length++] = (byte) value;
                if (length == bytes.length) flush();
            }

            private void flush() {
                out.write(bytes, length);
                length = 0;
            }

            @Override public void end() {
                if (digits > 1) add(bits << 6 * (4 - digits) >> 16);
                if (digits > 2) add(bits << 6 * (4 - digits) >> 8);
                flush();
                out.finish();
            }
        };
    }

    private final class Output {
        private final String name;
        private final File file = new File(dir, Integer.toString(files++));
        private OutputStream out;
        private long size;
        boolean failed;

        Output(String name) {
            this.name = name;
            try {
                if (total >= MAX_TOTAL || dir.getUsableSpace() < MIN_FREE) failed = true;
                else out = new BufferedOutputStream(new FileOutputStream(file), 32768);
            } catch (IOException error) {
                failed = true;
            }
        }

        void write(byte[] bytes, int length) {
            if (failed) return;
            size += length;
            if (size > MAX_FILE) {
                failed = true;
                return;
            }
            try {
                out.write(bytes, 0, length);
            } catch (IOException error) {
                failed = true;
            }
        }

        Picture finish() {
            Picture picture = null;
            try {
                if (out != null) out.close();
                if (!failed) picture = Picture.read(file);
            } catch (IOException error) {
                picture = null;
            }
            if (picture == null) file.delete();
            else total += size;
            pictures.put(name, picture);
            return picture;
        }
    }
}
