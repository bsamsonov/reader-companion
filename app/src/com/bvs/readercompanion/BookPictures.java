package com.bvs.readercompanion;

import android.content.Context;

import java.io.File;
import java.util.UUID;

/** Folders in the cache with the pictures of open books, one for each time a book is opened. */
final class BookPictures {
    private static boolean cleaned;

    private BookPictures() {}

    /** On a worker. Null if there is no place for it: the book opens without pictures. */
    static synchronized File create(Context context) {
        File root = new File(context.getCacheDir(), "pictures");
        // Left by a process which the system stopped. No book of this process has a folder yet.
        if (!cleaned) remove(root);
        cleaned = true;
        File folder = new File(root, UUID.randomUUID().toString());
        return folder.mkdirs() ? folder : null;
    }

    static void delete(File folder) {
        if (folder != null) new Thread(() -> remove(folder), "pictures").start();
    }

    private static void remove(File file) {
        File[] files = file.listFiles();
        if (files != null) for (File child : files) remove(child);
        file.delete();
    }
}
