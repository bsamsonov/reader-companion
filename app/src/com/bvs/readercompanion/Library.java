package com.bvs.readercompanion;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Library {
    private Library() {}

    record Entry(String uri, String name, long size, long modified, String title, String author, long opened) {
        String displayTitle() { return Whitespace.isBlank(title) ? name : title; }

        Entry withMetadata(String title, String author) {
            return new Entry(uri, name, size, modified, title, author, opened);
        }

        Entry withOpened(long time) {
            return new Entry(uri, name, size, modified, title, author, time);
        }
    }

    /** The key of the reading position in the "positions" preferences: a moved book keeps it, a new file in its place does not. */
    static String positionKey(long size, String name) { return "book:" + size + ":" + name; }

    /** The key of the percent read, 0..100, in the same place. */
    static String percentKey(long size, String name) { return "percent:" + size + ":" + name; }

    static boolean supported(String name) { return Books.supported(name); }

    /**
     * The second line of a book in the list: the author. The name of the file only tells apart books of one title; without
     * a title it is the title already.
     */
    static String details(Entry entry, List<Entry> entries) {
        String author = Whitespace.isBlank(entry.author()) ? "" : entry.author();
        if (!Whitespace.isBlank(entry.title())) {
            String title = Whitespace.strip(entry.displayTitle());
            for (Entry other : entries) {
                if (!entry.uri().equals(other.uri()) && title.equalsIgnoreCase(Whitespace.strip(other.displayTitle()))) {
                    return author.isEmpty() ? entry.name() : author + " · " + entry.name();
                }
            }
        }
        return author;
    }

    static Comparator<Entry> order() {
        Collator titles = Collator.getInstance();
        titles.setStrength(Collator.SECONDARY);
        return Comparator.comparingLong(Entry::opened).reversed()
                .thenComparing(Entry::displayTitle, titles);
    }

    /** The books with every word of the query in the title, the author or the file name; the current one first. */
    static List<Entry> visible(List<Entry> sorted, String current, String query) {
        String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Entry> result = new ArrayList<>();
        for (Entry entry : sorted) {
            String text = (entry.title() + "\n" + entry.author() + "\n" + entry.name()).toLowerCase(Locale.ROOT);
            boolean found = true;
            for (String word : words) found &= text.contains(word);
            if (!found) continue;
            if (entry.uri().equals(current)) result.add(0, entry); else result.add(entry);
        }
        return result;
    }

    static Entry lookup(Map<String, Entry> cache, Entry file) {
        Entry cached = cache.get(file.uri());
        if (cached == null || cached.size() != file.size() || cached.modified() != file.modified()) return null;
        return file.withMetadata(cached.title(), cached.author());
    }

    // Rows store uri, name, size, modified, title, author and opened in that order.
    static Map<String, Entry> read(Path path) throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(path)) {
            for (String row; (row = reader.readLine()) != null;) {
                String[] fields = row.split("\t", -1);
                if (fields.length != 7) continue;
                try {
                    Entry entry = new Entry(unescape(fields[0]), unescape(fields[1]), Long.parseLong(fields[2]),
                            Long.parseLong(fields[3]), unescape(fields[4]), unescape(fields[5]), Long.parseLong(fields[6]));
                    entries.put(entry.uri(), entry);
                } catch (NumberFormatException ignored) {
                    // Ignore a damaged row and recover its metadata on the next scan.
                }
            }
        } catch (NoSuchFileException ignored) {
            // The first scan starts with an empty cache.
        }
        return entries;
    }

    static void write(Path path, Collection<Entry> entries) throws IOException {
        Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), "library-", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp)) {
                for (Entry entry : entries) {
                    writer.write(String.join("\t", escape(entry.uri()), escape(entry.name()), Long.toString(entry.size()),
                            Long.toString(entry.modified()), escape(entry.title()), escape(entry.author()),
                            Long.toString(entry.opened())));
                    writer.newLine();
                }
            }
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n");
    }

    private static String unescape(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                c = switch (value.charAt(++i)) {
                    case 't' -> '\t';
                    case 'r' -> '\r';
                    case 'n' -> '\n';
                    default -> value.charAt(i);
                };
            }
            result.append(c);
        }
        return result.toString();
    }
}
