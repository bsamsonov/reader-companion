package com.bvs.readercompanion;

interface Progress {
    /** Compressed bytes read on the download thread, with the total from the manifest. */
    void update(long bytes, long total);

    /** How to break the current connection off: a read may wait half a minute for an answer. */
    default void connected(Runnable disconnect) {}

    default boolean isCancelled() {
        return false;
    }

    static void check(Progress progress) throws DictException.Cancelled {
        if (Thread.currentThread().isInterrupted() || progress != null && progress.isCancelled()) {
            throw new DictException.Cancelled();
        }
    }
}
