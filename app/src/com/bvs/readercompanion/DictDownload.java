package com.bvs.readercompanion;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;

final class DictDownload {
    interface Connection {
        HttpURLConnection open(URL url) throws IOException;
    }

    private final Connection connection;

    DictDownload() {
        this(url -> (HttpURLConnection) url.openConnection());
    }

    DictDownload(Connection connection) {
        this.connection = connection;
    }

    /** The list of dictionaries ships with the app, so the file itself is the only thing asked from the network. */
    void download(URL base, DictInfo info, DictStore store, Progress progress) throws IOException {
        URL url = new URL(base, info.file());
        for (int attempt = 0; ; attempt++) {
            Progress.check(progress);
            try {
                HttpURLConnection conn = connect(url, progress);
                try {
                    InputStream in;
                    try {
                        in = conn.getInputStream();
                    } catch (IOException e) {
                        throw new DictException.Network(e);
                    }
                    try {
                        store.install(info, in, progress);
                        return;
                    } finally {
                        // A close error after a fully verified response must not undo a successful install.
                        try {
                            in.close();
                        } catch (IOException ignored) {}
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (DictException.Network e) {
                Progress.check(progress);
                if (!e.retryable || attempt == 2) throw e;
            }
        }
    }

    private HttpURLConnection connect(URL url, Progress progress) throws IOException {
        for (int redirects = 0; ; redirects++) {
            requireHttps(url);
            Progress.check(progress);
            HttpURLConnection conn;
            try {
                conn = connection.open(url);
            } catch (IOException e) {
                throw new DictException.Network(e);
            }
            boolean keep = false;
            try {
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("Accept-Encoding", "identity");
                // The default value names the model of the phone and its Android version.
                conn.setRequestProperty("User-Agent", "ReaderCompanion");
                // Check every redirect before making the next request, including a protocol change.
                conn.setInstanceFollowRedirects(false);
                if (progress != null) progress.connected(conn::disconnect);
                Progress.check(progress);
                int code;
                try {
                    code = conn.getResponseCode();
                } catch (IOException e) {
                    throw new DictException.Network(e);
                }
                requireHttps(conn.getURL());
                Progress.check(progress);
                if (code == 200) {
                    keep = true;
                    return conn;
                }
                String location = conn.getHeaderField("Location");
                if (redirects == 5 || location == null || !(code == 301 || code == 302 || code == 303 || code == 307 || code == 308)) {
                    throw new DictException.Network("Dictionary HTTP " + code);
                }
                try {
                    url = new URL(conn.getURL(), location);
                } catch (MalformedURLException e) {
                    throw new DictException.Network("Invalid dictionary redirect");
                }
            } finally {
                if (!keep) conn.disconnect();
            }
        }
    }

    private static void requireHttps(URL url) throws DictException.Network {
        if (!"https".equals(url.getProtocol())) throw new DictException.Network("Dictionary URL must use HTTPS");
    }
}
