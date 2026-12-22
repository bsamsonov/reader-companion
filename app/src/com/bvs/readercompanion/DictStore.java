package com.bvs.readercompanion;

import java.io.BufferedReader;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.READ;

final class DictStore {
    private static final long RESERVE = 1024 * 1024;
    /** One download at a time. Not the lock of the readers: a card must not wait for the network. */
    private static final Object INSTALL = new Object();
    private final File dir;

    DictStore(File dir) {
        this.dir = dir;
    }

    static long required(DictInfo info) { return info.tsvSize() + RESERVE; }

    List<DictInfo> installed() throws IOException {
        synchronized (DictStore.class) {
            List<DictInfo> result = new ArrayList<>();
            if (!dir.exists()) return result;
            String[] files = dir.list();
            if (files == null) throw new IOException("Cannot list dictionaries");
            for (String name : files) {
                if (!name.matches("en-[a-z]{2,3}\\.info")) continue;
                DictInfo info = installed(name.substring(3, name.length() - 5));
                if (info != null) result.add(info);
            }
            result.sort(Comparator.comparing(DictInfo::lang));
            return result;
        }
    }

    DictInfo installed(String lang) throws IOException {
        synchronized (DictStore.class) {
            File tsv = file(lang);
            File metadata = infoFile(lang);
            if (!tsv.isFile() || !metadata.isFile()) return null;
            try (BufferedReader reader = Files.newBufferedReader(metadata.toPath(), UTF_8)) {
                String row = reader.readLine();
                if (row == null || reader.readLine() != null) return null;
                DictInfo info = DictInfo.parseRow(row);
                return lang.equals(info.lang()) && tsv.length() == info.tsvSize() ? info : null;
            } catch (DictException.Corrupt e) {
                return null;
            }
        }
    }

    File file(String lang) {
        DictInfo.checkLang(lang);
        return new File(dir, "en-" + lang + ".tsv");
    }

    private File infoFile(String lang) {
        DictInfo.checkLang(lang);
        return new File(dir, "en-" + lang + ".info");
    }

    private static File part(File file) {
        return new File(file.getPath() + ".part");
    }

    void delete(String lang) throws IOException {
        synchronized (DictStore.class) {
            Files.deleteIfExists(infoFile(lang).toPath());
            Files.deleteIfExists(file(lang).toPath());
        }
    }

    // The caller owns the compressed stream. Installs are serialized even across store instances.
    void install(DictInfo info, InputStream gz, Progress progress) throws IOException {
        synchronized (INSTALL) {
            File tsv = file(info.lang());
            File metadata = infoFile(info.lang());
            File tsvPart = part(tsv);
            File infoPart = part(metadata);
            try {
                Files.createDirectories(dir.toPath());
                Files.deleteIfExists(tsvPart.toPath());
                Files.deleteIfExists(infoPart.toPath());
                Progress.check(progress);
                if (dir.getUsableSpace() < required(info)) throw new DictException.NoSpace();
                unpack(info, gz, tsvPart, progress);
                validate(tsvPart, info.rows(), progress);
                Files.write(infoPart.toPath(), (info.row() + "\n").getBytes(UTF_8));
                Progress.check(progress);

                // The metadata is the commit marker. Never expose a new TSV under an old marker.
                synchronized (DictStore.class) {
                    Progress.check(progress);   // cancelled and deleted while this waited: must not come back
                    Files.deleteIfExists(metadata.toPath());
                    Files.move(tsvPart.toPath(), tsv.toPath(), ATOMIC_MOVE, REPLACE_EXISTING);
                    Files.move(infoPart.toPath(), metadata.toPath(), ATOMIC_MOVE, REPLACE_EXISTING);
                }
            } catch (IOException e) {
                Progress.check(progress);
                throw e;
            } finally {
                try {
                    Files.deleteIfExists(tsvPart.toPath());
                } finally {
                    Files.deleteIfExists(infoPart.toPath());
                }
            }
        }
    }

