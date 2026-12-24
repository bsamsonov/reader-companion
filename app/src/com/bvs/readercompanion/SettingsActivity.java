package com.bvs.readercompanion;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.StaticLayout;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import io.github.bsamsonov.listenreadkit.anki.AnkiDroid;
import io.github.bsamsonov.listenreadkit.core.TargetLang;
import io.github.bsamsonov.listenreadkit.core.WordActions;
import io.github.bsamsonov.listenreadkit.core.WordsTsv;
import io.github.bsamsonov.listenreadkit.ui.ThemedActivity;
import io.github.bsamsonov.listenreadkit.ui.TranslationLanguage;
import io.github.bsamsonov.listenreadkit.ui.TranslationSettings;
import io.github.bsamsonov.listenreadkit.ui.WordCard;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class SettingsActivity extends ThemedActivity {
    static final String FOLDER = "folder", FONT_PX = "font_px", NIGHT = "night";
    static final String BRIGHTNESS = "brightness", OPEN_LAST = "open_last";
    static final int DEFAULT_FONT_PX = 65;
    static final int PICK_FOLDER = 1;
    private static final int MIN_FONT_PX = 40, MAX_FONT_PX = 120;
    private static final ExecutorService ANKI_WORKER = Executors.newSingleThreadExecutor();

    private record Transfer(CompletableFuture<WordActions.Counts> result) {}

    // Lewis Carroll, Alice's Adventures in Wonderland, chapter I (public domain).
    private static final String SAMPLE = "Alice was beginning to get very tired of sitting by her sister on the bank, "
            + "and of having nothing to do: once or twice she had peeped into the book her sister was reading, "
            + "but it had no pictures or conversations in it.";

    private SharedPreferences settings;
    private SettingsSnapshot original;
    private boolean binding;
    private Button undo, transferButton;
    private TextView folderName, fontLabel, ankiStatus, transferStatus;
    private SampleView sample;
    private EditText deck;
    private TextView brightnessLabel;
    private SeekBar brightness, font;
    private Spinner theme;
    private Switch openLast, system;
    private Transfer transfer;
    /** The result for the library; a screen built anew, as for another theme, has to set it again. */
    private int result;
    private boolean transferring;
    private String pendingDeck;
    private Button language;
    private TranslationSettings translation;
    /** Kept in a field: the preferences hold their listeners weakly. The language may arrive by a download. */
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (preferences, key) -> {
        if (TargetLang.PREF.equals(key)) languageChanged();
        else updateUndo();
    };
    /** The language whose deck is in the field. */
    private String deckLang = TargetLang.BUILT_IN;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.settings);
        if (getActionBar() != null) getActionBar().hide();
        settings = getSharedPreferences(WordCard.PREFS, MODE_PRIVATE);
        if (savedInstanceState != null) {
            original = (SettingsSnapshot) savedInstanceState.getSerializable("original");
            pendingDeck = savedInstanceState.getString("pendingDeck");
            result(savedInstanceState.getInt("result"));
        }
        if (original == null) original = new SettingsSnapshot(settings.getAll(), Translators.undoDefaults());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = Ui.safeInsets(insets, true);
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        root.addView(header(), MATCH_PARENT, WRAP_CONTENT);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);   // keeps its place when the theme is changed here
        Ui.scrollbar(scroll, getColor(R.color.text));
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Ui.dp(this, 16);
        content.setPadding(padding, padding, padding, padding);
        content.setFocusableInTouchMode(true);
        scroll.addView(content);

        fontLabel = new TextView(this);
        add(content, fontLabel, WRAP_CONTENT);
        font = new SeekBar(this);
        Ui.tint(font);
        font.setId(android.R.id.progress);
        font.setSaveEnabled(false);
        fontLabel.setLabelFor(font.getId());
        font.setMin(MIN_FONT_PX);
        font.setMax(MAX_FONT_PX);
        content.addView(font, MATCH_PARENT, WRAP_CONTENT);

        sample = new SampleView(this);
        sample.setPadding(padding, padding, padding, padding);
        add(content, sample, WRAP_CONTENT);

        addThemeChoice(content);

        brightnessLabel = new TextView(this);
        add(content, brightnessLabel, WRAP_CONTENT);
        brightness = new SeekBar(this);
        Ui.tint(brightness);
        brightness.setId(android.R.id.secondaryProgress);
        brightness.setSaveEnabled(false);
        brightnessLabel.setLabelFor(brightness.getId());
        brightness.setMin(1);
        brightness.setMax(100);
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int percent, boolean fromUser) {
                showBrightness(percent);
                if (!fromUser) return;
                // The window of this screen takes the value at once, so the result is seen while the slider moves.
                setWindowBrightness(percent / 100f);
                apply(settings.edit().putFloat(BRIGHTNESS, percent / 100f));
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        content.addView(brightness, MATCH_PARENT, WRAP_CONTENT);
        system = new Switch(this);
        Ui.tint(system);
        system.setText(R.string.settings_system_brightness);
        system.setMinHeight(Ui.dp(this, 48));
        system.setOnCheckedChangeListener((v, checked) -> {
            if (binding) return;
            brightness.setEnabled(!checked);
            if (checked) brightness.setProgress(systemPercent());
            float value = checked ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : brightness.getProgress() / 100f;
            setWindowBrightness(value);
            apply(settings.edit().putFloat(BRIGHTNESS, value));
        });
        add(content, system, WRAP_CONTENT);

        openLast = new Switch(this);
        Ui.tint(openLast);
        openLast.setText(R.string.settings_open_last);
        openLast.setOnCheckedChangeListener((v, checked) -> {
            if (!binding) apply(settings.edit().putBoolean(OPEN_LAST, checked));
        });
        openLast.setMinHeight(Ui.dp(this, 48));
        add(content, openLast, WRAP_CONTENT);

        language = settingsButton(R.string.settings_language);
        language.setOnClickListener(v -> startActivity(TranslationLanguage.screen(this)));
        add(content, language, WRAP_CONTENT);
        addTranslationControls(content);

        deck = new EditText(this);
        deck.setSingleLine(true);
        deck.setSaveEnabled(false);
        deck.setInputType(InputType.TYPE_CLASS_TEXT);
        deck.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (binding) return;
                String name = Whitespace.strip(text.toString());
                SharedPreferences.Editor edit = settings.edit();
                apply(name.isEmpty() ? edit.remove(TargetLang.deckKey(deckLang)) : edit.putString(TargetLang.deckKey(deckLang), name));
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        TextView deckLabel = new TextView(this);
        deckLabel.setText(R.string.settings_deck);
        deck.setId(android.R.id.edit);
        deckLabel.setLabelFor(deck.getId());
        add(content, deckLabel, WRAP_CONTENT);
        content.addView(deck, MATCH_PARENT, WRAP_CONTENT);
        addAnkiControls(content);

        folderName = new TextView(this);
        folderName.setTextSize(18);
        add(content, folderName, WRAP_CONTENT);
        Button change = settingsButton(R.string.settings_change_folder);
        change.setOnClickListener(v -> chooseFolder(this));
        add(content, change, WRAP_CONTENT);

        addAbout(content);
        font.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int size, boolean fromUser) {
                previewSize(size);
                if (fromUser) apply(settings.edit().putInt(FONT_PX, size));
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        bindSettings();
        if (savedInstanceState != null) transferStatus.setText(savedInstanceState.getCharSequence("transferStatus"));
        setContentView(root);
        Ui.screenBackground(this);
        if (getLastNonConfigurationInstance() instanceof Transfer running) watchTransfer(running);
    }

    private LinearLayout header() {
        LinearLayout header = Ui.header(this, R.string.settings);
        undo = Ui.button(this, false);
        undo.setText(R.string.settings_undo);
        undo.setMaxLines(2);
        undo.setMaxWidth(Ui.dp(this, getResources().getConfiguration().screenWidthDp / 2));
        undo.setMinHeight(Ui.dp(this, 48));
        undo.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        undo.setOnClickListener(v -> undoChanges());
        header.addView(undo, WRAP_CONTENT, WRAP_CONTENT);
        return header;
    }

    /** The theme: a row with the choice and a drop-down list; the order is that of {@link ThemeChoice#at}. */
    private void addThemeChoice(LinearLayout content) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 48));
        TextView label = new TextView(this);
        label.setText(R.string.kit_settings_theme);
        label.setTextColor(getColor(R.color.text));
        label.setTextSize(16);
        row.addView(label, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        theme = new Spinner(this, Spinner.MODE_DROPDOWN);
        theme.setId(R.id.theme);   // lasting: by it the focus of a keyboard comes back after the screen is built anew
        theme.setSaveEnabled(false);
        theme.setMinimumHeight(Ui.dp(this, 48));
        label.setLabelFor(theme.getId());
        ArrayAdapter<String> options = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, new String[]{
                getString(R.string.kit_theme_system), getString(R.string.kit_theme_day), getString(R.string.kit_theme_night)}) {
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                return styled(super.getView(index, recycled, parent), R.color.accent);
            }

            @Override public View getDropDownView(int index, View recycled, ViewGroup parent) {
                View option = super.getDropDownView(index, recycled, parent);
                // The mark of the choice is of the color of the app, not of the phone.
                if (option instanceof CheckedTextView mark) {
                    mark.setCheckMarkTintList(ColorStateList.valueOf(getColor(R.color.accent)));
                }
                return styled(option, index == savedTheme() ? R.color.accent : R.color.text);
            }

            private View styled(View option, int color) {
                TextView text = (TextView) option;
                text.setTextSize(16);
                text.setTextColor(getColor(color));
                return option;
            }
        };
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        theme.setAdapter(options);
        theme.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        theme.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> list, View option, int index, long id) {
                // Called after a layout, also for a selection made by showTheme(): that one is the saved choice already.
                if (index == savedTheme()) return;
                chooseTheme(ThemeChoice.at(index));
                updateUndo();
            }

            @Override public void onNothingSelected(AdapterView<?> list) {}
        });
        row.setOnClickListener(v -> theme.performClick());
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // the list itself speaks and opens
        row.addView(theme, WRAP_CONTENT, WRAP_CONTENT);
        add(content, row, WRAP_CONTENT);
    }

    private int savedTheme() { return ThemeChoice.index(ThemeChoice.of(settings.getAll())); }

    private void showTheme() { theme.setSelection(savedTheme()); }

    private void bindSettings() {
        binding = true;
        showTheme();
        openLast.setChecked(settings.getBoolean(OPEN_LAST, true));
        float value = settings.getFloat(BRIGHTNESS, WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
        boolean useSystem = value < 0;
        system.setChecked(useSystem);
        brightness.setEnabled(!useSystem);
        brightness.setProgress(useSystem ? systemPercent() : clampPercent(Math.round(value * 100)));
        showBrightness(brightness.getProgress());
        setWindowBrightness(useSystem ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : value);
        showLanguage(TranslationLanguage.code(this));
        font.setProgress(settings.getInt(FONT_PX, DEFAULT_FONT_PX));
        previewPalette(isNight(getResources().getConfiguration()));
        previewSize(font.getProgress());
        showFolder();
        binding = false;
        updateUndo();
    }

    /** Every language has a deck of its own. */
    private void showLanguage(String lang) {
        language.setText(getString(R.string.settings_language_is, TranslationLanguage.name(this)));
        boolean outer = binding;
        binding = true;
        deckLang = lang;
        deck.setHint(TargetLang.defaultDeck(AnkiNames.DECK, lang));
        deck.setText(TargetLang.deck(settings.getAll(), AnkiNames.DECK, lang));
        binding = outer;
    }

    /** Chosen on the next screen, or downloaded while this one is open. The field is left alone if nothing has changed. */
    private void languageChanged() {
        String lang = TranslationLanguage.code(this);
        if (!lang.equals(deckLang)) {
            showLanguage(lang);
            refreshTranslation();
        }
        String before = original.language();
        if (!before.equals(settings.getString(TargetLang.PREF, TargetLang.BUILT_IN)) && !before.equals(TargetLang.BUILT_IN)
                && !TranslationLanguage.isInstalled(this, before)) {
            original.forgetLanguage();
        }
        updateUndo();
    }

    /** The controls of the translation source, in rows of this screen. */
    private void addTranslationControls(LinearLayout content) {
        translation = Translators.settings();
        if (translation == null) return;
        View controls = translation.create(this, settings, (title, value, action) -> {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, 48));
            TextView name = new TextView(this);
            name.setText(title);
            name.setTextColor(getColor(R.color.text));
            name.setTextSize(16);
            row.addView(name);
            row.addView(value);
            TypedValue ripple = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            row.setBackgroundResource(ripple.resourceId);
            row.setOnClickListener(v -> {
                action.run();
                updateUndo();
            });
            return row;
        });
        // Without controls there is nothing to refresh.
        if (controls == null) translation = null;
        else add(content, controls, WRAP_CONTENT);
    }

    private void refreshTranslation() {
        if (translation != null) translation.refresh(deckLang);
    }

    @Override protected void onPause() {
        super.onPause();
        settings.unregisterOnSharedPreferenceChangeListener(changes);
    }

    private void undoChanges() {
        boolean theme = ThemeChoice.changed(original.night(), ThemeChoice.of(settings.getAll()));
        SharedPreferences.Editor edit = settings.edit();
        original.restore(settings.getAll(), (key, value) -> {
            if (value == null) edit.remove(key);
            else if (value instanceof Boolean flag) edit.putBoolean(key, flag);
            else if (value instanceof Float level) edit.putFloat(key, level);
            else if (value instanceof Integer size) edit.putInt(key, size);
            else if (value instanceof Long number) edit.putLong(key, number);
            else edit.putString(key, (String) value);
        });
        edit.apply();
        bindSettings();
        refreshTranslation();
        result(RESULT_CANCELED);
        // Not only the key: Android 12 and newer keeps the mode of the app itself.
        if (theme) chooseTheme(original.night());
    }

    private void result(int code) {
        result = code;
        setResult(code);
    }

    private void apply(SharedPreferences.Editor edit) {
        edit.apply();
        updateUndo();
    }

    private void updateUndo() {
        Map<String, ?> now = settings.getAll();
        boolean changed = original.differsFrom(now) || ThemeChoice.changed(original.night(), ThemeChoice.of(now));
        undo.setVisibility(changed ? View.VISIBLE : View.GONE);
    }

    private void addAnkiControls(LinearLayout content) {
        ankiStatus = new TextView(this);
        ankiStatus.setTextColor(getColor(R.color.muted));
        add(content, ankiStatus, WRAP_CONTENT);
        transferButton = settingsButton(R.string.settings_transfer);
        transferButton.setOnClickListener(v -> requestTransfer());
        add(content, transferButton, WRAP_CONTENT);
        transferStatus = new TextView(this);
        transferStatus.setTextColor(getColor(R.color.muted));
        transferStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(content, transferStatus, WRAP_CONTENT);
    }

    @Override protected void onResume() {
        super.onResume();
        if (themeOverrideChanged()) recreate();
        // Another Settings, opened from the user guide, may have changed the choice and not the look of this one.
        showTheme();
        updateUndo();
        settings.registerOnSharedPreferenceChangeListener(changes);
        languageChanged();
        refreshTranslation();
        updateAnkiControls();
    }

    private void updateAnkiControls() {
        boolean available = AnkiDroid.isAvailable(this);
        int message = !available ? R.string.settings_anki_missing
                : AnkiDroid.hasPermission(this) ? 0 : R.string.settings_anki_no_access;
        ankiStatus.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) ankiStatus.setText(message);
        transferButton.setVisibility(available ? View.VISIBLE : View.GONE);
        transferButton.setEnabled(!transferring && pendingDeck == null);
        transferStatus.setVisibility(transferStatus.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void requestTransfer() {
        if (pendingDeck != null || transferring || !AnkiDroid.isAvailable(this)) return;
        String name = TargetLang.deck(settings.getAll(), AnkiNames.DECK, TargetLang.BUILT_IN);
        if (AnkiDroid.hasPermission(this)) {
            startTransfer(name);
        } else {
            transfer = null;
            pendingDeck = name;
            transferStatus.setText("");
            updateAnkiControls();
            requestPermissions(new String[]{AnkiDroid.PERMISSION}, WordCard.REQ_ANKI);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request != WordCard.REQ_ANKI) return;
        String name = pendingDeck;
        pendingDeck = null;
        if (name != null && AnkiDroid.hasPermission(this)) startTransfer(name);
        else updateAnkiControls();
    }

    private void startTransfer(String name) {
        Context app = getApplicationContext();
        // The names as they are now: a field edited while the words are on their way must not split them.
        Map<String, ?> saved = settings.getAll();
        watchTransfer(new Transfer(CompletableFuture.supplyAsync(() -> {
            try {
                WordsTsv.Rows rows = new WordsTsv(WordCard.wordsFile(app)).read();
                return WordActions.transfer(rows, card -> {
                    String deck = TargetLang.isBuiltIn(card.lang) ? name : TargetLang.deck(saved, AnkiNames.DECK, card.lang);
                    return new AnkiDroid(app, deck, CardConfig.CARD.modelName(card.lang), CardConfig.CARD.tags(), card.lang).add(card);
                });
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        }, ANKI_WORKER)));
    }

    private void watchTransfer(Transfer running) {
        transfer = running;
        transferring = true;
        transferStatus.setText(R.string.adding);
        updateAnkiControls();
        running.result().whenComplete((counts, error) -> runOnUiThread(() -> {
            if (transfer != running || isDestroyed() || isFinishing()) return;
            transferring = false;
            transferStatus.setText(error != null ? getText(R.string.settings_transfer_failed)
                    : getString(counts.stopped() ? R.string.settings_transfer_stopped : R.string.settings_transfer_result,
                            counts.added(), counts.duplicates(), counts.skipped()));
            // transfer stays: a finished one survives a later recreation (its result is shown again at once).
            updateAnkiControls();
        }));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putSerializable("original", original);
        state.putString("pendingDeck", pendingDeck);
        state.putInt("result", result);
        if (!transferring) state.putCharSequence("transferStatus", transferStatus.getText());
    }

    @Override public Object onRetainNonConfigurationInstance() { return transfer; }

    static final String PRIVACY_URL = "https://bsamsonov.github.io/reader-companion/privacy.html";
    static final String DICT_LICENSE_URL = "https://creativecommons.org/licenses/by-sa/4.0/";

    private void addAbout(LinearLayout content) {
        TextView heading = new TextView(this);
        heading.setTextSize(20);
        heading.setText(R.string.settings_about);
        heading.setAccessibilityHeading(true);
        add(content, heading, WRAP_CONTENT);
        Button guide = settingsButton(R.string.user_guide);
        guide.setOnClickListener(v -> Guide.open(this, true));
        add(content, guide, WRAP_CONTENT);
        TextView version = new TextView(this);
        String name = "";
        try {
            name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // Our own package is always installed.
        }
        version.setText(getString(R.string.settings_version, name));
        add(content, version, WRAP_CONTENT);
        add(content, linkButton(R.string.settings_privacy, PRIVACY_URL), WRAP_CONTENT);
        TextView credit = new TextView(this);
        credit.setText(R.string.settings_dict_credit);
        add(content, credit, WRAP_CONTENT);
        add(content, linkButton(R.string.settings_dict_license, DICT_LICENSE_URL), WRAP_CONTENT);
        TextView code = new TextView(this);
        code.setText(R.string.settings_code_license);
        add(content, code, WRAP_CONTENT);
    }

    private Button settingsButton(int label) {
        Button button = Ui.bigButton(this, false);
        button.setTextSize(17);
        button.setMinHeight(Ui.dp(this, 48));
        button.setMaxLines(2);
        button.setText(label);
        return button;
    }

    private Button linkButton(int label, String url) {
        Button button = settingsButton(label);
        button.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (android.content.ActivityNotFoundException error) {
                Toast.makeText(this, R.string.settings_link_error, Toast.LENGTH_LONG).show();
            }
        });
        return button;
    }

    private void showBrightness(int percent) {
        brightnessLabel.setText(getString(R.string.settings_brightness, percent));
    }

    private void setWindowBrightness(float value) {
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.screenBrightness = value;
        getWindow().setAttributes(attrs);
    }

    /** The system brightness in percent: it can be read without a permission. */
    private int systemPercent() {
        return clampPercent(Math.round(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128)
                / 2.55f));
    }

    private static int clampPercent(int percent) { return Math.max(1, Math.min(100, percent)); }

    private void add(LinearLayout content, View view, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, height);
        params.bottomMargin = Ui.dp(this, 8);
        content.addView(view, params);
    }

    private void previewPalette(boolean night) {
        Pages.Palette palette = night ? Pages.Palette.NIGHT : Pages.Palette.DAY;
        sample.show(palette);
        if (night) sample.setBackgroundColor(palette.background);
        else sample.setBackgroundResource(R.drawable.bg_paper);
    }

    private void previewSize(int size) {
        fontLabel.setText(getString(R.string.settings_font_size, size));
        sample.show(size);
    }

    private void showFolder() {
        String saved = settings.getString(FOLDER, null);
        folderName.setText(getString(R.string.settings_folder, getString(R.string.settings_no_folder)));
        if (saved == null) return;
        new Thread(() -> {
            Uri tree = Uri.parse(saved);
            String name = tree.getLastPathSegment();
            try {
                String id = DocumentsContract.getTreeDocumentId(tree);
                Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                try (Cursor cursor = getContentResolver().query(root,
                        new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) name = cursor.getString(0);
                }
            } catch (RuntimeException ignored) {
                // A disconnected provider can still be replaced from this screen.
            }
            String display = name;
            runOnUiThread(() -> {
                if (!isDestroyed() && saved.equals(settings.getString(FOLDER, null))) {
                    folderName.setText(getString(R.string.settings_folder, display));
                }
            });
        }, "folder-name").start();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_FOLDER && result == RESULT_OK && saveFolder(this, data)) {
            showFolder();
            updateUndo();
            result(RESULT_OK);
        }
    }

    static void chooseFolder(Activity activity) {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        activity.startActivityForResult(picker, PICK_FOLDER);
    }

    static boolean saveFolder(Activity activity, Intent result) {
        Uri tree = result == null ? null : result.getData();
        if (tree == null) return false;
        try {
            activity.getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException | IllegalArgumentException error) {
            Toast.makeText(activity, R.string.library_folder_error, Toast.LENGTH_LONG).show();
            return false;
        }
        activity.getSharedPreferences(WordCard.PREFS, MODE_PRIVATE).edit().putString(FOLDER, tree.toString()).apply();
        return true;
    }

    /**
     * The sample paragraph, laid out and drawn as the page does it. Not a TextView: that one adds the bold font setting of
     * the system, in its own way on every firmware, and the page does not.
     */
    private static final class SampleView extends View {
        private static final Block TEXT = new Block(Block.PARAGRAPH, 0, SAMPLE, new int[0]);
        private Pages.Palette palette = Pages.Palette.DAY;
        private int fontPx = MIN_FONT_PX;
        private StaticLayout layout;

        SampleView(Context context) {
            super(context);
            setContentDescription(SAMPLE);
        }

        void show(Pages.Palette palette) {
            this.palette = palette;
            requestLayout();
            invalidate();
        }

        void show(int fontPx) {
            this.fontPx = fontPx;
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int text = Math.max(1, width - getPaddingLeft() - getPaddingRight());
            layout = Pages.layout(TEXT, text, fontPx, palette, Locale.ENGLISH);
            setMeasuredDimension(width, layout.getHeight() + getPaddingTop() + getPaddingBottom());
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.translate(getPaddingLeft(), getPaddingTop());
            layout.draw(canvas);
        }
    }
}
