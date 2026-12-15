package com.bvs.readercompanion;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The built-in user guide: an EPUB in assets, copied to the app's private files and opened like any book. */
final class Guide {
    static final String ASSET = "guide.epub";
    static final String FILE = "guide.epub";

    private Guide() {}

    static void open(Activity activity) {
        File file = new File(activity.getFilesDir(), FILE);
        try (InputStream in = activity.getAssets().open(ASSET); OutputStream out = new FileOutputStream(file)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        } catch (IOException error) {
            Toast.makeText(activity, R.string.guide_error, Toast.LENGTH_LONG).show();
            return;
        }
        // "path" under getFilesDir() is read by ReaderActivity; the reading position is kept like for any book.
        activity.startActivity(new Intent(activity, ReaderActivity.class).putExtra("path", FILE));
    }
}
