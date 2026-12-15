package com.bvs.readercompanion;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.bvs.readercompanion.BooksTest.eq;

/** The user guide (app/guide, zipped into assets/guide.epub by the build) opens as a book with a table of contents. */
public final class GuideTest {
    public static void main(String[] args) {
        try {
            Path root = Path.of("guide");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                zip.putNextEntry(new ZipEntry("mimetype"));
                zip.write(Files.readAllBytes(root.resolve("mimetype")));
                zip.closeEntry();
                try (var files = Files.walk(root)) {
                    for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                        String name = root.relativize(file).toString().replace('\\', '/');
                        if (name.equals("mimetype")) continue;
                        zip.putNextEntry(new ZipEntry(name));
                        zip.write(Files.readAllBytes(file));
                        zip.closeEntry();
                    }
                }
            }
            Book book = BooksTest.open(bytes.toByteArray(), "guide.epub");
            eq("Reader Companion: User guide", book.title);
            eq("en", book.lang);
            List<String> titles = book.toc.stream().map(entry -> entry.title).toList();
            eq(List.of("Opening your books", "Turning pages", "Translating a word", "Brightness", "Contents", "Settings",
                    "Privacy"), titles);
            System.out.println("GuideTest: ok");
        } catch (IOException | AssertionError error) {
            error.printStackTrace();
            System.exit(1);
        }
    }
}
