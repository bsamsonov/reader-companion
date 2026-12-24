package com.bvs.readercompanion;

import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import io.github.bsamsonov.listenreadkit.ui.ThemedActivity;
import io.github.bsamsonov.listenreadkit.ui.WordCard;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.text.NumberFormat;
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

public final class LibraryActivity extends ThemedActivity {
    private static final String TAG = "ReaderLibrary";
    private static final int MAX_DEPTH = 4;
    private static final int EDIT_SETTINGS = 2;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final String[] DOCUMENT_COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    private SharedPreferences settings, positions, history;
    private static final String SEARCH = "search";
    private String folder, lastUri;
    /** The current book when it is not in the folder: opened from a file manager. */
    private String outside;
    /**
     * The book that was open before the library, null after a start without one: Back returns to it. Set when the book opens,
     * not when it closes: the icon of the app closes everything above this singleTask screen by itself. The state saved
     * under the open book has it too, for a start after the process is gone.
     */
    static String cameFrom;
    private static final String CAME_FROM = "came_from";
    private Runnable unregisterBack;
    /** A book is on its way: one more quick Back must not close anything. */
    private boolean leaving;
    private CancellationSignal scan;
    private boolean autoOpen;
    private static final String AUTO_OPEN = "auto_open";
    private ImageButton refresh;
    private Button choose, guide;
    private FolderRow path;
    private TextView status;
    private EditText search;
    private BookList books;

