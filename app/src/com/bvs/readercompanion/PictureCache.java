package com.bvs.readercompanion;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Pictures of the pages near the one on the screen, decoded in the background at the size they are drawn. Main thread only. */
final class PictureCache {
    /** A picture at one size: a turn of the screen or another font size may need another one. */
    record Key(Picture picture, int width, int height) {}

    private static final int BYTES = 64 << 20;   // about six full screens

    private final Runnable loaded;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Changes with the book: a picture of the one before may still be on its way. */
    private int generation;
    private final Set<Key> waiting = new HashSet<>(), broken = new HashSet<>();
    private final LruCache<Key, Bitmap> cache = new LruCache<>(BYTES) {
        @Override protected int sizeOf(Key key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };

    /** {@code loaded} is called after a picture which was asked for is ready. */
    PictureCache(Runnable loaded) { this.loaded = loaded; }

    /** The picture if it is ready; otherwise null, and it will be loaded. */
    Bitmap get(Key key) {
        Bitmap bitmap = cache.get(key);
        if (bitmap != null || broken.contains(key) || worker.isShutdown() || !waiting.add(key)) return bitmap;
        int asked = generation;
        worker.execute(() -> {
            Bitmap decoded = decode(key);
            main.post(() -> {
                if (asked != generation) return;
                waiting.remove(key);
                if (decoded == null) {
                    broken.add(key);
                } else {
                    cache.put(key, decoded);
                    loaded.run();
                }
            });
        });
        return null;
    }

    /** For another book. */
    void clear() {
        generation++;
        waiting.clear();
        cache.evictAll();
        broken.clear();
    }

    void close() {
        worker.shutdownNow();
        clear();
    }

    private static Bitmap decode(Key key) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (key.picture.width() / (options.inSampleSize * 2) >= key.width
                && key.picture.height() / (options.inSampleSize * 2) >= key.height) options.inSampleSize *= 2;
        try {
            Bitmap bitmap = BitmapFactory.decodeFile(key.picture.file().getPath(), options);
            if (bitmap == null || (bitmap.getWidth() <= key.width && bitmap.getHeight() <= key.height)) return bitmap;
            return Bitmap.createScaledBitmap(bitmap, key.width, key.height, true);
        } catch (OutOfMemoryError | RuntimeException error) {
            Log.w("ReaderCompanion", "Picture " + key.width + "x" + key.height, error);
            return null;
        }
    }
}
