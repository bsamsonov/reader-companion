package com.bvs.readercompanion;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The lower half of the screen: senses of the tapped word, marked in the text above. The chosen senses (the first one unless
 * the owner taps others) go to Anki and to words.tsv. Main thread only; the dictionary and Anki work on their own.
 */
final class WordCard extends LinearLayout {
    static final int REQ_ANKI = 3;
    static final String PREFS = "settings";
    private static final String TAG = "ReaderCompanion";
    private static final String EXPORT_NAME = "reader_words.tsv";
    private static final String TRANSLATOR = "com.google.android.apps.translate";
    private static final String CHATGPT = "com.openai.chatgpt";

    /** One for the process: the dictionary file must not be unpacked by two threads. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static Dicts.Opened dict;   // worker only

    private final Activity activity;
    private final Runnable onClosed;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Height in dp of a row of buttons: the smallest comfortable one, the rest of the card is for the translations. */
    private static final int ROW = 48;
    /**
     * Height in dp of {@link #buttons}: the row of translators, a gap and the row of Anki and Close. On a wide screen all
     * of them make one row: it is too low for two, nothing would be left for the senses.
     */
    final int buttonsHeight;
    /** For the bar at the bottom of the screen, shown together with the card. */
    final LinearLayout buttons;
    private final TextView title;
    private final LinearLayout senses;
    private final ScrollView scroll;
    private final Button add, translateWord;

    private Words words;
    private String sentence = "";
    private String source = "";
    /** Chosen senses and the headword they belong to. */
    private final List<WordDict.Sense> chosen = new ArrayList<>();
    private WordDict.Entry entry;
    /** Of the dictionary that has answered: the setting may change while the card is open. */
    private String lang = TargetLang.BUILT_IN;
    private boolean ankiAvailable, fileOnly;
    /** A selected phrase the dictionary does not have: nothing to add, and the translator gets the phrase itself. */
    private boolean unknownPhrase;
    private final Map<WordDict.Sense, View> rows = new LinkedHashMap<>();

    WordCard(Activity activity, Runnable onClosed) {
        super(activity);
        this.activity = activity;
        this.onClosed = onClosed;
        setOrientation(VERTICAL);
        setPadding(dp(20), dp(4), dp(8), 0);
        android.graphics.drawable.GradientDrawable back = Ui.rounded(activity, R.color.surface, 0);
        float r = dp(20);
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        setBackground(back);
        setElevation(dp(12));
        setClickable(true);   // taps between the rows must not reach the text
        setVisibility(GONE);

        title = text(20);
        title.setPadding(0, dp(8), dp(12), dp(4));
        addView(title);
        senses = new LinearLayout(activity);
        senses.setOrientation(VERTICAL);
        scroll = new ScrollView(activity);
        scroll.setScrollbarFadingEnabled(false);   // there is more below
        Ui.scrollbar(scroll, activity.getColor(R.color.text));
        scroll.setPadding(0, 0, dp(12), 0);
        scroll.addView(senses);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        boolean wide = activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        buttonsHeight = wide ? ROW : ROW + 8 + ROW;
        buttons = new LinearLayout(activity);
        buttons.setOrientation(wide ? HORIZONTAL : VERTICAL);
        buttons.setVisibility(GONE);
        LinearLayout translators = new LinearLayout(activity);
        translateWord = translator(() -> translate(words.word()));
        translators.addView(translateWord, share());
        Button translateSentence = translator(() -> translate(sentence));
        translateSentence.setText(R.string.translate_sentence);
        translators.addView(translateSentence, share());
        Button chatGpt = translator(this::askChatGpt);
        chatGpt.setText(R.string.ask_chatgpt);
        // As wide as its short label; the translate buttons share the rest.
        translators.addView(chatGpt, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LayoutParams translatorsRow = wide ? new LayoutParams(0, dp(ROW), 3)
                : new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW));
        if (wide) {
            translatorsRow.gravity = Gravity.CENTER_VERTICAL;
            translatorsRow.setMarginEnd(dp(12));
        } else {
            translatorsRow.bottomMargin = dp(8);
        }
        buttons.addView(translators, translatorsRow);

