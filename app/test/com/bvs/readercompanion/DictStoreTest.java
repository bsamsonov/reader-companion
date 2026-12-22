package com.bvs.readercompanion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;

final class DictStoreTest {
    private static final String OLD = "dog\tdog\tnoun\t\tHund\n";
    private static final String NEW = "dog\tdog\tnoun\t\tHündin\n"
            + "dog\tdog\tnoun\t\tHund\nétude\tétude\t\t\tStudie\nｚ\tｚ\t\t\tZ\n𐐨\t𐐨\t\t\tBuchstabe";

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("dict-store-test");
        DictStore store = new DictStore(dir.toFile());
        try {
            check(store.installed().isEmpty() && store.installed("de") == null, "empty store");
            byte[] oldGz = gzip(OLD);
            DictInfo oldInfo = info(1, 1, OLD, oldGz);
            byte[] newGz = gzip(NEW);
            DictInfo newInfo = info(2, 5, NEW, newGz);
            Path tsv = store.file("de").toPath();
            Path info = dir.resolve("en-de.info");
            Files.writeString(dir.resolve("en-de.tsv.part"), "stale");
            Files.writeString(dir.resolve("en-de.info.part"), "stale");
            long[] received = {0};
            store.install(oldInfo, new ByteArrayInputStream(oldGz), (n, total) -> {
                check(n >= received[0] && total == oldInfo.size() && n <= total, "compressed progress");
                received[0] = n;
            });
            check(received[0] == oldInfo.size(), "complete progress");
            readable(store, newInfo, newGz, oldInfo);
            intact(store, oldInfo, OLD);
            check(Files.readString(info).equals(oldInfo.row() + "\n"), "metadata format");
            WordDict mapped = new WordDict(tsv.toFile(), oldInfo.negation());

            DictInfo wrongHash = new DictInfo("de", "Deutsch", 2, 5, newGz.length, newInfo.tsvSize(),
                    "0".repeat(64), newInfo.file(), newInfo.negation(), newInfo.source(), newInfo.license());
            rejected(store, wrongHash, new ByteArrayInputStream(newGz), oldInfo, "wrong digest");
            rejected(store, newInfo, new ByteArrayInputStream(Arrays.copyOf(newGz, newGz.length - 2)), oldInfo, "truncated gzip");

            byte[] withTail = Arrays.copyOf(newGz, newGz.length + 9000);
            rejected(store, newInfo, noAvailable(withTail), oldInfo, "extra bytes beyond gzip size");
            DictInfo tailSize = new DictInfo("de", "Deutsch", 2, 5, withTail.length, newInfo.tsvSize(),
                    newInfo.sha256(), newInfo.file(), newInfo.negation(), newInfo.source(), newInfo.license());
            DictException.Corrupt tail = expect(DictException.Corrupt.class,
                    () -> store.install(tailSize, noAvailable(withTail), null));
            check(tail.getMessage().contains("SHA-256"), "digest must include tail even when size matches");
            intact(store, oldInfo, OLD);
            DictInfo shortTsv = new DictInfo("de", "Deutsch", 2, 5, newGz.length, newInfo.tsvSize() - 1,
                    newInfo.sha256(), newInfo.file(), newInfo.negation(), newInfo.source(), newInfo.license());
            rejected(store, shortTsv, new ByteArrayInputStream(newGz), oldInfo, "inflated size limit");
            DictInfo longTsv = new DictInfo("de", "Deutsch", 2, 5, newGz.length, newInfo.tsvSize() + 1,
                    newInfo.sha256(), newInfo.file(), newInfo.negation(), newInfo.source(), newInfo.license());
            rejected(store, longTsv, new ByteArrayInputStream(newGz), oldInfo, "inflated size mismatch");
            for (String bad : List.of(NEW + "\na\ta\tnoun\t\tA", NEW + "\nbroken",
                    NEW + "\n𐐨\t𐐨\t\t\tB\textra")) {
                byte[] gz = gzip(bad);
                rejected(store, info(2, 6, bad, gz), new ByteArrayInputStream(gz), oldInfo, "invalid final row");
            }

            DictStore full = new DictStore(new File(dir.toString()) {
                @Override public long getUsableSpace() { return newInfo.tsvSize(); }
            });
            expect(DictException.NoSpace.class, () -> full.install(newInfo, new InputStream() {
                @Override public int read() { throw new AssertionError("read on full disk"); }
            }, null));
            intact(store, oldInfo, OLD);

            try {
                expect(DictException.Cancelled.class, () -> store.install(newInfo, new ByteArrayInputStream(newGz),
                        (n, total) -> Thread.currentThread().interrupt()));
                check(Thread.currentThread().isInterrupted(), "interrupt preserved");
            } finally {
                Thread.interrupted();
            }
            intact(store, oldInfo, OLD);

            store.install(newInfo, new ByteArrayInputStream(newGz), null);
            intact(store, newInfo, NEW);
            check(mapped.lookup("dog").get(0).senses.get(0).translations.equals("Hund"), "old mmap survives replacement");
            check(new WordDict(tsv.toFile()).lookup("dog").get(0).senses.get(0).translations.equals("Hündin"), "new mmap");
            Files.delete(info);
            check(store.installed("de") == null && store.installed().isEmpty(), "TSV without commit marker");
            store.install(newInfo, new ByteArrayInputStream(newGz), null);
            store.delete("de");
            store.delete("de");
            check(store.installed().isEmpty() && !Files.exists(tsv) && !Files.exists(info), "delete dictionary");
            noParts(dir);
        } finally {
            clean(dir);
        }
        System.out.println("DictStoreTest: OK");
    }

    /** A card asks for its dictionary while another one is still coming from the network. */
    private static void readable(DictStore store, DictInfo info, byte[] gz, DictInfo oldInfo) throws Exception {
        DictInfo[] seen = {null};
        expect(DictException.Cancelled.class, () -> store.install(info, new ByteArrayInputStream(gz), new Progress() {
            private boolean cancelled;
            @Override public void update(long bytes, long total) {
                Thread reader = new Thread(() -> {
                    try {
                        seen[0] = store.installed("de");
                    } catch (IOException e) {
                        throw new AssertionError(e);
                    }
                });
                reader.setDaemon(true);
                reader.start();
                try {
                    reader.join(5000);
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
                cancelled = true;
            }
            @Override public boolean isCancelled() { return cancelled; }
        }));
        check(oldInfo.equals(seen[0]), "readers do not wait for a download");
    }

    private static void rejected(DictStore store, DictInfo info, InputStream gz, DictInfo oldInfo, String label) throws Exception {
        expect(DictException.Corrupt.class, () -> store.install(info, gz, null));
        check(store.installed("de").equals(oldInfo), label);
        intact(store, oldInfo, OLD);
    }

    private static InputStream noAvailable(byte[] bytes) {
        return new ByteArrayInputStream(bytes) {
            @Override public int available() { return 0; }
        };
    }

    static DictInfo info(int version, int rows, String tsv, byte[] gz) throws Exception {
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(gz));
        return new DictInfo("de", "Deutsch", version, rows, gz.length, tsv.getBytes(UTF_8).length,
                sha, "en-de.tsv.gz", "nicht: ", "WikDict", "CC BY-SA");
    }

    static byte[] gzip(String text) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(text.getBytes(UTF_8));
        }
        return bytes.toByteArray();
    }

    static void intact(DictStore store, DictInfo info, String text) throws IOException {
        check(store.installed(info.lang()).equals(info) && store.installed().equals(List.of(info)), "installed metadata");
        check(Files.readString(store.file(info.lang()).toPath()).equals(text), "installed TSV");
        noParts(store.file(info.lang()).toPath().getParent());
    }

    static void noParts(Path dir) throws IOException {
        try (var files = Files.list(dir)) {
            check(files.noneMatch(p -> p.getFileName().toString().endsWith(".part")), "no unfinished files");
        }
    }

    static void clean(Path dir) throws IOException {
        try (var files = Files.list(dir)) {
            for (Path file : files.toList()) Files.delete(file);
        }
        Files.delete(dir);
    }

    interface Action {
        void run() throws Exception;
    }

    static <T extends Exception> T expect(Class<T> type, Action action) throws Exception {
        try {
            action.run();
        } catch (Exception e) {
            if (type.isInstance(e)) return type.cast(e);
            throw e;
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
