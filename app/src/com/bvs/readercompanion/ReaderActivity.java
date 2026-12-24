package com.bvs.readercompanion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.UriPermission;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.FrameLayout;
import android.widget.ListPopupWindow;
import android.widget.TextView;

import io.github.bsamsonov.listenreadkit.core.Words;
import io.github.bsamsonov.listenreadkit.ui.ThemedActivity;
import io.github.bsamsonov.listenreadkit.ui.WordCard;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class ReaderActivity extends ThemedActivity {
    private static final String TAG = "ReaderCompanion";
    private static final int DEFAULT_FONT_PX = 65;
    private static final int QUIET_MS = 350;
    private static final Position START = new Position(0, 0);
    /** Keys in the "settings" preferences; brightness is a part of 1, negative: as the system has it. */
    private static final String PREF_BRIGHTNESS = "brightness";
    /**
     * The part of the screen width at the left edge where a vertical drag sets the brightness. As wide as Cool Reader's
     * (1.7 fingertips, about a quarter of a phone): at 12 % a drag started on the first word of a line often missed it.
     */
    private static final float BRIGHTNESS_STRIP = 0.25f;
    private static final int LEVEL_MS = 1000;
    /** A page turn by the finger: how far the page must go (part of the width) or how fast (dp/s) to be turned. */
    private static final float TURN_PART = 0.25f;
    private static final int TURN_SPEED_DP = 1000, SLIDE_MIN_MS = 150, SLIDE_MAX_MS = 220;
    /** Where the page stops when there is no page to turn to: part of the width, and how fast it gets there. */
    private static final float STRETCH_MAX = 0.15f, STRETCH_RANGE = 0.4f;
    private static final int MENU_CONTENTS = 0, MENU_LIBRARY = 1, MENU_SETTINGS = 2, MENU_NIGHT = 3;
    private static final int MENU_ROW = 52;
    private static final String STATE_INTENT = "intent";
    /** Extra: the book was opened by Back in the library. The next Back leaves the app, or the two would go round in a circle. */
    static final String RETURNED = "returned";

    // Lewis Carroll, Alice's Adventures in Wonderland, chapter I (public domain).
    private static final String SAMPLE = """
            Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do: \
            once or twice she had peeped into the book her sister was reading, but it had no pictures or conversations \
            in it, “and what is the use of a book,” thought Alice “without pictures or conversations?”

            So she was considering in her own mind (as well as she could, for the hot day made her feel very sleepy \
            and stupid), whether the pleasure of making a daisy-chain would be worth the trouble of getting up and \
            picking the daisies, when suddenly a White Rabbit with pink eyes ran close by her.""";

    private record Opened(Book book, Uri uri, String name, long size, long listedSize, boolean grantable, File pictures) {}

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> opening, counting;
    private int request;
    private Pages.Palette palette = Pages.Palette.DAY;
    private SharedPreferences positions, settings;
    private String bookKey, percentKey, title, source;
    private int fontPx;
    /** Font size from the intent ("--ei font N", for trials); 0: the one from the settings. */
    private int fontOverride;
    private Book book;
    /** The folder with the pictures of the open book, null if there is none. */
    private File pictures;
    private Pages pages;
    private Pages.Page current;
    /** Where the reader is: set on open and on page turns, never by reflow, so relayouts do not drift backwards. */
    private Position anchor;

    private PageView pageView;
    private TextView message;
    private WordCard card;
    private CardPanel panel;
    /** The keyboard is on the screen: an own translation is being typed. */
    private boolean keyboardUp;
    private boolean started;
    private static final int CARD_CHANGES =
            ActivityInfo.CONFIG_UI_MODE | ActivityInfo.CONFIG_DENSITY | ActivityInfo.CONFIG_ORIENTATION;
    /** The configuration the card was built for. */
    private Configuration cardLook;
    private View menuAnchor;
    private TextView level;
    private ListPopupWindow menu;
    private Dialog contents;
    private Runnable unregisterBack;

    private long quietUntil;
    private boolean dropping, tapping, multiTouch;
    private float downX, downY;
    private Position downWord;
    private Pages.Page downPage;
    /** The word the long press landed on and the run of words selected from it; null without a selection. */
    private Words pressed, selected;
    private boolean dimming;
    private float dimY, dimFrom;
    private final Runnable longPress = this::longPress;
    // A page turn: the page follows the finger ("paging"), then slides on by itself.
    private boolean paging;
    private float pagingFrom, slideOffset, slideTarget;
    private float shownSide;   // sign of the last non-zero offset of this drag: the neighbour it showed
    private VelocityTracker velocity;
    private ValueAnimator slider;
    /** The pages beside the one being moved, and the layout and page they were taken for. */
    private Pages.Page slideNext, slidePrevious, slideFrom;
    private Pages slideLayout;
    private boolean nextReady, previousReady;
    private final Runnable hideLevel = () -> level.setVisibility(View.GONE);

    @Override protected void onCreate(Bundle savedInstanceState) {
        // No action bar at all: on Android 10 a hidden one still adds its height to the window insets.
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        positions = getSharedPreferences("positions", MODE_PRIVATE);
        settings = getSharedPreferences(WordCard.PREFS, MODE_PRIVATE);
        // The intent of onNewIntent is lost when the screen is built anew, as for another theme.
        // A state saved by an earlier version of the app does not have it.
        Intent latest = savedInstanceState == null ? null : savedInstanceState.getParcelable(STATE_INTENT);
        if (latest != null) setIntent(latest);

        Ui.edgeToEdge(getWindow());
        // Black system bars with light icons, as in Cool Reader, day and night (Android 15+: Ui.BarShade).
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        FrameLayout root = new FrameLayout(this);
        pageView = new PageView(this, palette, this::reflow);
        pageView.setOnTouchListener((v, event) -> touchPage(event));
        root.addView(pageView, MATCH_PARENT, MATCH_PARENT);

        FrameLayout overlays = new FrameLayout(this);
        root.addView(overlays, MATCH_PARENT, MATCH_PARENT);
        message = new TextView(this);
        message.setGravity(Gravity.CENTER);
        message.setTextSize(18);
        message.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        overlays.addView(message, MATCH_PARENT, MATCH_PARENT);

        buildCard(overlays, overlays.getChildCount());

        menuAnchor = new View(this);
        overlays.addView(menuAnchor, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.END));
        level = new TextView(this);
        // Quiet: thin, smaller and not pure white, so the page stays the main thing while the brightness changes.
        level.setTextSize(28);
        level.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        level.setTextColor(0xCCFFFFFF);
        level.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        GradientDrawable shade = new GradientDrawable();
        shade.setColor(0xC0000000);
        shade.setCornerRadius(Ui.dp(this, 12));
        level.setBackground(shade);
        level.setVisibility(View.GONE);
        overlays.addView(level, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));

        Ui.BarShade bars = new Ui.BarShade();
        root.setForeground(bars);
        root.setOnApplyWindowInsetsListener((v, windowInsets) -> {
            // The page is laid out without the keyboard, the card above it.
            Insets insets = pageInsets(windowInsets, v.getRootWindowInsets());
            Insets room = Ui.safeInsets(windowInsets, true);
            keyboardUp = room.bottom > insets.bottom;
            bars.setInsets(insets);
            overlays.setPadding(room.left, room.top, room.right, room.bottom);
            panel.requestLayout();
            pageView.setInsets(insets);
            return windowInsets;
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) unregisterBack = PredictiveBack.register(this, this::back);
        applyTheme();
        open(getIntent());
        WordCard.prepare(getApplicationContext());
    }

    /** @param root the insets of the window: the stable ones do not reach the views below on Android 10 */
    private static Insets pageInsets(WindowInsets windowInsets, WindowInsets root) {
        Insets insets = Ui.safeInsets(windowInsets, false);
        if (Build.VERSION.SDK_INT >= 30) return insets;
        return Insets.of(insets.left, insets.top, insets.right,
                CardPlace.pageBottom(insets.bottom, root.getStableInsetBottom()));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putParcelable(STATE_INTENT, getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        savePosition();
        setIntent(intent);
        open(intent);
    }

    private void open(Intent intent) {
        int ticket = ++request;
        if (opening != null) opening.cancel(true);
        if (counting != null) counting.cancel(true);
        cancelGesture();
        clearSlide();
        dismissMenus();
        card.close();
        book = null;
        bookKey = null;
        percentKey = null;
        pages = null;
        current = null;
        pageView.show(null, "", null);
        dropPictures();
        message.setText(R.string.reader_opening);
        message.setVisibility(View.VISIBLE);
        fontOverride = intent.getIntExtra("font", 0);
        fontPx = fontSetting();

        opening = worker.submit(() -> {
            long started = SystemClock.elapsedRealtime();
            try {
                Opened opened = read(intent);
                Log.d(TAG, "Parsed book in " + (SystemClock.elapsedRealtime() - started) + " ms");
                runOnUiThread(() -> {
                    if (active(ticket)) show(opened);
                    else BookPictures.delete(opened.pictures());
                });
            } catch (IOException | RuntimeException error) {
                Log.e(TAG, "Opening book", error);
                runOnUiThread(() -> {
                    if (!active(ticket)) return;
                    LibraryActivity.cameFrom = null;   // nothing to return to
                    message.setText(R.string.reader_open_error);
                });
            }
        });
    }

    private boolean active(int ticket) {
        return request == ticket && !isFinishing() && !isDestroyed();
    }

    private Opened read(Intent intent) throws IOException {
        Uri uri = intent.getData();
        String path = intent.getStringExtra("path");
        if (path != null) {
            File dir = getFilesDir().getCanonicalFile();
            File file = new File(path);
            if (!file.isAbsolute()) file = new File(dir, path);
            file = file.getCanonicalFile();
            if (!file.toPath().startsWith(dir.toPath()) || !file.isFile()) throw new IOException("Invalid book path");
            uri = Uri.fromFile(file);
        }
        if (uri == null) {
            String sample = getString(R.string.reader_sample);
            byte[] text = SAMPLE.getBytes(StandardCharsets.UTF_8);
            try (InputStream in = new ByteArrayInputStream(text)) {
                return new Opened(Books.open(in, sample + ".txt"), null, sample, text.length, text.length, false, null);
            }
        }
        ContentResolver resolver = getContentResolver();
        boolean grantable = ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                && (intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0;
        String name = uri.getLastPathSegment();
        long size = -1;
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                    null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex);
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex);
                }
            } catch (IllegalArgumentException | UnsupportedOperationException error) {
                Log.d(TAG, "Book metadata unavailable", error);
            }
        } else if (ContentResolver.SCHEME_FILE.equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath()).getCanonicalFile();
            if (path == null && file.toPath().startsWith(getDataDir().getCanonicalFile().toPath())) throw new IOException("Invalid book path");
            name = file.getName();
            if (file.isFile()) size = file.length();
        } else {
            throw new IOException("Unsupported book URI");
        }
        if (name == null || Whitespace.isBlank(name)) name = getString(R.string.reader_untitled);

        File folder = BookPictures.create(this);
        boolean done = false;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IOException("Book could not be read");
            if (size >= 0) {
                Opened opened = new Opened(Books.open(input, name, folder), uri, name, size, size, grantable, folder);
                done = true;
                return opened;
            }
            SizedStream stream = new SizedStream(input);
            Book loaded = Books.open(stream, name, folder);
            // Some parsers finish before EOF. Count any remaining bytes for providers without SIZE.
            byte[] buffer = new byte[8192];
            long remaining = 0;
            int count;
            while ((count = input.read(buffer)) != -1) remaining += count;
            done = true;
            return new Opened(loaded, uri, name, stream.size + remaining, size, grantable, folder);
        } finally {
            if (!done) BookPictures.delete(folder);
        }
    }

    private static final class SizedStream extends FilterInputStream {
        long size;

        SizedStream(InputStream input) { super(input); }

        @Override public int read() throws IOException {
            int value = in.read();
            if (value >= 0) size++;
            return value;
        }

        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            int count = in.read(bytes, offset, length);
            if (count > 0) size += count;
            return count;
        }

        @Override public long skip(long count) throws IOException {
            long skipped = in.skip(count);
            size += skipped;
            return skipped;
        }
    }

    /** Keeps access to a book opened from another app, if that app allows it. */
    private void keepAccess(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException error) {
            Log.d(TAG, "Book access is not persistable", error);
        }
    }

    /**
     * Gives back the grants of single books other than {@code keep}, the last one: they would crowd out the library folder (the
     * system limits how many grants an app holds). Folder grants stay.
     */
    private void releaseOtherBooks(String keep) {
        ContentResolver resolver = getContentResolver();
        for (UriPermission permission : resolver.getPersistedUriPermissions()) {
            Uri granted = permission.getUri();
            boolean folder = DocumentsContract.isTreeUri(granted) && !DocumentsContract.isDocumentUri(this, granted);
            if (folder || granted.toString().equals(keep)) continue;
            try {
                resolver.releasePersistableUriPermission(granted, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException error) {
                Log.d(TAG, "Book grant already gone", error);
            }
        }
    }

    /** Whether the book can be opened again after the app restarts: a file, or access kept for it or for its folder. */
    private boolean lasting(Uri uri) {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return true;
        String book = uri.toString();
        for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            String granted = permission.getUri().toString();
            if (permission.isReadPermission() && (book.equals(granted) || book.startsWith(granted + "/document/"))) return true;
        }
        return false;
    }

    private void show(Opened opened) {
        pictures = opened.pictures();
        if (opened.book().blocks.isEmpty()) {
            LibraryActivity.cameFrom = null;
            message.setText(R.string.reader_empty_book);
            return;
        }
        book = opened.book();
        title = Whitespace.isBlank(book.title) ? opened.name() : book.title;
        source = Whitespace.isBlank(book.author) ? title : title + " · " + book.author;
        if (opened.uri() != null) {
            percentKey = Library.percentKey(opened.listedSize(), opened.name());   // as the library knows it: -1 if it does not
            bookKey = Library.positionKey(opened.size(), opened.name());
            // "Open with" from another app usually grants access until the app stops: such a book is not the last one,
            // or the library would lose its "Continue" after a restart.
            if (opened.grantable()) keepAccess(opened.uri());
            // The built-in guide keeps its page but is never the book "Continue" returns to, and frees no grants.
            if (lasting(opened.uri()) && !Guide.is(this, opened.uri())) {
                LibraryActivity.cameFrom = opened.uri().toString();
                // Written at once (commit, not apply): only with the new book on disk for "Continue" may the grant of the one
                // before go.
                if (positions.edit().putString("last_uri", opened.uri().toString()).commit()) releaseOtherBooks(opened.uri().toString());
            }
        }
        anchor = restorePosition();
        reflow();
    }

    private Position restorePosition() {
        if (bookKey == null) return START;
        Position saved = book.restore(positions.getString(bookKey, ""));
        return saved == null ? START : saved;
    }

    private void dropPictures() {
        pageView.clearPictures();
        BookPictures.delete(pictures);
        pictures = null;
    }

    private void reflow() {
        if (book == null || pageView.textWidth() <= 0 || pageView.textHeight() <= 0) return;
        int width = pageView.textWidth();
        int height = pageView.textHeight();
        if (pages != null && pages.width == width && pages.height == height && pages.fontPx == fontPx) return;
        if (counting != null) counting.cancel(true);
        card.close();
        Position position = anchor;
        long started = SystemClock.elapsedRealtime();
        Pages layout = new Pages(book, width, height, fontPx, getResources().getDisplayMetrics().density, palette);
        pages = layout;
        display(layout.containing(position));
        anchor = position;
        Log.d(TAG, "Laid out first page in " + (SystemClock.elapsedRealtime() - started) + " ms");
        counting = worker.submit(() -> {
            if (layout.count()) runOnUiThread(() -> {
                if (pages != layout || isDestroyed()) return;
                pageView.setNumber(layout.number(current));
                // The percent was not known when the position was saved. Not savePosition(): this screen may be a stopped one,
                // under the same book read further in another task.
                if (bookKey != null && book.save(anchor).equals(positions.getString(bookKey, null))) savePosition();
            });
        });
    }

    private void display(Pages.Page page) {
        cancelGesture();
        clearSlide();
        current = page;
        anchor = page.start();
        pageView.show(page, title, pages.number(page));
        pageView.prepare(pages.near(page));
        message.setVisibility(View.GONE);
    }

    /** A page turn from the volume keys: the page slides on by itself. */
    private void turn(boolean forward) {
        settleSlide();
        if (current == null) return;
        // A finger still on the screen must not end as a tap or a selection on the page sliding away.
        cancelGesture();
        multiTouch = true;
        card.close();
        if (!beginSlide()) {
            Pages.Page page = forward ? pages.next(current) : pages.previous(current);
            if (page == null) return;
            display(page);
            savePosition();
            return;
        }
        if (neighbor(forward) == null) {
            clearSlide();
            return;
        }
        slideOffset = 0;
        slideTo(forward ? -pageView.getWidth() : pageView.getWidth());
    }

    // ---------------------------------------------------------------- sliding pages

    private boolean beginSlide() {
        if (current == null || pages == null || !pageView.beginSlide()) return false;
        slideFrom = current;
        slideLayout = pages;
        slideNext = slidePrevious = null;
        nextReady = previousReady = false;
        return true;
    }

    /** The page to slide in on one side, laid out and recorded once at the start of the move, not on every frame. */
    private Pages.Page neighbor(boolean next) {
        if (next ? nextReady : previousReady) return next ? slideNext : slidePrevious;
        Pages.Page page = next ? slideLayout.next(slideFrom) : slideLayout.previous(slideFrom);
        if (next) {
            slideNext = page;
            nextReady = true;
        } else {
            slidePrevious = page;
            previousReady = true;
        }
        if (page != null) pageView.setNeighbor(next, page, slideLayout.number(page));
        return page;
    }

    /** Where the page is for a finger {@code moved} pixels from where the move began; it resists where there is no page. */
    private float followFinger(float moved) {
        if (moved == 0) return 0;   // no direction yet: lay out neither neighbour
        boolean next = moved < 0;
        if (neighbor(next) != null) return moved;
        float width = pageView.getWidth();
        return Math.signum(moved) * STRETCH_MAX * width * (1 - (float) Math.exp(-Math.abs(moved) / (STRETCH_RANGE * width)));
    }

    /** The finger is up: on to the next page, back to the previous one or back where it was. */
    private void releasePaging(float speed) {
        paging = false;
        float width = pageView.getWidth();
        float limit = Ui.dp(this, TURN_SPEED_DP);
        float target = 0;
        // A fling turns only towards the page already showing; a fling back across cancels the turn.
        // Back at zero, the side shown last decides; a drag that showed nothing may turn either way.
        float side = slideOffset != 0 ? Math.signum(slideOffset) : shownSide;
        boolean sameWay = side == 0 || (speed < 0) == (side < 0);
        if (Math.abs(speed) > limit) {
            target = sameWay ? (speed < 0 ? -width : width) : 0;
        } else if (Math.abs(slideOffset) > TURN_PART * width) {
            target = slideOffset < 0 ? -width : width;
        }
        if (target != 0 && neighbor(target < 0) == null) target = 0;
        slideTo(target);
    }

    private void slideTo(float target) {
        if (slider != null) {
            slider.removeAllListeners();
            slider.cancel();
        }
        slideTarget = target;
        float width = Math.max(1, pageView.getWidth());
        long duration = SLIDE_MIN_MS + Math.round((SLIDE_MAX_MS - SLIDE_MIN_MS) * Math.min(1f, Math.abs(target - slideOffset) / width));
        ValueAnimator animator = ValueAnimator.ofFloat(slideOffset, target);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(a -> {
            slideOffset = (float) a.getAnimatedValue();
            pageView.slide(slideOffset);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                slider = null;
                finishSlide(target);
            }
        });
        slider = animator;
        animator.start();
    }

    /** The slide is over: the new page takes the place of the old one, and the place in the book follows. */
    private void finishSlide(float target) {
        Pages.Page page = target < 0 ? slideNext : target > 0 ? slidePrevious : null;
        boolean valid = pages == slideLayout && current == slideFrom;
        clearSlide();
        if (page == null || !valid) return;
        display(page);
        savePosition();
    }

    /** Brings a slide in progress to its end at once: for a new touch, a key, or leaving the screen. */
    private void settleSlide() {
        if (slider != null) {
            slider.removeAllListeners();
            slider.cancel();
            slider = null;
            finishSlide(slideTarget);
        } else if (paging) {
            clearSlide();
        }
    }

    /** Forgets the slide without finishing it: the page on the screen stays as it is. */
    private void clearSlide() {
        if (slider != null) {
            slider.removeAllListeners();
            slider.cancel();
            slider = null;
        }
        paging = false;
        slideNext = slidePrevious = slideFrom = null;
        slideLayout = null;
        nextReady = previousReady = false;
        pageView.endSlide();
    }

    private void tap(float x, float y, Position hit) {
        Words word = hit == null || pageView.inHeader(y) ? null : TapWord.at(book.blocks.get(hit.block).text, hit.offset);
        if (word != null && card.isOpen() && hit.block == cardBlock && word.start == cardWords.start && word.end == cardWords.end) {
            card.close();   // the same word again: put the card away
        } else if (word != null) {
            Ui.buzz(pageView);
            showCard(hit.block, word, y);
        } else if (pageView.inMenuZone(y)) {
            card.close();
            showMenu();
        } else if (card.isOpen()) {
            card.close();
        }
    }

    /** What the open card shows, to close it on a second tap at the same word. */
    private int cardBlock = -1;
    private Words cardWords;

    /** The card for a word or a phrase of the block, placed by {@link CardPlace}. */
    private void showCard(int block, Words words, float y) {
        refreshCard();
        cardBlock = block;
        cardWords = words;
        if (!card.isOpen()) quiet();
        pageView.highlight(new Position(block, words.start), words);
        float[] span = pageView.selectionSpan();
        if (span == null) span = new float[] {y, y};
        card.open(words, source);
        // The buttons have their height only once the card is open.
        View room = (View) panel.getParent();
        int buttons = panel.buttonsHeight(room.getWidth() - room.getPaddingLeft() - room.getPaddingRight());
        panel.show(CardPlace.of(pageView.safeTop(), pageView.safeHeight(), span[0], span[1], Ui.dp(this, 8), buttons,
                Ui.dp(this, words.isPhrase() ? CardPlace.PHRASE_ROOM : CardPlace.WORD_ROOM)));
    }

    private boolean touchPage(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                settleSlide();
                cancelGesture();
                downPage = current;
                if (downPage == null) return false;
                downX = x;
                downY = y;
                downWord = pageView.inHeader(y) ? null : pageView.wordAt(x, y);
                multiTouch = false;
                tapping = true;
                if (velocity == null) velocity = VelocityTracker.obtain(); else velocity.clear();
                velocity.addMovement(event);
                // Off words too: a long press there does nothing, so it must not end up as a tap.
                pageView.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                multiTouch = true;
                if (selected != null) pageView.highlight(null, null);
                if (dimming) finishDimming();
                if (paging) {
                    paging = false;
                    slideTo(0);
                }
                cancelGesture();
            }
            case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                boolean up = event.getActionMasked() == MotionEvent.ACTION_UP;
                if (velocity != null) velocity.addMovement(event);
                if (up) pageView.removeCallbacks(longPress);
                if (selected != null) {
                    stretchSelection(x, y);
                    if (up) {
                        showCard(downWord.block, selected, y);
                        selected = null;
                    }
                    return true;
                }
                float dx = x - downX;
                float dy = y - downY;
                if (Math.hypot(dx, dy) > Ui.dp(this, 18)) {
                    tapping = false;
                    pageView.removeCallbacks(longPress);
                }
                boolean live = !multiTouch && downPage == current;
                if (!dimming && !paging && live && downX < pageView.getWidth() * BRIGHTNESS_STRIP
                        && Math.abs(dy) > Ui.dp(this, 24) && Math.abs(dy) > Math.abs(dx)) {
                    startDimming(downY);   // the way to the threshold counts too
                }
                boolean horizontal = Math.abs(dx) > Ui.dp(this, 24) && Math.abs(dx) > Math.abs(dy);
                if (!dimming && !paging && live && horizontal) startPaging(dx);
                if (paging) {
                    slideOffset = followFinger(dx - pagingFrom);
                    // Only a real neighbour counts as shown: the stretch at the end of the book does not.
                    if (slideOffset != 0 && neighbor(slideOffset < 0) != null) shownSide = Math.signum(slideOffset);
                    pageView.slide(slideOffset);
                    if (up) {
                        velocity.computeCurrentVelocity(1000);
                        releasePaging(velocity.getXVelocity());
                    }
                } else if (dimming) {
                    dim(y);
                    if (up) finishDimming();
                } else if (up && live) {
                    if (horizontal) turn(dx < 0);   // the page could not be moved: turned at once
                    else if (tapping) tap(downX, downY, downWord);
                }
                if (up && velocity != null) {
                    velocity.recycle();
                    velocity = null;
                }
            }
        }
        return true;
    }

    /** The finger has gone far enough sideways: the page follows it from here, and nothing else reacts to it. */
    private void startPaging(float dx) {
        tapping = false;
        pageView.removeCallbacks(longPress);
        card.close();
        if (!beginSlide()) return;
        paging = true;
        pagingFrom = dx;   // the page does not jump by the distance already covered
        slideOffset = 0;
        shownSide = 0;
    }

    private void longPress() {
        if (!tapping || multiTouch || downPage != current) return;
        tapping = false;
        if (downWord == null) return;
        Words word = TapWord.at(book.blocks.get(downWord.block).text, downWord.offset);
        if (word == null) return;
        card.close();
        pressed = word;
        selected = word;
        Ui.buzz(pageView);
        pageView.highlight(downWord, word);
    }

    /** From the pressed word to the one under the finger, within the block and the page. */
    private void stretchSelection(float x, float y) {
        Position hit = pageView.wordNear(x, y, downWord.block);
        if (hit == null) return;
        String text = book.blocks.get(hit.block).text;
        Words word = TapWord.at(text, hit.offset);
        if (word == null) return;
        int start = Math.min(pressed.start, word.start);
        int end = Math.max(pressed.end, word.end);
        if (start == selected.start && end == selected.end) return;
        selected = Words.range(text, start, end);
        pageView.highlight(new Position(hit.block, start), selected);
    }

    /** Forgets a long press which is pending or under way: the finger is gone or the page is another one. */
    private void cancelGesture() {
        pageView.removeCallbacks(longPress);
        if (selected != null) pageView.highlight(null, null);
        selected = null;
        tapping = false;
    }

    // ---------------------------------------------------------------- brightness

    private void startDimming(float y) {
        dimming = true;
        tapping = false;
        pageView.removeCallbacks(longPress);
        dimY = y;
        dimFrom = getWindow().getAttributes().screenBrightness;
        // As in the system: its value can be read without a permission.
        if (dimFrom < 0) dimFrom = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
        level.removeCallbacks(hideLevel);
        level.setVisibility(View.VISIBLE);
    }

    /** The whole height of the text is the whole range, up is brighter. */
    private void dim(float y) {
        int percent = Math.round((dimFrom + (dimY - y) / Math.max(1, pageView.textHeight())) * 100);
        percent = Math.max(1, Math.min(100, percent));
        level.setText(percent + " %");
        setBrightness(percent / 100f);
    }

    private void finishDimming() {
        dimming = false;
        settings.edit().putFloat(PREF_BRIGHTNESS, getWindow().getAttributes().screenBrightness).apply();
        level.postDelayed(hideLevel, LEVEL_MS);
    }

    private void setBrightness(float value) {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = value < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                : Math.max(0.01f, Math.min(1f, value));
        getWindow().setAttributes(attributes);
    }

    // ---------------------------------------------------------------- menu, day and night

    /** Not a PopupMenu: that one has the colors of the system theme, white over the night page. */
    private void showMenu() {
        ListPopupWindow shown = new ListPopupWindow(this);
        menu = shown;
        List<TextView> rows = new ArrayList<>();
        TextView toc = menuRow(rows, R.string.contents);
        toc.setEnabled(!book.toc.isEmpty());
        if (!toc.isEnabled()) toc.setAlpha(.5f);
        menuRow(rows, R.string.library);
        menuRow(rows, R.string.settings);
        CheckedTextView night = (CheckedTextView) menuRow(rows, R.string.night);
        night.setCheckMarkDrawable(checkMark());
        night.setMinHeight(Ui.dp(this, MENU_ROW));   // the line above has made it as low as the mark
        night.setChecked(palette == Pages.Palette.NIGHT);
        int width = 0;
        for (TextView row : rows) {
            row.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            width = Math.max(width, row.getMeasuredWidth());
        }
        GradientDrawable back = new GradientDrawable();
        back.setColor(palette.background);
        back.setCornerRadius(Ui.dp(this, 12));
        back.setStroke(Ui.dp(this, 1), 0x40000000 | (palette.text & 0x00FFFFFF));
        shown.setBackgroundDrawable(back);
        shown.setListSelector(new RippleDrawable(ColorStateList.valueOf(0x40000000 | (palette.text & 0x00FFFFFF)), null,
                new ColorDrawable(Color.WHITE)));
        shown.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int index) { return rows.get(index).getText(); }
            @Override public long getItemId(int index) { return index; }
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int index) { return rows.get(index).isEnabled(); }
            @Override public int getItemViewType(int index) { return IGNORE_ITEM_VIEW_TYPE; }
            @Override public View getView(int index, View recycled, ViewGroup parent) { return rows.get(index); }
        });
        shown.setAnchorView(menuAnchor);
        shown.setDropDownGravity(Gravity.END);
        shown.setWidth(Math.max(width, Ui.dp(this, 200)));
        shown.setModal(true);
        shown.setOnDismissListener(() -> {
            if (menu == shown) menu = null;
        });
        shown.setOnItemClickListener((parent, row, index, id) -> {
            shown.dismiss();
            switch (index) {
                case MENU_CONTENTS -> showContents();
                case MENU_LIBRARY -> showLibrary();
                case MENU_SETTINGS -> startActivity(new Intent(this, SettingsActivity.class));
                case MENU_NIGHT -> chooseTheme(ThemeChoice.toggled(palette == Pages.Palette.NIGHT));
            }
        });
        shown.show();
    }

    private TextView menuRow(List<TextView> rows, int label) {
        // Only the night can be checked; a CheckedTextView would tell TalkBack "not checked" about the others.
        TextView row = label == R.string.night ? new CheckedTextView(this) : new TextView(this);
        row.setText(label);
        row.setTextSize(18);
        row.setTextColor(palette.text);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(Ui.dp(this, MENU_ROW));
        row.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        row.setLayoutParams(new AbsListView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        rows.add(row);
        return row;
    }

    /** The check mark of the system in the color of the page: a box, empty or ticked. */
    private Drawable checkMark() {
        TypedArray theme = obtainStyledAttributes(new int[]{android.R.attr.listChoiceIndicatorMultiple});
        Drawable mark = theme.getDrawable(0).mutate();
        theme.recycle();
        mark.setTint(palette.text);
        return mark;
    }

    @Override public void onBackPressed() { back(); }

    private void back() {
        if (menu != null) menu.dismiss();
        else if (contents != null) contents.dismiss();
        else if (card.isOpen()) card.close();
        else if (getIntent().getBooleanExtra(Guide.BACK_FINISHES, false)) finish();   // the guide opened from Settings
        else if (getIntent().getBooleanExtra(RETURNED, false)) {
            LibraryActivity.cameFrom = null;   // the process may live on until the next start
            finishAffinity();   // with the library below: the next start opens the book
        }
        else showLibrary();
    }

    private void showLibrary() {
        if (!hasLibraryBelow()) startActivity(new Intent(this, LibraryActivity.class));
        finish();
    }

    private boolean hasLibraryBelow() {
        if (isTaskRoot()) return false;
        // The singleTask library is the root of our task. An external viewer can open the reader in its own task.
        ComponentName library = new ComponentName(this, LibraryActivity.class);
        for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks()) {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            // Only directly below: with another reader between, finishing would land in that book.
            if (info != null && info.taskId == getTaskId()) return info.numActivities == 2 && library.equals(info.baseActivity);
        }
        return false;
    }

    private void showContents() {
        if (book == null || pages == null) return;
        Pages layout = pages;
        Position at = anchor != null ? anchor : current.start();
        Dialog shown = TocDialog.show(this, book, layout::pageOfBlock, at, palette, this::goTo);
        contents = shown;
        shown.setOnDismissListener(dialog -> {
            if (contents == shown) contents = null;
        });
    }

    private void goTo(Position position) {
        if (pages == null) return;
        card.close();
        display(pages.containing(position));
        savePosition();
    }

    private void dismissMenus() {
        if (menu != null) menu.dismiss();
        if (contents != null) contents.dismiss();
    }

    private void applyTheme() {
        Pages.Palette shown = isNight(getResources().getConfiguration()) ? Pages.Palette.NIGHT : Pages.Palette.DAY;
        if (shown != palette) {
            // All of these keep the colors they were made with. An open card waits for the next word, see refreshCard.
            settleSlide();
            dismissMenus();
            palette = shown;
            if (!card.isOpen()) refreshCard();
        }
        pageView.setPalette(palette);
        message.setTextColor(palette.text);
        getWindow().setBackgroundDrawable(new ColorDrawable(palette.background));
        Ui.darkBarIcons(getWindow(), false, true);
        getWindow().setNavigationBarContrastEnforced(false);
    }

    private void quiet() { quietUntil = SystemClock.uptimeMillis() + QUIET_MS; }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) dropping = event.getEventTime() < quietUntil;
        return dropping || super.dispatchTouchEvent(event);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (current != null && isVolumeKey(keyCode)) {
            if (event.getRepeatCount() == 0) turn(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        return (current != null && isVolumeKey(keyCode)) || super.onKeyUp(keyCode, event);
    }

    private static boolean isVolumeKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP;
    }

    private void savePosition() {
        if (current == null || anchor == null || bookKey == null) return;
        SharedPreferences.Editor edit = positions.edit().putString(bookKey, book.save(anchor));
        // For the library. Before the pages are counted the percent of the last time stays.
        Pages.Number number = pages.number(current);
        if (number != null && percentKey != null) edit.putInt(percentKey, (int) (100L * number.page() / number.total()));
        edit.apply();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        pageView.updateViewport();
        applyTheme();
    }

    /**
     * The card keeps the colors, sizes and rows it was made with, and the theme may change over an open book. An open card
     * is rebuilt only before the next word is shown: it may be waiting for the answer about AnkiDroid.
     */
    private void refreshCard() {
        if ((getResources().getConfiguration().diff(cardLook) & CARD_CHANGES) == 0) return;
        card.close();
        card.onDestroy();
        ViewGroup overlays = (ViewGroup) panel.getParent();
        int index = overlays.indexOfChild(panel);
        overlays.removeViewAt(index);
        buildCard(overlays, index);
        if (started) card.onStart();
    }

    private void buildCard(ViewGroup overlays, int index) {
        cardLook = new Configuration(getResources().getConfiguration());
        panel = new CardPanel(this, () -> keyboardUp);
        panel.setVisibility(View.GONE);
        panel.setClickable(true);
        card = new WordCard(this, () -> {
            panel.setVisibility(View.GONE);
            pageView.highlight(null, null);
            quiet();
        }, CardConfig.CARD, Translators.source(this));
        panel.add(card, getColor(R.color.surface));
        overlays.addView(panel, index, new FrameLayout.LayoutParams(MATCH_PARENT, 0, Gravity.BOTTOM));
    }

    private int fontSetting() {
        if (fontOverride > 0) return fontOverride;
        int font = settings.getInt(SettingsActivity.FONT_PX, DEFAULT_FONT_PX);
        return font > 0 ? font : DEFAULT_FONT_PX;
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        card.onStart();
    }

    @Override protected void onStop() {
        started = false;
        card.onStop();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        if (themeOverrideChanged()) recreate();
        setBrightness(settings.getFloat(PREF_BRIGHTNESS, -1f));
        // Back from the settings: the theme and the font size may have changed there.
        applyTheme();
        int font = fontSetting();
        if (font != fontPx) {
            fontPx = font;
            reflow();
        }
    }

    @Override protected void onPause() {
        settleSlide();
        savePosition();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (unregisterBack != null) unregisterBack.run();
        cancelGesture();
        clearSlide();
        if (velocity != null) velocity.recycle();
        dismissMenus();
        card.onDestroy();
        worker.shutdownNow();
        dropPictures();
        pageView.close();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        card.onRequestPermissionsResult(requestCode);
    }
}
