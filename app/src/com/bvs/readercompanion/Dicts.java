package com.bvs.readercompanion;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The dictionaries of the other languages: which of them there are, which one is in use, and the download. The download
 * belongs to the process and not to a screen, so turning the phone or leaving the settings does not stop it.
 */
final class Dicts {
    private static final String TAG = "ReaderCompanion";
    private static final String BASE = "https://github.com/bsamsonov/reader-companion/releases/download/dicts/";

    /** A dictionary and the language of its translations, which goes with a card until the word is saved. */
    record Opened(String lang, String version, WordDict dict) {}

    /** What the screens show. {@code error} is set when it has failed; a finished or cancelled one leaves nothing. */
    static final class Download implements Progress {
        final DictInfo info;
        private final boolean update;
        volatile long received;
        IOException error;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile Runnable disconnect;

        private Download(DictInfo info, boolean update) {
            this.info = info;
            this.update = update;
        }

        boolean isRunning() { return error == null; }

        @Override public void update(long bytes, long total) { received = bytes; }
        @Override public void connected(Runnable disconnect) { this.disconnect = disconnect; }
        @Override public boolean isCancelled() { return cancelled.get(); }

        /** The next download waits until this one has let the folder go, so it must not sit in a silent connection. */
        private void cancel() {
            cancelled.set(true);
            Runnable stop = disconnect;
            if (stop != null) new Thread(stop, "dictionary-cancel").start();   // closing a socket is network work too
        }
    }

    private static List<DictInfo> catalog;
    private static Download download;
    private static Runnable onChange;

    private Dicts() {}

    static DictStore store(Context c) { return new DictStore(new File(c.getNoBackupFilesDir(), "dicts")); }

    /** Part of the app: the addresses and the sums of the files are known before anything is asked from the network. */
    static List<DictInfo> catalog(Context c) throws IOException {
        if (catalog != null) return catalog;
        try (InputStream in = c.getAssets().open("dicts.tsv")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
            return catalog = DictManifest.parse(new String(bytes.toByteArray(), UTF_8)).dictionaries();
        }
    }

    static SharedPreferences settings(Context c) { return c.getSharedPreferences(WordCard.PREFS, Context.MODE_PRIVATE); }

    static String chosen(Context c) { return settings(c).getString(TargetLang.PREF, TargetLang.BUILT_IN); }

    /** The chosen language, or the built-in one while the chosen has no dictionary (settings restored on a new phone). */
    static String current(Context c) {
        String lang = chosen(c);
        return lang.equals(TargetLang.BUILT_IN) || installed(c, lang) == null ? TargetLang.BUILT_IN : lang;
    }

    static DictInfo installed(Context c, String lang) {
        try {
            return store(c).installed(lang);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "dictionary " + lang, e);
            return null;
        }
    }

    /** The downloaded dictionary in use, {@code before} if it is still the one; null for the built-in. Any thread. */
    static Opened open(Context c, Opened before) throws IOException {
        String lang = chosen(c);
        if (lang.equals(TargetLang.BUILT_IN)) return null;
        DictStore store = store(c);
        synchronized (DictStore.class) {   // the file and its description have to be of one version
            DictInfo info = installed(c, lang);
            if (info == null) return null;
            if (before != null && before.lang.equals(lang) && before.version.equals(info.sha256())) return before;
            return new Opened(lang, info.sha256(), new WordDict(store.file(lang), info.negation()));
        }
    }

    // ---------------------------------------------------------------- main thread only

    static Download download() { return download; }

    /** The screen on top; null when it leaves. */
    static void listen(Runnable screen) { onChange = screen; }

    static void start(Context context, DictInfo info) {
        if (download != null && download.isRunning()) return;
        Context app = context.getApplicationContext();
        Download started = download = new Download(info, installed(app, info.lang()) != null);
        changed();
        new Thread(() -> {
            IOException error = null;
            try {
                new DictDownload().download(new URL(BASE), info, store(app), started);
            } catch (IOException e) {
                error = e;
            } catch (RuntimeException e) {   // an odd answer or a full disk under the mapped file must not end the app
                error = new IOException(e);
            }
            IOException failed = error;
            app.getMainExecutor().execute(() -> finish(app, started, failed));
        }, "dictionary").start();
    }

    private static void finish(Context app, Download finished, IOException error) {
        if (download != finished) {   // cancelled, perhaps when the file was already in place
            changed();
            return;
        }
        if (error != null) {
            Log.w(TAG, "dictionary " + finished.info.lang(), error);
            finished.error = error;
        } else {
            download = null;
            // A new one was downloaded to be used; an update may be for a language not in use now.
            if (!finished.update) choose(app, finished.info.lang());
        }
        changed();
    }

    static void cancel() {
        if (download == null) return;
        download.cancel();
        download = null;
        changed();
    }

    static void choose(Context c, String lang) {
        settings(c).edit().putString(TargetLang.PREF, lang).apply();
    }

    static void delete(Context c, String lang) throws IOException {
        if (chosen(c).equals(lang)) choose(c, TargetLang.BUILT_IN);
        store(c).delete(lang);
        if (download != null && !download.isRunning() && download.info.lang().equals(lang)) download = null;   // its error
    }

    private static void changed() { if (onChange != null) onChange.run(); }
}