        LinearLayout actions = new LinearLayout(activity);
        // The filled button is the useful one: a tap beside the card, on the word again or Back closes it as well.
        add = Ui.bigButton(activity, true);
        add.setTextSize(17);
        add.setOnClickListener(v -> { Ui.buzz(v); add(); });
        LayoutParams main = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2);
        main.setMarginEnd(dp(12));
        actions.addView(add, main);
        Button close = Ui.bigButton(activity, false);
        close.setText(R.string.close);
        close.setTextSize(17);
        close.setOnClickListener(v -> { Ui.buzz(v); close(); });
        actions.addView(close, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        buttons.addView(actions, wide ? new LayoutParams(0, dp(ROW), 2)
                : new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW)));
    }

    /** A button of the upper row: outlined, its label in two lines if it has to. */
    private Button translator(Runnable action) {
        Button b = Ui.button(activity, false);
        Ui.style(b, Ui.OUTLINE);
        b.setMaxLines(2);
        // With a large system font the longest label would lose its end.
        b.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setOnClickListener(v -> { if (words != null) action.run(); });
        return b;
    }

    private LayoutParams share() {
        LayoutParams params = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        params.setMarginEnd(dp(8));
        return params;
    }

    /** Pale when the dictionary has nothing: one filled button at a time. */
    private void styleAdd(int style) {
        Ui.style(add, style);
        add.setPadding(0, 0, 0, 0);
    }

    /** Filled when the dictionary has nothing and the translator is the way on. */
    private void styleTranslateWord(int style) {
        Ui.style(translateWord, style);
        translateWord.setPadding(dp(8), 0, dp(8), 0);
    }

    boolean isOpen() { return getVisibility() == VISIBLE; }

    void setAnkiAvailable(boolean available) {
        ankiAvailable = available;
        add.setText(WordActions.saveLabel(ankiAvailable, fileOnly));
    }

    void close() {
        if (!isOpen()) return;
        words = null;
        setVisibility(GONE);
        buttons.setVisibility(GONE);
        onClosed.run();
    }

    void open(Words w, String source) {
        words = w;
        this.source = source;
        chosen.clear();
        rows.clear();
        entry = null;
        lang = Dicts.current(activity);
        unknownPhrase = false;
        fileOnly = false;
        senses.removeAllViews();
        scroll.scrollTo(0, 0);
        int[] s = w.sentence();
        sentence = w.text.substring(s[0], s[1]);
        translateWord.setText(w.isPhrase() ? R.string.translate_phrase : R.string.translate_word);
        styleTranslateWord(Ui.OUTLINE);
        styleAdd(Ui.MAIN);
        message(activity.getString(R.string.dict_loading));
        add.setText(WordActions.saveLabel(ankiAvailable, fileOnly));
        add.setEnabled(false);
        setVisibility(VISIBLE);
        buttons.setVisibility(VISIBLE);
        Context app = activity.getApplicationContext();
        WORKER.execute(() -> {
            List<WordDict.Entry> found = new ArrayList<>();
            String error = null, foundLang = null;
            long started = System.nanoTime();
            try {
                Dicts.Opened opened = dict(app);
                WordDict d = opened.dict();
                foundLang = opened.lang();
                for (String e : w.expressions()) for (WordDict.Entry x : d.lookup(e)) addNew(found, x);
                for (WordDict.Entry x : d.lookup(w.word())) addNew(found, x);
                EntryOrder.sort(w, found);
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "dictionary", e);
                error = String.valueOf(e.getMessage());
            }
            Log.d(TAG, "lookup " + (System.nanoTime() - started) / 1000 + " us");
            String failed = error, answered = foundLang;
            main.post(() -> {
                if (words != w) return;
                if (answered != null) lang = answered;
                show(found, failed);
            });
        });
    }

    /** The word and what has become of it, in one line while it fits. */
    private void message(String message) {
        String word = words.word();
        // A long selection must not push the message and the senses off the card.
        if (word.length() > 90) word = word.substring(0, 89) + "…";
        SpannableStringBuilder t = new SpannableStringBuilder(word);
        int end = t.length();
        t.setSpan(new StyleSpan(Typeface.BOLD), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setSpan(new ForegroundColorSpan(activity.getColor(R.color.accent)), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!message.isEmpty()) {
            t.append("   ").append(message);
            t.setSpan(new RelativeSizeSpan(0.7f), end, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setSpan(new ForegroundColorSpan(activity.getColor(R.color.muted)), end, t.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        title.setText(t);
    }

    private static void addNew(List<WordDict.Entry> list, WordDict.Entry e) {
        for (WordDict.Entry x : list) if (x.headword.equals(e.headword)) return;
        list.add(e);
    }

    private void show(List<WordDict.Entry> found, String error) {
        for (WordDict.Entry e : found) {
            // The title says it already; further down a headword also ends the senses of the one above.
            if (e != found.get(0) || !e.headword.equalsIgnoreCase(words.word())) {
                TextView head = text(20);
                head.setTypeface(Typeface.DEFAULT_BOLD);
                head.setText(e.headword);
                head.setTextColor(activity.getColor(R.color.accent));
                head.setPadding(0, dp(6), 0, dp(2));
                senses.addView(head);
            }
            List<List<WordDict.Sense>> groups = SenseGroups.byPos(e.senses);
            for (List<WordDict.Sense> group : groups) {
                String label = SenseGroups.posLabel(group.get(0).pos);
                // Untagged senses after tagged ones must not read as part of the group above.
                if (label.isEmpty() && group != groups.get(0)) label = "other";
                if (!label.isEmpty()) {
                    TextView header = text(13);
                    header.setText(label);
                    header.setTextColor(activity.getColor(R.color.muted));
                    header.setPadding(dp(12), dp(6), dp(12), dp(2));
                    senses.addView(header);
                }
                for (WordDict.Sense s : group) addSense(e, s);
            }
        }
        if (!found.isEmpty() && !found.get(0).senses.isEmpty()) toggle(found.get(0), found.get(0).senses.get(0));
        message(error != null ? error : found.isEmpty() ? activity.getString(R.string.not_in_dict) : "");
        // A word without a translation can still be kept in the file; a phrase cannot.
        unknownPhrase = words.isPhrase() && found.isEmpty();
        fileOnly = found.isEmpty() && !unknownPhrase;
        if (found.isEmpty() && error == null) {
            styleTranslateWord(Ui.MAIN);
            styleAdd(Ui.SECOND);
            TextView hint = text(14);
            hint.setText(R.string.translate_hint);
            hint.setTextColor(activity.getColor(R.color.muted));
            hint.setPadding(0, dp(4), 0, 0);
            senses.addView(hint);
        }
        add.setText(WordActions.saveLabel(ankiAvailable, fileOnly));
        add.setEnabled(!unknownPhrase);
    }

    private void addSense(WordDict.Entry e, WordDict.Sense s) {
        SpannableStringBuilder t = new SpannableStringBuilder(s.translations);
        if (!s.gloss.isEmpty()) {
            int from = t.length();
            t.append("\n").append(s.gloss);
            t.setSpan(new RelativeSizeSpan(0.78f), from, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setSpan(new ForegroundColorSpan(activity.getColor(R.color.muted)), from, t.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView row = text(18);
        row.setText(t);
        row.setPadding(dp(12), dp(4), dp(12), dp(4));
        row.setMinHeight(dp(ROW));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOnClickListener(v -> { Ui.buzz(v); toggle(e, s); });
        rows.put(s, row);
        senses.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Senses of one headword can be combined; one of another headword starts over. */
    private void toggle(WordDict.Entry e, WordDict.Sense s) {
        if (entry != e) chosen.clear();
        entry = e;
        if (!chosen.remove(s)) chosen.add(s);
        for (Map.Entry<WordDict.Sense, View> r : rows.entrySet()) {
            r.getValue().setBackground(chosen.contains(r.getKey()) ? Ui.rounded(activity, R.color.selected, 10) : null);
        }
        add.setEnabled(!chosen.isEmpty());
    }

    // ---------------------------------------------------------------- buttons

    private void add() {
        if (words == null) return;
        if (entry != null && ankiAvailable && !AnkiDroid.hasPermission(activity) && !asked) {
            asked = true;
            activity.requestPermissions(new String[]{AnkiDroid.PERMISSION}, REQ_ANKI);
            return;   // goes on in onPermission()
        }
        save();
    }

    /** The system asks once per start of the app; after a refusal words still go to the file. */
    private boolean asked;

    void onPermission() { if (isOpen()) save(); }

    private void save() {
        Words w = words;
        List<String> translations = new ArrayList<>();
        for (WordDict.Sense s : chosen) translations.add(s.translations);
        Card card = new Card(entry == null ? w.word() : entry.headword, "", String.join("; ", translations),
                sentence, source, lang);
        Context app = activity.getApplicationContext();
        String deck = TargetLang.deck(Dicts.settings(app), lang);
        boolean available = ankiAvailable;
        add.setEnabled(false);
        message(activity.getString(R.string.adding));
        WORKER.execute(() -> {
            String result = save(app, card, deck, available);
            main.post(() -> { if (words == w) message(result); });
        });
    }

    static File wordsFile(Context context) { return new File(context.getExternalFilesDir(null), "words.tsv"); }

    private static String save(Context c, Card card, String deck, boolean ankiAvailable) {
        File file = wordsFile(c);
        try {
            new WordsTsv(file).add(card, LocalDate.now());
        } catch (IOException e) {
            Log.e(TAG, "words.tsv", e);
            return c.getString(R.string.not_saved, e.getMessage());
        }
        String copy = export(c, file);
        if (card.translation.isEmpty()) return onlyFile(c, copy, R.string.no_translation);
        if (!ankiAvailable) return onlyFile(c, copy, R.string.no_ankidroid);
        switch (new AnkiDroid(c, deck, card.lang).add(card)) {
            case ADDED: return c.getString(R.string.added, deck);
            case DUPLICATE: return c.getString(R.string.duplicate);
            case NO_ANKIDROID: return onlyFile(c, copy, R.string.no_ankidroid);
            case NO_PERMISSION: return onlyFile(c, copy, R.string.no_permission);
            default: return onlyFile(c, copy, R.string.anki_failed);
        }
    }

    private static String onlyFile(Context c, String copy, int why) {
        return copy == null ? c.getString(R.string.only_file_inside, c.getString(why))
                : c.getString(R.string.only_file, copy, c.getString(why));
    }

    /**
     * A copy in Downloads, for the import of AnkiDroid: other apps can't open a file in Android/data.
     * The old copy goes only when the new one can be seen.
     * Returns the name of the copy, null if there is none.
     */
    private static String export(Context c, File file) {
        ContentResolver resolver = c.getContentResolver();
        Uri copy = null;
        try {
            Map<Uri, String> old = exported(resolver);
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, EXPORT_NAME);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/tab-separated-values");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            copy = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
            if (copy == null) throw new IOException("no entry in Downloads");
            try (OutputStream out = resolver.openOutputStream(copy)) {
                if (out == null) throw new IOException("no file in Downloads");
                Files.copy(file.toPath(), out);
            }
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(copy, values, null, null) != 1) throw new IOException("not published in Downloads");
            return replaceOld(resolver, old, copy);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "copy in Downloads", e);
            try {
                if (copy != null) resolver.delete(copy, null, null);
            } catch (RuntimeException e2) {
                Log.e(TAG, "unfinished copy in Downloads", e2);
            }
            return null;
        }
    }

    /**
     * The new copy is already there, with "(1)" or "(2)" in its name if the plain one was taken. Then it gets the name
     * of our old copy, so the name stays the same from word to word; a file of an earlier install can't be touched
     * and keeps the plain one. Returns the name in the end.
     */
    private static String replaceOld(ContentResolver resolver, Map<Uri, String> old, Uri copy) {
        try {
            String free = null;
            for (Map.Entry<Uri, String> e : old.entrySet()) {
                if (resolver.delete(e.getKey(), null, null) != 1) continue;
                if (free == null || e.getValue().equals(EXPORT_NAME)) free = e.getValue();
            }
            if (free != null && !EXPORT_NAME.equals(name(resolver, copy))) {
                ContentValues name = new ContentValues();
                name.put(MediaStore.MediaColumns.DISPLAY_NAME, free);
                resolver.update(copy, name, null, null);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "old copy in Downloads", e);
        }
        String name = name(resolver, copy);
        return name == null ? EXPORT_NAME : name;
    }

    private static String name(ContentResolver resolver, Uri copy) {
        try (Cursor row = resolver.query(copy, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            return row != null && row.moveToFirst() ? row.getString(0) : null;
        } catch (RuntimeException e) {
            Log.w(TAG, "name of the copy in Downloads", e);
            return null;
        }
    }

    /**
     * Our earlier copies, unfinished ones too. Without a permission only our own files are found here.
     * A copy the owner has renamed or moved to a folder is his.
     */
    private static Map<Uri, String> exported(ContentResolver resolver) {
        Uri downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Bundle query = new Bundle();
        Uri queryUri = downloads;
        if (Build.VERSION.SDK_INT >= 30) Api30.matchPending(query);
        else queryUri = MediaStore.setIncludePending(downloads);    // Android 10
        query.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, MediaStore.MediaColumns.RELATIVE_PATH + " = ?");
        query.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                new String[]{Environment.DIRECTORY_DOWNLOADS + "/"});
        Map<Uri, String> found = new LinkedHashMap<>();
        try (Cursor rows = resolver.query(queryUri, new String[]{MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME}, query, null)) {
            while (rows != null && rows.moveToNext()) {
                String name = rows.getString(1);
                if (name != null && name.matches("reader_words( \\(\\d+\\))?\\.tsv")) {
                    found.put(ContentUris.withAppendedId(downloads, rows.getLong(0)), name);
                }
            }
        }
        return found;
    }

    /** The word, the phrase or its sentence in Google Translate, for what the dictionary can't tell. */
    private void translate(String text) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(TRANSLATOR)
                    .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                    .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true));
        } catch (ActivityNotFoundException e) {
            // No Translate app: the same text on the Google Translate site in a browser.
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, translateUri(text, lang)));
            } catch (ActivityNotFoundException noBrowser) {
                message(activity.getString(R.string.no_translator));
            }
        }
    }

    static Uri translateUri(String text, String lang) {
        return Uri.parse("https://translate.google.com/").buildUpon()
                .appendQueryParameter("sl", "en").appendQueryParameter("tl", lang)
                .appendQueryParameter("text", text).appendQueryParameter("op", "translate").build();
    }

    /** The tapped word or phrase and its sentence in the ChatGPT app or, without it, on its site. */
    private void askChatGpt() {
        String prompt = activity.getString(R.string.chatgpt_prompt, words.word(), sentence, TargetLang.english(lang));
        try {
            activity.startActivity(new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(CHATGPT)
                    .putExtra(Intent.EXTRA_TEXT, prompt));
        } catch (ActivityNotFoundException e) {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://chatgpt.com/").buildUpon()
                        .appendQueryParameter("q", prompt).build()));
            } catch (ActivityNotFoundException noBrowser) {
                message(activity.getString(R.string.no_chatgpt));
            }
        }
    }

    // ---------------------------------------------------------------- dictionary

    /** Unpacks the dictionary ahead of the first tap. */
    static void prepare(Context app) {
        WORKER.execute(() -> {
            try { dict(app); } catch (IOException | RuntimeException e) { Log.e(TAG, "dictionary", e); }
        });
    }

    private static Dicts.Opened dict(Context app) throws IOException {
        Dicts.Opened downloaded = Dicts.open(app, dict);
        if (downloaded != null) return dict = downloaded;
        if (dict != null && dict.lang().equals(TargetLang.BUILT_IN)) return dict;
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        File file = new File(app.getNoBackupFilesDir(), "dict.tsv");
        long installed;
        try {
            installed = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        if (!file.exists() || p.getLong("dict", 0) != installed) {
            File part = new File(file.getPath() + ".part");
            try (InputStream in = app.getAssets().open("dict.tsv")) {
                Files.copy(in, part.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            if (!part.renameTo(file)) throw new IOException("can't rename " + part);
            p.edit().putLong("dict", installed).apply();
        }
        return dict = new Dicts.Opened(TargetLang.BUILT_IN, "", new WordDict(file));
    }

    // ---------------------------------------------------------------- views

    private TextView text(int sp) {
        TextView t = new TextView(activity);
        t.setTextSize(sp);
        t.setTextColor(activity.getColor(R.color.text));
        return t;
    }

    private int dp(int n) { return Ui.dp(activity, n); }
}
