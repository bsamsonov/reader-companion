package com.bvs.readercompanion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.bvs.readercompanion.BooksTest.eq;
import static com.bvs.readercompanion.BooksTest.toc;

final class PicturesTest {
    private static File dir;

    public static void main(String[] args) {
        try {
            sizes();
            epub();
            onlyPictures();
            anchors();
            fb2();
            places();
            System.out.println("PicturesTest: ok");
        } catch (Exception | AssertionError error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void sizes() throws IOException {
        eq("300x200", size(png(300, 200)));
        eq("null", size(png(300, 2)));
        eq("null", size(png(100_000, 100_000)));
        eq("null", size(png(-1, 300)));
        eq("null", size(png(-1, 0x80000001)));   // the product does not fit in a long
        eq("null", size("not a picture, but a text which is long enough".getBytes(StandardCharsets.US_ASCII)));
        eq("null", size(new byte[0]));
        eq("320x240", size(little("GIF89a", 6, 320, 240)));
        eq("400x300", size(little("RIFF....WEBPVP8 ", 26, 400, 300)));
        ByteBuffer lossless = ByteBuffer.wrap(little("RIFF....WEBPVP8L", 26, 0, 0)).order(ByteOrder.LITTLE_ENDIAN);
        lossless.putInt(21, 499 | 599 << 14);
        eq("500x600", size(lossless.array()));
        ByteBuffer extended = ByteBuffer.wrap(little("RIFF....WEBPVP8X", 26, 0, 0)).order(ByteOrder.LITTLE_ENDIAN);
        extended.putInt(24, 699).putShort(27, (short) 799);
        eq("700x800", size(extended.array()));
        // A segment before the frame, a fill byte, then a progressive frame: height comes first.
        eq("640x480", size(bytes(0xff, 0xd8, 0xff, 0xe0, 0, 4, 1, 2, 0xff, 0xff, 0xc2, 0, 11, 8, 1, 0xe0, 2, 0x80)));
        eq("null", size(bytes(0xff, 0xd8, 0xff, 0xda, 0, 11, 8, 1, 0xe0, 2, 0x80)));
        eq("null", size(bytes(0xff, 0xd8, 0xff, 0xe0, 0, 0)));
    }

    private static void epub() throws IOException {
        byte[] bytes = zip("mimetype", "application/epub+zip", "book.opf", """
                        <package><metadata><dc:language>en</dc:language></metadata>
                        <manifest><item id="cover" href="text/cover.xhtml"/><item id="a" href="text/a.xhtml"/>
                        <item id="b" href="text/b.xhtml"/><item id="n" href="map.ncx"/></manifest>
                        <spine toc="n"><itemref idref="cover"/><itemref idref="a"/><itemref idref="b"/></spine></package>
                        """,
                "text/cover.xhtml", "<html><body><svg><title>x</title><image xlink:href='../img/big%20one.png'/></svg></body></html>",
                "text/a.xhtml", """
                        <html><head><title>a</title></head><body><div><img src="../img/big%20one.png"/></div>
                        <h1 id="one">One</h1>
                        <p><img src="../img/letter.png"/>nce upon <img src="../img/big%20one.png"/>a time<a id="next"></a></p>
                        <p>Second <img src="../img/letter.png"/>line</p>
                        <p><img src="../img/letter.png"/></p><p><img src="../img/none.png"/><img src="../img/broken.png"/>
                        <img src="http://example.org/x.png"/><img src="../../../img/letter.png"/>Third</p></body></html>
                        """,
                "text/b.xhtml", """
                        <html><body><h1><img src="../img/big%20one.png"/><br/>Two</h1>
                        <p><img src="../img/big%20one.png"/>Text<a id="end"/></p><p>End</p></body></html>
                        """,
                "map.ncx", """
                        <ncx><navMap><navPoint><navLabel><text>Cover</text></navLabel><content src="text/cover.xhtml"/></navPoint>
                        <navPoint><navLabel><text>One</text></navLabel><content src="text/a.xhtml#one"/></navPoint>
                        <navPoint><navLabel><text>Next</text></navLabel><content src="text/a.xhtml#next"/></navPoint>
                        <navPoint><navLabel><text>Two</text></navLabel><content src="text/b.xhtml"/></navPoint>
                        <navPoint><navLabel><text>End</text></navLabel><content src="text/b.xhtml#end"/></navPoint>
                        </navMap></ncx>
                        """,
                "img/big one.png", png(600, 800), "img/letter.png", png(90, 90), "img/broken.png", "nothing");
        Book book = open(bytes, "b.epub");
        eq(List.of("600x800", "600x800", "One", "nce upon a time", "600x800", "Second line", "90x90", "Third",
                "600x800", "Two", "600x800", "Text", "End"), blocks(book));
        eq(List.of("1:0:Cover", "1:1:One", "1:4:Next", "1:8:Two", "1:12:End"), toc(book));
        eq(2, dir.list().length);   // each picture once, broken ones removed

        Book text = Books.open(new ByteArrayInputStream(bytes), "b.epub");
        eq(List.of("One", "nce upon a time", "Second line", "Third", "Two", "Text", "End"), blocks(text));
        eq(List.of("1:0:One", "1:2:Next", "1:4:Two", "1:6:End"), toc(text));
        same(text, book);
    }

    private static void onlyPictures() throws IOException {
        Book book = open(zip("mimetype", "application/epub+zip", "book.opf", """
                        <package><metadata/><manifest><item id="a" href="a.xhtml"/><item id="n" href="n.ncx"/></manifest>
                        <spine toc="n"><itemref idref="a"/></spine></package>
                        """,
                "a.xhtml", "<html><body><p id='x'><img src='1.png'/></p><p id='y'><img src='1.png'/></p></body></html>",
                "n.ncx", "<ncx><navMap><navPoint><navLabel><text>Start</text></navLabel><content src='a.xhtml'/></navPoint>"
                        + "<navPoint><navLabel><text>Second</text></navLabel><content src='a.xhtml#y'/></navPoint></navMap></ncx>",
                "1.png", png(600, 800)), "c.epub");
        eq(List.of("600x800", "600x800"), blocks(book));
        eq(List.of("1:0:Start", "1:1:Second"), toc(book));
        eq("0:-2", book.save(new Position(0, 0)));
        eq(new Position(0, 0), book.restore("0:-2"));
        eq(new Position(1, 0), book.restore("0:0"));
    }

    /** Several pictures in one paragraph: each link goes to its own. */
    private static void anchors() throws IOException {
        StringBuilder links = new StringBuilder();
        for (String id : "a b c d e f g h".split(" ")) {
            links.append("<navPoint><navLabel><text>").append(id).append("</text></navLabel><content src='a.xhtml#").append(id)
                    .append("'/></navPoint>");
        }
        byte[] bytes = zip("mimetype", "application/epub+zip", "book.opf", """
                        <package><metadata/><manifest><item id="a" href="a.xhtml"/><item id="n" href="n.ncx"/></manifest>
                        <spine toc="n"><itemref idref="a"/></spine></package>
                        """,
                "a.xhtml", """
                        <html><body><p>Zero</p><p><img id="a" src="1.png"/><img id="b" src="2.png"/></p>
                        <p><img id="c" src="1.png"/><img id="d" src="s.png"/><img id="e" src="2.png"/><a id="f"/>Text
                        <img id="g" src="1.png"/><img id="h" src="2.png"/></p><p>End</p></body></html>
                        """,
                "n.ncx", "<ncx><navMap>" + links + "</navMap></ncx>",
                "1.png", png(600, 800), "2.png", png(601, 801), "s.png", png(90, 90));
        Book book = open(bytes, "d.epub");
        eq(List.of("Zero", "600x800", "601x801", "600x800", "601x801", "Text", "600x800", "601x801", "End"), blocks(book));
        eq(List.of("1:1:a", "1:2:b", "1:3:c", "1:4:d", "1:4:e", "1:5:f", "1:6:g", "1:7:h"), toc(book));
        same(Books.open(new ByteArrayInputStream(bytes), "d.epub"), book);
    }

    private static void fb2() throws IOException {
        String big = Base64.getMimeEncoder().encodeToString(png(600, 800)).replace("\r\n", "&#13;\n");
        String small = Base64.getEncoder().withoutPadding().encodeToString(Arrays.copyOf(png(90, 90), 31));
        byte[] bytes = ("""
                <FictionBook xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><book-title>T</book-title>
                <coverpage><image l:href="#big"/></coverpage><lang>en</lang></title-info></description><body>
                <image l:href="#none"/><section><title><image l:href="#big"/><p>One</p></title><empty-line/><image l:href="#big"/><empty-line/>
                <p>Text <image l:href="#small"/>here <image l:href="#big"/>and there</p><image l:href="#small"/></section>
                <section><title><p>Two</p></title><p>End</p><image l:href="http://example.org/1.png"/></section></body>
                <body name="notes"><image l:href="#unused"/></body>
                <binary id="unused">AAAA</binary><binary id="big" content-type="image/png">
                """ + big + "</binary><binary id=\"small\"><![CDATA[" + small + "]]></binary><binary id=\"big\">AAAA</binary>"
                + "<binary id=\"none\"><![CDATA[bad ] ]] > </binary><body><p>Garbage</p></body>]]]></binary></FictionBook>")
                .getBytes(StandardCharsets.UTF_8);
        Book book = open(bytes, "b.fb2");
        eq(List.of("600x800", "600x800", "One", "", "600x800", "Text here and there", "600x800", "90x90", "Two", "End"), blocks(book));
        eq(List.of("1:1:One", "1:8:Two"), toc(book));
        eq(2, dir.list().length);
        eq(true, Arrays.equals(png(600, 800), Files.readAllBytes(book.blocks.get(0).picture.file().toPath())));
        eq(31L, book.blocks.get(7).picture.file().length());
        same(Books.open(new ByteArrayInputStream(bytes), "b.fb2"), book);
    }

    private static void places() throws IOException {
        List<Block> blocks = new ArrayList<>();
        Picture picture = new Picture(new File("x"), 600, 800);
        for (String text : "* a * * b c *".split(" ")) {
            blocks.add(text.equals("*") ? new Block(picture) : new Block(Block.PARAGRAPH, 0, text, new int[0]));
        }
        Book book = new Book("", "", "en", blocks, List.of());
        String[] saved = {"0:-1", "0:0", "1:-2", "1:-1", "1:0", "2:0", "3:-1"};
        for (int i = 0; i < saved.length; i++) {
            eq(saved[i], book.save(new Position(i, 0)));
            eq(new Position(i, 0), book.restore(saved[i]));
        }
        eq("2:7", book.save(new Position(5, 7)));
        eq(new Position(5, 7), book.restore("2:7"));
        eq(new Position(2, 0), book.restore("1:-9"));     // more pictures than there are now
        eq(new Position(5, 0), book.restore("2:-1"));     // none there now
        eq(new Position(6, 5), book.restore("9:5"));
        eq(new Position(1, 0), book.restore("-4:0"));
        for (String broken : List.of("", ":", "1", "a:b", "1:", ":1", "99999999999:0")) eq(null, book.restore(broken));
        eq(new Position(0, 0), new Book("", "", "en", List.of(), List.of()).restore("0:0"));
    }

    /** The text must have the same numbers with pictures and without them: saved places depend on it. */
    private static void same(Book text, Book pictures) {
        int at = 0;
        for (Block block : pictures.blocks) {
            if (block.kind == Block.IMAGE) continue;
            Block expected = text.blocks.get(at++);
            eq(expected.kind + expected.text, block.kind + block.text);
        }
        eq(text.blocks.size(), at);
    }

    private static Book open(byte[] bytes, String name) throws IOException {
        dir = Files.createTempDirectory("pictures-test").toFile();
        Book book = Books.open(new ByteArrayInputStream(bytes), name, dir);
        for (File file : dir.listFiles()) file.deleteOnExit();
        return book;
    }

    private static List<String> blocks(Book book) {
        return book.blocks.stream().map(b -> b.kind == Block.IMAGE ? b.picture.width() + "x" + b.picture.height() : b.text).toList();
    }

    private static String size(byte[] bytes) throws IOException {
        File file = File.createTempFile("picture", "");
        try {
            Files.write(file.toPath(), bytes);
            Picture picture = Picture.read(file);
            return picture == null ? "null" : picture.width() + "x" + picture.height();
        } finally {
            file.delete();
        }
    }

    private static byte[] png(int width, int height) {
        return ByteBuffer.allocate(40).putInt(0x89504e47).putInt(0x0d0a1a0a).putInt(13).putInt(0x49484452)
                .putInt(width).putInt(height).array();
    }

    private static byte[] little(String start, int at, int width, int height) {
        ByteBuffer bytes = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN).put(start.getBytes(StandardCharsets.US_ASCII));
        return bytes.putShort(at, (short) width).putShort(at + 2, (short) height).array();
    }

    private static byte[] bytes(int... values) {
        byte[] bytes = new byte[40];
        for (int i = 0; i < values.length; i++) bytes[i] = (byte) values[i];
        return bytes;
    }

    private static byte[] zip(Object... entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < entries.length; i += 2) {
                zip.putNextEntry(new ZipEntry((String) entries[i]));
                zip.write(entries[i + 1] instanceof String text ? text.getBytes(StandardCharsets.UTF_8) : (byte[]) entries[i + 1]);
            }
        }
        return out.toByteArray();
    }
}