    private static void unpack(DictInfo info, InputStream gz, File part, Progress progress) throws IOException {
        Compressed compressed = new Compressed(gz, info.size(), progress);
        byte[] buffer = new byte[8192];
        long written = 0;
        try (GZIPInputStream zip = new GZIPInputStream(compressed, buffer.length);
             OutputStream out = Files.newOutputStream(part.toPath())) {
            int n;
            while ((n = zip.read(buffer, 0, (int) Math.min(buffer.length, info.tsvSize() - written + 1))) != -1) {
                Progress.check(progress);
                written += n;
                if (written > info.tsvSize()) throw new DictException.Corrupt("Dictionary TSV exceeds declared size");
                out.write(buffer, 0, n);
            }
            // GZIPInputStream may stop at the trailer or read ahead. The digest must cover the entire response.
            while (compressed.read(buffer) != -1) {}
        } catch (ZipException | EOFException e) {
            if (compressed.failure != null) throw compressed.failure;
            throw new DictException.Corrupt("Invalid dictionary gzip", e);
        }
        if (compressed.count != info.size() || written != info.tsvSize()) throw new DictException.Corrupt("Dictionary size mismatch");
        if (!info.sha256().equalsIgnoreCase(compressed.sha256())) throw new DictException.Corrupt("Dictionary SHA-256 mismatch");
    }

    /** Scan every row with the same unsigned byte order used by WordDict's binary search. */
    private static void validate(File file, int expectedRows, Progress progress) throws IOException {
        try (FileChannel channel = FileChannel.open(file.toPath(), READ)) {
            ByteBuffer data = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
            int previousStart = 0, previousEnd = 0, rows = 0;
            for (int start = 0; start < data.limit();) {
                int end = start, keyEnd = -1, tabs = 0;
                while (end < data.limit() && data.get(end) != '\n') {
                    if ((end & 8191) == 0) Progress.check(progress);
                    if (data.get(end) == '\t') {
                        if (tabs == 0) keyEnd = end;
                        tabs++;
                    }
                    end++;
                }
                if (tabs != 4 || keyEnd == start) throw new DictException.Corrupt("Invalid dictionary TSV row " + (rows + 1));
                if (rows > 0 && compare(data, previousStart, previousEnd, start, keyEnd) > 0) {
                    throw new DictException.Corrupt("Dictionary keys out of order at row " + (rows + 1));
                }
                previousStart = start;
                previousEnd = keyEnd;
                rows++;
                start = end + 1;
            }
            if (rows != expectedRows) throw new DictException.Corrupt("Dictionary row count mismatch");
        }
    }

    private static int compare(ByteBuffer data, int a, int aEnd, int b, int bEnd) {
        while (a < aEnd && b < bEnd) {
            int difference = Byte.toUnsignedInt(data.get(a++)) - Byte.toUnsignedInt(data.get(b++));
            if (difference != 0) return difference;
        }
        return (aEnd - a) - (bEnd - b);
    }

    private static final class Compressed extends InputStream {
        private final InputStream source;
        private final long limit;
        private final Progress progress;
        private final MessageDigest digest;
        private long count;
        private IOException failure;

        Compressed(InputStream source, long limit, Progress progress) {
            this.source = source;
            this.limit = limit;
            this.progress = progress;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new AssertionError(e);
            }
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : Byte.toUnsignedInt(one[0]);
        }

        @Override public int available() throws IOException {
            try {
                return source.available();
            } catch (IOException e) {
                throw failure = new DictException.Network(e);
            }
        }

        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            // Some gzip readers swallow an exception while probing for another member.
            if (failure != null) throw failure;
            try {
                Progress.check(progress);
                int n;
                try {
                    n = source.read(buffer, offset, (int) Math.min(length, limit - count + 1));
                } catch (IOException e) {
                    throw new DictException.Network(e);
                }
                Progress.check(progress);
                if (n > 0) {
                    count += n;
                    if (count > limit) throw new DictException.Corrupt("Dictionary gzip exceeds declared size");
                    digest.update(buffer, offset, n);
                    if (progress != null) progress.update(count, limit);
                }
                return n;
            } catch (IOException e) {
                throw failure = e;
            }
        }

        String sha256() {
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", Byte.toUnsignedInt(b)));
            return hex.toString();
        }
    }
}
