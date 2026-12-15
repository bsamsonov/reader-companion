package com.bvs.readercompanion;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class LibraryActivity extends Activity {
    private static final String TAG = "ReaderLibrary";
    private static final int MAX_DEPTH = 4;
    private static final int EDIT_SETTINGS = 2;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final String[] DOCUMENT_COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    private SharedPreferences settings, positions, history;
    private String folder, lastUri;
    private CancellationSignal scan;
    private boolean autoOpen;
    private Button continueBook, choose, guide;
    private TextView status;
    private BookList books;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.library);
        settings = getSharedPreferences(WordCard.PREFS, MODE_PRIVATE);
        positions = getSharedPreferences("positions", MODE_PRIVATE);
        history = getSharedPreferences("library", MODE_PRIVATE);
        Intent launch = getIntent();
        autoOpen = state == null && Intent.ACTION_MAIN.equals(launch.getAction())
                && launch.hasCategory(Intent.CATEGORY_LAUNCHER) && settings.getBoolean(SettingsActivity.OPEN_LAST, true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Ui.dp(this, 16);
        content.setPadding(padding, padding, padding, padding);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = Ui.safeInsets(insets, false);
            v.setPadding(padding + safe.left, padding + safe.top, padding + safe.right, padding + safe.bottom);
            return insets;
        });

        continueBook = Ui.bigButton(this, true);
        continueBook.setEllipsize(TextUtils.TruncateAt.END);
        content.addView(continueBook, MATCH_PARENT, Ui.dp(this, Ui.BIG));

        status = new TextView(this);
        status.setTextSize(18);
        status.setTextColor(getColor(R.color.text));
        status.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        content.addView(status, MATCH_PARENT, WRAP_CONTENT);

        choose = Ui.bigButton(this, true);
        choose.setText(R.string.library_choose_folder);
        choose.setMaxLines(2);
        choose.setOnClickListener(v -> SettingsActivity.chooseFolder(this));
        content.addView(choose, MATCH_PARENT, Ui.dp(this, Ui.BIG));

        guide = Ui.bigButton(this, false);
        guide.setText(R.string.user_guide);
        guide.setOnClickListener(v -> Guide.open(this));
        content.addView(guide, MATCH_PARENT, Ui.dp(this, Ui.BIG));

        books = new BookList();
        ListView list = new ListView(this);
        list.setAdapter(books);
        Ui.scrollbar(list, getColor(R.color.text));
        list.setDivider(new ColorDrawable(getColor(R.color.divider)));
        list.setDividerHeight(Ui.dp(this, 1));
        list.setSelector(new ColorDrawable(getColor(R.color.selected)));
        list.setOnItemClickListener((parent, row, index, id) -> openBook(books.getItem(index).uri()));
        content.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        LinearLayout actions = new LinearLayout(this);
        Button configure = Ui.bigButton(this, false);
        configure.setText(R.string.settings);
        configure.setOnClickListener(v -> startActivityForResult(new Intent(this, SettingsActivity.class), EDIT_SETTINGS));
        actions.addView(configure, new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.BIG), 1));
        Button refresh = Ui.bigButton(this, false);
        refresh.setText(R.string.library_refresh);
        refresh.setOnClickListener(v -> {
            autoOpen = false;
            retryFailed = true;
            reload();
        });
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.BIG), 1);
        refreshParams.setMarginStart(Ui.dp(this, 8));
        actions.addView(refresh, refreshParams);
        content.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        // The colors of the app are made for this background, the system theme's own may sit badly with them.
        setContentView(content);
        Ui.screenBackground(this);
    }

    @Override protected void onResume() {
        super.onResume();
        if (scan == null || !Objects.equals(folder, settings.getString(SettingsActivity.FOLDER, null))) {
            reload();
            return;
        }
        String last = positions.getString("last_uri", null);
        if (Objects.equals(lastUri, last)) return;
        // Only the book to continue has changed: no need to walk the folder again.
        Library.Entry known = last == null ? null : books.find(last);
        if (known == null) {
            reload();
            return;
        }
        lastUri = last;
        showContinue(known);
    }

    @Override protected void onPause() {
        autoOpen = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (scan != null) scan.cancel();
        super.onDestroy();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK) return;
        if (request == EDIT_SETTINGS || (request == SettingsActivity.PICK_FOLDER && SettingsActivity.saveFolder(this, data))) {
            reload();
        }
    }

    /** Set by the Refresh button for the next scan. */
    private boolean retryFailed;

    private void reload() {
        if (scan != null) scan.cancel();
        scan = new CancellationSignal();
        folder = settings.getString(SettingsActivity.FOLDER, null);
        lastUri = positions.getString("last_uri", null);
        books.setEntries(List.of());
        showContinue(null);
        showStatus(folder == null ? R.string.library_choose_info : R.string.library_loading, folder == null);
        if (folder != null || lastUri != null) {
            String tree = folder, last = lastUri;
            CancellationSignal signal = scan;
            boolean retry = retryFailed;
            retryFailed = false;
            WORKER.execute(() -> scan(tree, last, signal, retry));
        }
    }

    private void scan(String folder, String last, CancellationSignal signal, boolean retryFailed) {
        if (signal.isCanceled()) return;
        boolean readable = canOpen(last);
        if (readable) post(signal, () -> {
            if (autoOpen) openBook(last);
        });

        Path cacheFile = getFilesDir().toPath().resolve("library.tsv");
        Map<String, Library.Entry> cache;
        try {
            cache = Library.read(cacheFile);
        } catch (IOException error) {
            Log.w(TAG, "Could not read library.tsv", error);
            cache = new LinkedHashMap<>();
        }
        // Refresh by hand: books that could not be read last time (no title cached) get another try.
        if (retryFailed) cache.values().removeIf(entry -> Whitespace.isBlank(entry.title()));

        Map<String, Library.Entry> files = new LinkedHashMap<>();
        boolean folderError = false;
        if (folder != null) {
            Uri tree = Uri.parse(folder);
            try {
                scanFolder(tree, DocumentsContract.getTreeDocumentId(tree), 0, files, signal);
            } catch (OperationCanceledException canceled) {
                return;
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "Could not scan the book folder", error);
                folderError = true;
            }
        }
        if (signal.isCanceled()) return;

        List<Library.Entry> pending = new ArrayList<>();
        for (Map.Entry<String, Library.Entry> file : files.entrySet()) {
            file.setValue(cachedOrPending(cache, pending, file.getValue()));
        }
        List<Library.Entry> rows = new ArrayList<>(files.values());
        Library.Entry resume = files.get(last);
        if (resume == null && readable) resume = cachedOrPending(cache, pending, describeLast(Uri.parse(last), signal));
        Library.Entry resumeEntry = resume;
        int message = folder == null ? R.string.library_choose_info : folderError ? R.string.library_folder_error
                : rows.isEmpty() ? R.string.library_empty : 0;
        boolean showPicker = folder == null || folderError;
        post(signal, () -> {
            books.setEntries(rows);
            showContinue(resumeEntry);
            showStatus(message, showPicker);
        });

        boolean changed = false;
        for (Library.Entry file : pending) {
            // Stop, but keep what this pass has parsed: the next scan starts from it.
            if (signal.isCanceled()) break;
            Library.Entry parsed = readMetadata(file);
            cache.put(parsed.uri(), parsed);
            changed = true;
            post(signal, () -> {
                books.update(parsed);
                if (parsed.uri().equals(lastUri)) showContinue(parsed);
            });
        }
        if (changed) {
            try {
                Library.write(cacheFile, cache.values());
            } catch (IOException error) {
                Log.w(TAG, "Could not write library.tsv", error);
            }
        }
    }

    private void scanFolder(Uri tree, String id, int depth, Map<String, Library.Entry> files, CancellationSignal signal)
            throws IOException {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        try (Cursor cursor = getContentResolver().query(children, DOCUMENT_COLUMNS, null, null, null, signal)) {
            if (cursor == null) throw new IOException("No document cursor");
            int idColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME);
            int mimeColumn = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE);
            int sizeColumn = cursor.getColumnIndex(Document.COLUMN_SIZE);
            int modifiedColumn = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED);
            while (cursor.moveToNext()) {
                signal.throwIfCanceled();
                String child = cursor.getString(idColumn);
                String name = cursor.getString(nameColumn);
                if (Document.MIME_TYPE_DIR.equals(cursor.getString(mimeColumn))) {
                    if (depth < MAX_DEPTH) {
                        try {
                            scanFolder(tree, child, depth + 1, files, signal);
                        } catch (OperationCanceledException canceled) {
                            throw canceled;
                        } catch (IOException | RuntimeException error) {
                            Log.w(TAG, "Could not scan a subfolder", error);
                        }
                    }
                } else if (Library.supported(name)) {
                    String uri = DocumentsContract.buildDocumentUriUsingTree(tree, child).toString();
                    files.put(uri, entry(uri, name, value(cursor, sizeColumn), value(cursor, modifiedColumn)));
                }
            }
        }
    }

    private static Library.Entry cachedOrPending(Map<String, Library.Entry> cache, List<Library.Entry> pending,
                                                 Library.Entry file) {
        Library.Entry cached = Library.lookup(cache, file);
        if (cached != null) return cached;
        pending.add(file);
        return file;
    }

    private Library.Entry describeLast(Uri uri, CancellationSignal signal) {
        String name = uri.getLastPathSegment();
        long size = -1, modified = -1;
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            name = file.getName();
            size = file.length();
            modified = file.lastModified();
        } else {
            boolean document = DocumentsContract.isDocumentUri(this, uri);
            String[] columns = document
                    ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, Document.COLUMN_LAST_MODIFIED}
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            try (Cursor cursor = getContentResolver().query(uri, columns, null, null, null, signal)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0 && !cursor.isNull(index)) name = cursor.getString(index);
                    size = value(cursor, cursor.getColumnIndex(OpenableColumns.SIZE));
                    modified = value(cursor, cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED));
                }
            } catch (RuntimeException error) {
                if (!signal.isCanceled()) Log.d(TAG, "Last book metadata unavailable", error);
            }
        }
        if (name == null || Whitespace.isBlank(name)) name = getString(R.string.reader_untitled);
        return entry(uri.toString(), name, size, modified);
    }

    private Library.Entry entry(String uri, String name, long size, long modified) {
        return new Library.Entry(uri, name, size, modified, "", "", history.getLong(uri, 0));
    }

    private static long value(Cursor cursor, int column) {
        return column < 0 || cursor.isNull(column) ? -1 : cursor.getLong(column);
    }

    private boolean canOpen(String last) {
        if (last == null) return false;
        Uri uri = Uri.parse(last);
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()) && !ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            return false;
        }
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            return input != null;
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    private Library.Entry readMetadata(Library.Entry file) {
        try (InputStream input = getContentResolver().openInputStream(Uri.parse(file.uri()))) {
            if (input == null) throw new IOException("No input stream");
            Book book = Books.meta(input, file.name());
            return file.withMetadata(book.title, book.author);
        } catch (IOException | RuntimeException | OutOfMemoryError error) {
            // Cached with an empty title, the file shows by its name and is not parsed again until it changes.
            Log.d(TAG, "Book metadata unavailable", error);
            return file.withMetadata("", "");
        }
    }

    private void post(CancellationSignal signal, Runnable update) {
        runOnUiThread(() -> {
            if (!signal.isCanceled()) update.run();
        });
    }

    private void showStatus(int message, boolean showPicker) {
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) status.setText(message);
        choose.setVisibility(showPicker ? View.VISIBLE : View.GONE);
        // Where there are no books to read, the guide is the thing to open; with books it stays in Settings.
        guide.setVisibility(message != 0 && message != R.string.library_loading ? View.VISIBLE : View.GONE);
    }

    private void showContinue(Library.Entry entry) {
        continueBook.setVisibility(entry == null ? View.GONE : View.VISIBLE);
        if (entry == null) return;
        continueBook.setText(getString(R.string.library_continue, entry.displayTitle()));
        continueBook.setOnClickListener(v -> openBook(entry.uri()));
    }

    private void openBook(String uri) {
        autoOpen = false;
        long opened = System.currentTimeMillis();
        history.edit().putLong(uri, opened).apply();
        books.markOpened(uri, opened);
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(uri), this, ReaderActivity.class);
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(view);
    }

    private final class BookList extends BaseAdapter {
        private final List<Library.Entry> entries = new ArrayList<>();
        private final Comparator<Library.Entry> order = Library.order();

        void setEntries(List<Library.Entry> files) {
            entries.clear();
            for (Library.Entry file : files) entries.add(file.withOpened(history.getLong(file.uri(), 0)));
            entries.sort(order);
            notifyDataSetChanged();
        }

        void update(Library.Entry file) {
            int index = indexOf(file.uri());
            if (index >= 0) replace(index, file.withOpened(entries.get(index).opened()));
        }

        Library.Entry find(String uri) {
            int index = indexOf(uri);
            return index < 0 ? null : entries.get(index);
        }

        void markOpened(String uri, long time) {
            int index = indexOf(uri);
            if (index >= 0) replace(index, entries.get(index).withOpened(time));
        }

        private int indexOf(String uri) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).uri().equals(uri)) return i;
            }
            return -1;
        }

        private void replace(int index, Library.Entry file) {
            if (order.compare(entries.get(index), file) == 0) {
                entries.set(index, file);
            } else {
                entries.remove(index);
                int target = Collections.binarySearch(entries, file, order);
                entries.add(target < 0 ? -target - 1 : target, file);
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return entries.size(); }
        @Override public Library.Entry getItem(int index) { return entries.get(index); }
        @Override public long getItemId(int index) { return index; }

        @Override public View getView(int index, View recycled, ViewGroup parent) {
            BookRow row = recycled == null ? new BookRow() : (BookRow) recycled;
            Library.Entry entry = getItem(index);
            String title = entry.displayTitle();
            row.title.setText(title);
            row.author.setText(entry.author());
            row.author.setVisibility(Whitespace.isBlank(entry.author()) ? View.GONE : View.VISIBLE);
            // A book shown by its file name has no use for the name once more.
            row.file.setText(entry.name());
            row.file.setVisibility(title.equals(entry.name()) ? View.GONE : View.VISIBLE);
            return row;
        }
    }

    /** Title first and boldest, the author under it in a quieter color, the file name smallest. */
    private final class BookRow extends LinearLayout {
        final TextView title, author, file;

        BookRow() {
            super(LibraryActivity.this);
            setOrientation(VERTICAL);
            int side = Ui.dp(getContext(), 8), vertical = Ui.dp(getContext(), 12);
            setPadding(side, vertical, side, vertical);
            title = text(18, R.color.text, 2);
            title.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
            addView(title, MATCH_PARENT, WRAP_CONTENT);
            author = text(15, R.color.muted, 1);
            addView(author, rowParams(3));
            file = text(12, R.color.muted, 1);
            file.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            addView(file, rowParams(2));
        }

        private TextView text(int sp, int color, int lines) {
            TextView view = new TextView(getContext());
            view.setTextSize(sp);
            view.setTextColor(getColor(color));
            view.setMaxLines(lines);
            view.setEllipsize(TextUtils.TruncateAt.END);
            return view;
        }

        private LayoutParams rowParams(int topDp) {
            LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            params.topMargin = Ui.dp(getContext(), topDp);
            return params;
        }
    }
}
