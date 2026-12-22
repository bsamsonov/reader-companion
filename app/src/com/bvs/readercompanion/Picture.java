package com.bvs.readercompanion;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** A picture of the open book: a file in the cache and its size in pixels. */
record Picture(File file, int width, int height) {
    private static final long MAX_PIXELS = 100_000_000;

    /** Next to text a picture this small is a decorated first letter or a sign, not an illustration. */
    boolean small() { return height < 48 || (width < 160 && height < 160); }

    /** The picture in the file, or null if the file is not a png, jpeg, gif or webp of a reasonable size. */
    static Picture read(File file) throws IOException {
        long[] size;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            size = size(in);
        }
        // Lines and dots of a few pixels are spacers.
        if (size == null || size[0] < 8 || size[1] < 8 || size[0] > MAX_PIXELS / size[1]) return null;
        return new Picture(file, (int) size[0], (int) size[1]);
    }

    private static long[] size(RandomAccessFile in) throws IOException {
        byte[] head = new byte[30];
        int length = 0, count;
        while (length < head.length && (count = in.read(head, length, head.length - length)) > 0) length += count;
        if (length < head.length) return null;
        if (big(head, 0) == 0x89504e47 && big(head, 12) == 0x49484452) {   // PNG, IHDR
            return new long[] {big(head, 16) & 0xffffffffL, big(head, 20) & 0xffffffffL};
        }
        if (big(head, 0) == 0x47494638) return new long[] {little(head, 6, 2), little(head, 8, 2)};   // GIF8
        if (big(head, 0) == 0x52494646 && big(head, 8) == 0x57454250) {    // RIFF, WEBP
            return switch (big(head, 12)) {
                case 0x56503820 -> new long[] {little(head, 26, 2) & 0x3fff, little(head, 28, 2) & 0x3fff};   // "VP8 "
                case 0x5650384c -> {                                       // VP8L: 14 bits each
                    long bits = little(head, 21, 4);
                    yield new long[] {(bits & 0x3fff) + 1, (bits >> 14 & 0x3fff) + 1};
                }
                case 0x56503858 -> new long[] {little(head, 24, 3) + 1, little(head, 27, 3) + 1};             // VP8X
                default -> null;
            };
        }
        return (head[0] & 255) == 0xff && (head[1] & 255) == 0xd8 ? jpeg(in) : null;
    }

    private static long[] jpeg(RandomAccessFile in) throws IOException {
        long at = 2, end = in.length();
        while (at + 9 <= end) {
            in.seek(at);
            if (in.read() != 0xff) return null;
            int marker = in.read();
            if (marker == 0xff) {            // a fill byte
                at++;
                continue;
            }
            if (marker == 0x01 || (marker >= 0xd0 && marker <= 0xd8)) {   // no length
                at += 2;
                continue;
            }
            if (marker == 0xd9 || marker == 0xda) return null;            // the image data began without a frame
            int length = in.readUnsignedShort();
            if (marker >= 0xc0 && marker <= 0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc) {
                in.read();                   // bits per sample
                long height = in.readUnsignedShort();
                return new long[] {in.readUnsignedShort(), height};
            }
            if (length < 2) return null;
            at += 2 + length;
        }
        return null;
    }

    private static int big(byte[] bytes, int at) {
        return (bytes[at] & 255) << 24 | (bytes[at + 1] & 255) << 16 | (bytes[at + 2] & 255) << 8 | bytes[at + 3] & 255;
    }

    private static long little(byte[] bytes, int at, int count) {
        long value = 0;
        for (int i = count - 1; i >= 0; i--) value = value << 8 | bytes[at + i] & 255;
        return value;
    }
}
