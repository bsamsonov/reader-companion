package com.bvs.readercompanion;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Saved words, one line per word and language: a word that is already there is not written again.
 * A Russian line has the seven columns of the header, as in the versions which had only Russian; any other language is an eighth.
 */
final class WordsTsv {
    private static final String HEADER = "word\tipa\ttranslation\texample\tsource\tadded\tstatus";
    private final File file;

    record Rows(List<Card> cards, int malformed) {}

    WordsTsv(File file) {
        this.file = file;
    }

    /** Appends a line with status new and adds the header to an empty file. */
    boolean add(Card card, LocalDate added) throws IOException {
        synchronized (WordsTsv.class) {
            if (contains(card.word, card.lang)) return false;
            String row = String.join("\t", clean(card.word), clean(card.ipa), clean(card.translation),
                    clean(card.example), clean(card.source), added.toString(), "new")
                    + (card.lang.equals(TargetLang.BUILT_IN) ? "" : "\t" + card.lang) + "\n";
            try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
                long length = out.length();
                String prefix = HEADER + "\n";
                if (length > 0) {
                    out.seek(length - 1);
                    prefix = out.read() == '\n' ? "" : "\n";
                }
                try {
                    out.write((prefix + row).getBytes(UTF_8));
                } catch (IOException e) {   // half a line could pass for a whole one, of another language
                    out.setLength(length);
                    throw e;
                }
            }
            return true;
        }
    }

    boolean contains(String word, String lang) throws IOException {
        String key = clean(word);
        try (BufferedReader in = open()) {
            String line;
            while ((line = in.readLine()) != null) {
                if (HEADER.equals(line)) continue;
                String[] columns = line.split("\t", -1);
                if (complete(columns) && key.equalsIgnoreCase(columns[0]) && lang.equals(lang(columns))) return true;
            }
        } catch (NoSuchFileException e) {
            return false;
        }
        return false;
    }

    Rows read() throws IOException {
        List<Card> cards = new ArrayList<>();
        int malformed = 0;
        // Read a complete snapshot while a word card may be appending to the same file.
        synchronized (WordsTsv.class) {
            try (BufferedReader in = open()) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (HEADER.equals(line)) continue;
                    String[] columns = line.split("\t", -1);
                    if (complete(columns)) {
                        cards.add(new Card(columns[0], columns[1], columns[2], columns[3], columns[4], lang(columns)));
                    } else malformed++;
                }
            } catch (NoSuchFileException ignored) {
                // No words have been saved yet.
            }
        }
        return new Rows(cards, malformed);
    }

    private static boolean complete(String[] columns) {
        return columns.length == 7 || columns.length == 8 && columns[7].matches("[a-z]{2,3}");
    }

    private static String lang(String[] columns) { return columns.length == 7 ? TargetLang.BUILT_IN : columns[7]; }

    private BufferedReader open() throws IOException {
        return new BufferedReader(new InputStreamReader(Files.newInputStream(file.toPath()), UTF_8));
    }

    private static String clean(String value) {
        return value == null ? "" : value.replaceAll("\\t|\\R", " ");
    }
}
