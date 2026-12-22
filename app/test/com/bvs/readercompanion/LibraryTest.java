package com.bvs.readercompanion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.bvs.readercompanion.BooksTest.eq;

final class LibraryTest {
    public static void main(String[] args) throws IOException {
        supportedNames();
        cache();
        sort();
        search();
        details();
        eq("percent:content://books/1", Library.percentKey("content://books/1"));
        System.out.println("LibraryTest: OK");
    }

    private static void supportedNames() {
        for (String name : List.of("x.EPUB", "x.Fb2", "x.FB2.ZIP", "x.ZiP", "x.TXT", "x.HTML", "x.HtM")) {
            eq(true, Library.supported(name));
        }
        for (String name : List.of("", "readme", "book.pdf", "book.epub.bak", "zip")) {
            eq(false, Library.supported(name));
        }
        eq(false, Library.supported(null));
    }

    private static void cache() throws IOException {
        Path directory = Files.createTempDirectory("library-test");
        Path file = directory.resolve("library.tsv");
        String uri = "content://books/tree\\part\t1";
        Library.Entry saved = new Library.Entry(uri, "name\rbook.txt", 500, 900,
                "Глава\t1\r\nГлава 2", "A\\n B\\t C\\", 100);
        Library.Entry empty = new Library.Entry("content://books/2", "empty.txt", -1, -1, "", "", 0);
        try {
            eq(Map.of(), Library.read(file));
            Library.write(file, List.of(saved, empty));
            eq(2, Files.readAllLines(file).size());
            Map<String, Library.Entry> cache = Library.read(file);
            eq(Map.of(uri, saved, empty.uri(), empty), cache);

            Library.Entry current = new Library.Entry(uri, "renamed.txt", 500, 900, "", "", 101);
            eq(current.withMetadata(saved.title(), saved.author()), Library.lookup(cache, current));
            eq(null, Library.lookup(cache, new Library.Entry(uri, current.name(), 501, 900, "", "", 101)));
            eq(null, Library.lookup(cache, new Library.Entry(uri, current.name(), 500, 901, "", "", 101)));
            eq(null, Library.lookup(cache, new Library.Entry("content://books/other", current.name(), 500, 900, "", "", 101)));

            Library.write(file, List.of(empty));
            eq(Map.of(empty.uri(), empty), Library.read(file));
        } finally {
            Files.deleteIfExists(file);
            Files.delete(directory);
        }
    }

    private static void sort() {
        Library.Entry unreadZ = book("z.txt", "Zebra", 0);
        Library.Entry unreadA = book("zeta.txt", "alpha", 0);
        Library.Entry unreadB = book("Beta.txt", "", 0);
        Library.Entry earlier = book("a.txt", "Alpha", 10);
        Library.Entry latest = book("l.txt", "Zulu", 20);
        Library.Entry latestFirst = book("t.txt", "Top", 20);
        List<Library.Entry> books = new ArrayList<>(List.of(unreadZ, unreadA, earlier, unreadB, latest, latestFirst));
        books.sort(Library.order());
        eq(List.of(latestFirst, latest, earlier, unreadA, unreadB, unreadZ), books);
        eq(0, Library.order().compare(unreadA, book("upper.txt", "ALPHA", 0)));
    }

    private static void search() {
        Library.Entry holmes = new Library.Entry("content://books/1", "sherlock.epub", 5, 1, "The Adventures", "Arthur Conan Doyle", 20);
        Library.Entry rhapsody = new Library.Entry("content://books/2", "r.fb2", 5, 1, "Рапсодия", "", 10);
        List<Library.Entry> books = List.of(holmes, rhapsody);
        eq(books, Library.visible(books, null, ""));
        eq(books, Library.visible(books, holmes.uri(), "  "));
        eq(List.of(rhapsody, holmes), Library.visible(books, rhapsody.uri(), ""));
        eq(List.of(holmes), Library.visible(books, rhapsody.uri(), " doyle  ADVENTURES "));
        eq(List.of(holmes), Library.visible(books, null, "sherlock"));
        eq(List.of(rhapsody), Library.visible(books, null, "рапс"));
        eq(List.of(), Library.visible(books, holmes.uri(), "doyle dracula"));
    }

    private static void details() {
        Library.Entry first = book("first.epub", "The Book", 0).withMetadata("The Book", "An Author");
        Library.Entry second = book("second.fb2", "  the BOOK ", 0);
        Library.Entry unnamed = book("unnamed.txt", " \t", 0);
        Library.Entry other = book("other.txt", "unnamed.txt", 0);
        eq("An Author", Library.details(first, List.of(first, unnamed, other)));
        eq("", Library.details(second, List.of(second)));

        List<Library.Entry> books = List.of(first, second, unnamed, other);
        eq("An Author · first.epub", Library.details(first, books));
        eq("second.fb2", Library.details(second, books));
        eq("", Library.details(unnamed, books));
        eq("An Author", Library.details(unnamed.withMetadata("", "An Author"), books));
        eq("other.txt", Library.details(other, books));
    }

    private static Library.Entry book(String name, String title, long opened) {
        return new Library.Entry("content://books/" + name, name, 5, 1, title, "", opened);
    }
}
