package com.bvs.readercompanion;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.bvs.readercompanion.DictStoreTest.*;

final class DictDownloadTest {
    private static final String FILE = "https://example.test/dicts/en-de.tsv.gz";
    private static final URL BASE;
    static {
        try {
            BASE = new URL("https://example.test/dicts/");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    public static void main(String[] args) throws Exception {
        String old = "dog\tdog\tnoun\t\tHund\n";
        byte[] oldGz = gzip(old);
        DictInfo oldInfo = info(1, 1, old, oldGz);
        String text = "dog\tdog\tnoun\t\tHündin\n";
        byte[] gz = gzip(text);
        DictInfo info = info(2, 1, text, gz);
        Path dir = Files.createTempDirectory("dict-download-test");
        DictStore store = new DictStore(dir.toFile());
        try {
            store.install(oldInfo, new ByteArrayInputStream(oldGz), null);
            int[] attempts = {0};
            DictDownload download = new DictDownload(url -> {
                check(url.toString().equals(FILE), "relative file URL");
                intact(store, oldInfo, old);
                InputStream in = switch (++attempts[0]) {
                    case 1 -> broken(gz, 12);
                    case 2 -> broken(gz, gz.length);   // failure while checking the end of the response
                    default -> new ByteArrayInputStream(gz);
                };
                return new FakeConnection(url, 200, in);
            });
            download.download(BASE, info, store, null);
            check(attempts[0] == 3, "two download retries");
            intact(store, info, text);

            attempts[0] = 0;
            DictDownload unavailable = new DictDownload(url -> {
                attempts[0]++;
                throw new IOException("offline");
            });
            expect(DictException.Network.class, () -> unavailable.download(BASE, oldInfo, store, null));
            check(attempts[0] == 3, "retry limit");
            intact(store, info, text);

            attempts[0] = 0;
            DictDownload goodBody = new DictDownload(url -> {
                attempts[0]++;
                return new FakeConnection(url, 200, new ByteArrayInputStream(oldGz));
            });
            expect(DictException.Corrupt.class, () -> goodBody.download(BASE, info, store, null));
            check(attempts[0] == 1, "corrupt response is not retried");
            intact(store, info, text);

            attempts[0] = 0;
            DictStore full = new DictStore(new File(dir.toString()) {
                @Override public long getUsableSpace() { return 0; }
            });
            expect(DictException.NoSpace.class, () -> goodBody.download(BASE, oldInfo, full, null));
            check(attempts[0] == 1, "full disk is not retried");
            intact(store, info, text);

            attempts[0] = 0;
            Progress cancel = new Progress() {
                private boolean cancelled;
                @Override public void update(long bytes, long total) { cancelled = true; }
                @Override public boolean isCancelled() { return cancelled; }
            };
            expect(DictException.Cancelled.class, () -> goodBody.download(BASE, oldInfo, store, cancel));
            check(attempts[0] == 1, "cancelled response is not retried");
            intact(store, info, text);
            expect(DictException.Cancelled.class, () -> goodBody.download(BASE, oldInfo, store, cancel));
            check(attempts[0] == 1, "cancelled before connecting");
            try {
                Thread.currentThread().interrupt();
                expect(DictException.Cancelled.class, () -> goodBody.download(BASE, oldInfo, store, null));
                check(attempts[0] == 1 && Thread.currentThread().isInterrupted(), "interrupted before connecting");
            } finally {
                Thread.interrupted();
            }

            URL http = new URL("http://example.test/dicts/");
            expect(DictException.Network.class, () -> goodBody.download(http, oldInfo, store, null));
            check(attempts[0] == 1, "HTTP never opened");
            DictDownload redirect = new DictDownload(url -> {
                check(url.toString().equals(FILE), "insecure redirect never opened");
                return new FakeConnection(url, 302, null) {
                    @Override public String getHeaderField(String name) { return http.toString(); }
                };
            });
            expect(DictException.Network.class, () -> redirect.download(BASE, info, store, null));
            DictDownload redirected = new DictDownload(url -> new FakeConnection(url, 200, null) {
                @Override public int getResponseCode() {
                    super.getResponseCode();
                    this.url = http;
                    return 200;
                }
            });
            expect(DictException.Network.class, () -> redirected.download(BASE, info, store, null));

            DictDownload secureRedirect = new DictDownload(url -> {
                if (url.toString().equals(FILE)) return new FakeConnection(url, 302, null) {
                    @Override public String getHeaderField(String name) { return "other.tsv"; }
                };
                check(url.toString().equals("https://example.test/dicts/other.tsv"), "HTTPS redirect URL");
                return new FakeConnection(url, 200, new ByteArrayInputStream(gz));
            });
            store.delete("de");
            secureRedirect.download(BASE, info, store, null);
            intact(store, info, text);

            DictDownload missing = new DictDownload(url -> new FakeConnection(url, 404, null));
            check(expect(DictException.Network.class, () -> missing.download(BASE, info, store, null)).getMessage().contains("404"), "HTTP status");

            // Cancelling breaks off a connection that has gone silent.
            java.util.concurrent.CountDownLatch closed = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.CountDownLatch reading = new java.util.concurrent.CountDownLatch(1);
            DictDownload silent = new DictDownload(url -> new FakeConnection(url, 200, new InputStream() {
                @Override public int read() throws IOException {
                    reading.countDown();
                    try {
                        check(closed.await(5, java.util.concurrent.TimeUnit.SECONDS), "disconnected by the cancel");
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                    throw new IOException("closed");
                }
            }) {
                @Override public void disconnect() { closed.countDown(); }
            });
            expect(DictException.Cancelled.class, () -> silent.download(BASE, info, store, new Progress() {
                private volatile boolean cancelled;
                @Override public void update(long bytes, long total) {}
                @Override public boolean isCancelled() { return cancelled; }
                @Override public void connected(Runnable disconnect) {
                    new Thread(() -> {
                        try {
                            reading.await(5, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {}
                        cancelled = true;
                        disconnect.run();
                    }).start();
                }
            }));
            check(reading.getCount() == 0, "cancelled while reading");
            intact(store, info, text);
        } finally {
            clean(dir);
        }
        System.out.println("DictDownloadTest: OK");
    }

    private static InputStream broken(byte[] data, int limit) {
        return new InputStream() {
            private int pos;
            @Override public int read() throws IOException {
                if (pos == limit) throw new IOException("connection lost");
                return Byte.toUnsignedInt(data[pos++]);
            }
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                if (pos == limit) throw new IOException("connection lost");
                int n = Math.min(length, limit - pos);
                System.arraycopy(data, pos, buffer, offset, n);
                pos += n;
                return n;
            }
            @Override public int available() { return 1; }
        };
    }

    private static class FakeConnection extends HttpURLConnection {
        private final int code;
        private final InputStream body;

        FakeConnection(URL url, int code, InputStream body) {
            super(url);
            this.code = code;
            this.body = body;
        }

        @Override public int getResponseCode() {
            check(getConnectTimeout() == 15000 && getReadTimeout() == 30000, "timeouts");
            check("identity".equals(getRequestProperty("Accept-Encoding")), "identity encoding");
            check(!getInstanceFollowRedirects(), "manual redirects");
            return code;
        }

        @Override public InputStream getInputStream() {
            check(body != null, "no body requested for bad response");
            return body;
        }

        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
    }
}