    @Override protected void onCreate(Bundle state) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(state);
        setTitle(R.string.library);
        settings = getSharedPreferences(WordCard.PREFS, MODE_PRIVATE);
        positions = getSharedPreferences("positions", MODE_PRIVATE);
        history = getSharedPreferences("library", MODE_PRIVATE);
        Intent launch = getIntent();
        boolean fresh = state == null && Intent.ACTION_MAIN.equals(launch.getAction()) && launch.hasCategory(Intent.CATEGORY_LAUNCHER);
        if (fresh) cameFrom = null;   // the process may have shown a book in the task of another app
        // A screen built anew keeps what it was about to do: the first start may recreate it to apply the theme.
        autoOpen = state != null ? state.getBoolean(AUTO_OPEN) : fresh && settings.getBoolean(SettingsActivity.OPEN_LAST, true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        // The search must not take the focus, and the keyboard with it, when the screen opens.
        content.setFocusableInTouchMode(true);
        int side = Ui.dp(this, 16);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(Ui.dp(this, 56));
        header.setBackgroundColor(getColor(R.color.surface));
        header.setPadding(side, 0, Ui.dp(this, 4), 0);
        TextView heading = label(22, R.color.text);
        heading.setText(R.string.library);
        heading.setAccessibilityHeading(true);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        refresh = headerButton(R.drawable.ic_refresh, R.string.library_refresh);
        refresh.setOnClickListener(v -> {
            autoOpen = false;
            retryFailed = true;
            reload();
        });
        int touch = Ui.dp(this, 48);
        header.addView(refresh, touch, touch);
        ImageButton configure = headerButton(R.drawable.ic_settings, R.string.settings);
        configure.setOnClickListener(v -> startActivityForResult(new Intent(this, SettingsActivity.class), EDIT_SETTINGS));
        header.addView(configure, touch, touch);
        content.addView(header, MATCH_PARENT, WRAP_CONTENT);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = Ui.safeInsets(insets, true);
            // The color of the heading goes on under the status bar.
            header.setPadding(side, safe.top, Ui.dp(this, 4), 0);
            header.setMinimumHeight(Ui.dp(this, 56) + safe.top);
            v.setPadding(safe.left, 0, safe.right, safe.bottom);
            return insets;
        });

        path = new FolderRow(this, () -> SettingsActivity.chooseFolder(this));
        content.addView(path, MATCH_PARENT, WRAP_CONTENT);

        search = new EditText(this);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setHint(R.string.library_search);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        // The list is filtered while typing: the Search key only takes the keyboard off it.
        search.setOnEditorActionListener((view, action, event) -> {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(view.getWindowToken(), 0);
            return true;
        });
        search.setTextColor(getColor(R.color.text));
        search.setHintTextColor(getColor(R.color.muted));
        search.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        search.setMinimumHeight(Ui.dp(this, 52));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) { books.render(); }
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        searchParams.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        content.addView(search, searchParams);

        status = label(18, R.color.text);
        status.setPadding(side, Ui.dp(this, 8), side, Ui.dp(this, 8));
        content.addView(status, MATCH_PARENT, WRAP_CONTENT);

        choose = Ui.bigButton(this, true);
        choose.setText(R.string.library_choose_folder);
        choose.setMaxLines(2);
        choose.setOnClickListener(v -> SettingsActivity.chooseFolder(this));

        guide = Ui.bigButton(this, false);
        guide.setText(R.string.user_guide);
        guide.setOnClickListener(v -> Guide.open(this));
        // Side by side on a wide screen: one under the other they would leave no room for the current book.
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout first = new LinearLayout(this);
        first.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (Button button : new Button[]{choose, guide}) {
            LinearLayout.LayoutParams params = wide();
            if (wide) {
                params.width = 0;
                params.weight = 1;
            }
            first.addView(button, params);
        }
        content.addView(first, MATCH_PARENT, WRAP_CONTENT);

        books = new BookList();
        ListView list = new ListView(this);
        list.setAdapter(books);
        Ui.scrollbar(list, getColor(R.color.text));
        list.setDivider(new ColorDrawable(getColor(R.color.divider)));
        list.setDividerHeight(Ui.dp(this, 1));
        // Not the color of the current book: a row under the finger or the keyboard focus must not look like it.
        list.setSelector(new ColorDrawable(getColor(R.color.divider)));
        list.setOnItemClickListener((parent, row, index, id) -> openBook(books.getItem(index).uri()));
        content.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        // The colors of the app are made for this background, the system theme's own may sit badly with them.
        setContentView(content);
        Ui.screenBackground(this);
        getWindow().setStatusBarColor(getColor(R.color.surface));
        if (state != null) {
            search.setText(state.getString(SEARCH, ""));
            if (cameFrom == null) cameFrom = state.getString(CAME_FROM);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(SEARCH, search.getText().toString());
        state.putString(CAME_FROM, cameFrom);
        state.putBoolean(AUTO_OPEN, autoOpen);
    }

    private TextView label(int sp, int color) {
        TextView view = new TextView(this);
        view.setTextSize(sp);
        view.setTextColor(getColor(color));
        return view;
    }

    private ImageButton headerButton(int icon, int description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(getColor(R.color.text)));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(getColor(R.color.selected)), null,
                Ui.rounded(this, R.color.accent, 24)));
        button.setContentDescription(getString(description));
        button.setTooltipText(getString(description));
        return button;
    }

    private LinearLayout.LayoutParams wide() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, Ui.dp(this, Ui.BIG));
        params.setMargins(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        return params;
    }

    @Override protected void onResume() {
        super.onResume();
        if (themeOverrideChanged()) {
            recreate();
            return;
        }
        leaving = false;
        // Only when there is a book to return to: otherwise Back is left to the system, with its animation.
        if (Build.VERSION.SDK_INT >= 33 && cameFrom != null) unregisterBack = PredictiveBack.register(this, this::returnToBook);
        if (scan == null || !Objects.equals(folder, settings.getString(SettingsActivity.FOLDER, null))) {
            reload();
            return;
        }
        String last = positions.getString("last_uri", null);
        if (Objects.equals(lastUri, last)) {
            // Reading progress may have changed even for the same book.
            books.notifyDataSetChanged();
            return;
        }
        // Only the book to continue has changed: no need to walk the folder again.
        // A book from outside the folder leaves the list with its access, once another one is opened.
        if (last == null || !books.contains(last) || Objects.equals(lastUri, outside)) {
            reload();
            return;
        }
        lastUri = last;
        books.render();
    }

    @Override public void onBackPressed() {
        if (cameFrom == null && !leaving) super.onBackPressed();
        else returnToBook();
    }

    private void returnToBook() {
        if (leaving) return;
        // A reader in another task may have cleared it since the callback was registered.
        if (cameFrom != null) openBook(cameFrom, true);
        else finish();
    }

    @Override protected void onPause() {
        // Leaving the screen gives up opening the book; being built anew does not.
        if (!isChangingConfigurations()) autoOpen = false;
        if (unregisterBack != null) unregisterBack.run();
        unregisterBack = null;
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
            // The search was typed for the books of the folder before.
            if (!Objects.equals(folder, settings.getString(SettingsActivity.FOLDER, null))) search.setText("");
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
        path.show(folder == null ? getString(R.string.settings_no_folder) : "…");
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
            String name = folderName(tree, signal);
            post(signal, () -> path.show(name));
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
        int message = folder == null ? R.string.library_choose_info : folderError ? R.string.library_folder_error
                : rows.isEmpty() ? R.string.library_empty : 0;
        String added = resume != null && !files.containsKey(last) ? last : null;
        if (added != null) rows.add(resume);
        boolean showPicker = folder == null || folderError;
        post(signal, () -> {
            outside = added;
            books.setEntries(rows);
            showStatus(message, showPicker);
        });

        boolean changed = false;
        for (Library.Entry file : pending) {
            // Stop, but keep what this pass has parsed: the next scan starts from it.
            if (signal.isCanceled()) break;
            Library.Entry parsed = readMetadata(file);
            cache.put(parsed.uri(), parsed);
            changed = true;
            post(signal, () -> books.update(parsed));
        }
        if (changed) {
            try {
                Library.write(cacheFile, cache.values());
            } catch (IOException error) {
                Log.w(TAG, "Could not write library.tsv", error);
            }
        }
    }

    private String folderName(Uri tree, CancellationSignal signal) {
        try {
            Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            try (Cursor cursor = getContentResolver().query(root, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null, signal)) {
                if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
            }
        } catch (RuntimeException error) {
            Log.d(TAG, "Folder name unavailable", error);
        }
        return String.valueOf(tree.getLastPathSegment());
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

    /** What the scan has to say; a search without results speaks only when this is silent. */
    private int statusMessage;

    private void showStatus(int message, boolean showPicker) {
        statusMessage = message;
        choose.setVisibility(showPicker ? View.VISIBLE : View.GONE);
        path.setChangeable(!showPicker);
        // Without a folder there is nothing to refresh or to search.
        refresh.setVisibility(folder == null ? View.GONE : View.VISIBLE);
        search.setVisibility(folder == null ? View.GONE : View.VISIBLE);
        // Where there are no books to read, the guide is the thing to open; with books it stays in Settings.
        guide.setVisibility(message != 0 && message != R.string.library_loading ? View.VISIBLE : View.GONE);
        books.render();
    }

    private void openBook(String uri) { openBook(uri, false); }

    private void openBook(String uri, boolean returned) {
        autoOpen = false;
        leaving = true;
        cameFrom = uri;
        long opened = System.currentTimeMillis();
        history.edit().putLong(uri, opened).apply();
        books.markOpened(uri, opened);
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(uri), this, ReaderActivity.class);
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        view.putExtra(ReaderActivity.RETURNED, returned);
        startActivity(view);
    }

    private final class BookList extends BaseAdapter {
        private final List<Library.Entry> entries = new ArrayList<>();
        private List<Library.Entry> visible = List.of();
        private final Comparator<Library.Entry> order = Library.order();

        void setEntries(List<Library.Entry> files) {
            entries.clear();
            for (Library.Entry file : files) entries.add(file.withOpened(history.getLong(file.uri(), 0)));
            entries.sort(order);
            render();
        }

        /** Applies the search and puts the current book first. */
        void render() {
            visible = Library.visible(entries, lastUri, search.getText().toString());
            notifyDataSetChanged();
            int message = statusMessage != 0 ? statusMessage
                    : visible.isEmpty() && !entries.isEmpty() ? R.string.library_no_matches : 0;
            status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
            if (message != 0) status.setText(message);
        }

        void update(Library.Entry file) {
            int index = indexOf(file.uri());
            if (index >= 0) replace(index, file.withOpened(entries.get(index).opened()));
        }

        boolean contains(String uri) { return indexOf(uri) >= 0; }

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
            render();
        }

        @Override public int getCount() { return visible.size(); }
        @Override public Library.Entry getItem(int index) { return visible.get(index); }
        @Override public long getItemId(int index) { return index; }

        @Override public View getView(int index, View recycled, ViewGroup parent) {
            BookRow row = recycled == null ? new BookRow() : (BookRow) recycled;
            Library.Entry entry = getItem(index);
            boolean current = entry.uri().equals(lastUri);
            row.setBackgroundColor(current ? getColor(R.color.selected) : 0);
            row.title.setText(entry.displayTitle());
            row.title.setTypeface(Typeface.create(Typeface.DEFAULT, current ? 700 : 400, false));
            String details = Library.details(entry, entries);
            row.details.setText(details);
            row.details.setVisibility(details.isEmpty() ? View.GONE : View.VISIBLE);
            String state = current ? getString(R.string.library_current) : entry.opened() > 0
                    ? getString(R.string.library_recent, DateUtils.formatDateTime(LibraryActivity.this, entry.opened(),
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH)) : "";
            int percent = positions.getInt(Library.percentKey(entry.size(), entry.name()), -1);
            if (percent >= 0) {
                String progress = NumberFormat.getPercentInstance().format(percent / 100.0);
                state = state.isEmpty() ? progress : state + " · " + progress;
            }
            row.state.setText(state);
            row.state.setVisibility(state.isEmpty() ? View.GONE : View.VISIBLE);
            return row;
        }
    }

    /** Title, then details in a quieter color, then what is known of reading it. */
    private final class BookRow extends LinearLayout {
        final TextView title, details, state;

        BookRow() {
            super(LibraryActivity.this);
            setOrientation(VERTICAL);
            int side = Ui.dp(getContext(), 16), vertical = Ui.dp(getContext(), 12);
            setPadding(side, vertical, side, vertical);
            title = line(19, R.color.text);
            addView(title, MATCH_PARENT, WRAP_CONTENT);
            details = line(15, R.color.muted);
            addView(details, rowParams(3));
            state = line(14, R.color.accent);
            addView(state, rowParams(3));
        }

        private TextView line(int sp, int color) {
            TextView view = label(sp, color);
            view.setMaxLines(2);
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
