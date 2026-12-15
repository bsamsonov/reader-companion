package com.bvs.readercompanion;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class SettingsActivity extends Activity {
    static final String FOLDER = "folder", FONT_PX = "font_px", NIGHT = "night";
    static final String BRIGHTNESS = "brightness", OPEN_LAST = "open_last";
    static final int DEFAULT_FONT_PX = 65;
    static final int PICK_FOLDER = 1;
    private static final int MIN_FONT_PX = 40, MAX_FONT_PX = 120;

    // Lewis Carroll, Alice's Adventures in Wonderland, chapter I (public domain).
    private static final String SAMPLE = "Alice was beginning to get very tired of sitting by her sister on the bank, "
            + "and of having nothing to do: once or twice she had peeped into the book her sister was reading, "
            + "but it had no pictures or conversations in it.";

    private SharedPreferences settings;
    private TextView folderName, fontLabel, sample;
    private EditText deck;
    private TextView brightnessLabel;
    private SeekBar brightness;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.settings);
        settings = getSharedPreferences(WordCard.PREFS, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Ui.dp(this, 16);
        content.setPadding(padding, padding, padding, padding);
        content.setFocusableInTouchMode(true);
        scroll.addView(content);

        folderName = new TextView(this);
        folderName.setTextSize(18);
        add(content, folderName, WRAP_CONTENT);
        showFolder();
        Button change = Ui.bigButton(this, false);
        change.setText(R.string.settings_change_folder);
        change.setOnClickListener(v -> chooseFolder(this));
        add(content, change, Ui.dp(this, Ui.BIG));

        Switch night = new Switch(this);
        night.setText(R.string.settings_night);
        night.setChecked(settings.getBoolean(NIGHT, false));
        night.setOnCheckedChangeListener((v, checked) -> {
            settings.edit().putBoolean(NIGHT, checked).apply();
            previewPalette(checked);
        });
        night.setMinHeight(Ui.dp(this, 48));
        add(content, night, WRAP_CONTENT);

        Switch openLast = new Switch(this);
        openLast.setText(R.string.settings_open_last);
        openLast.setChecked(settings.getBoolean(OPEN_LAST, true));
        openLast.setOnCheckedChangeListener((v, checked) -> settings.edit().putBoolean(OPEN_LAST, checked).apply());
        openLast.setMinHeight(Ui.dp(this, 48));
        add(content, openLast, WRAP_CONTENT);

        brightnessLabel = new TextView(this);
        add(content, brightnessLabel, WRAP_CONTENT);
        brightness = new SeekBar(this);
        brightness.setId(android.R.id.secondaryProgress);
        brightnessLabel.setLabelFor(brightness.getId());
        brightness.setMin(1);
        brightness.setMax(100);
        float saved = settings.getFloat(BRIGHTNESS, WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
        brightness.setProgress(saved < 0 ? systemPercent() : clampPercent(Math.round(saved * 100)));
        if (saved >= 0) setWindowBrightness(saved);   // as in the book: no jump on the first move of the slider
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int percent, boolean fromUser) {
                showBrightness(percent);
                if (!fromUser) return;
                // The window of this screen takes the value at once, so the result is seen while the slider moves.
                setWindowBrightness(percent / 100f);
                settings.edit().putFloat(BRIGHTNESS, percent / 100f).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        content.addView(brightness, MATCH_PARENT, WRAP_CONTENT);
        Switch system = new Switch(this);
        system.setText(R.string.settings_system_brightness);
        system.setMinHeight(Ui.dp(this, 48));
        system.setChecked(saved < 0);
        brightness.setEnabled(saved >= 0);
        showBrightness(brightness.getProgress());
        system.setOnCheckedChangeListener((v, checked) -> {
            brightness.setEnabled(!checked);
            if (checked) {
                // The slider shows what the system has, for a look at where it would start from.
                brightness.setProgress(systemPercent());
                settings.edit().putFloat(BRIGHTNESS, WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE).apply();
                setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
            } else {
                float value = brightness.getProgress() / 100f;
                settings.edit().putFloat(BRIGHTNESS, value).apply();
                setWindowBrightness(value);
            }
        });
        add(content, system, WRAP_CONTENT);

        deck = new EditText(this);
        deck.setSingleLine(true);
        deck.setInputType(InputType.TYPE_CLASS_TEXT);
        deck.setHint(WordCard.DEFAULT_DECK);
        deck.setText(settings.getString(WordCard.PREF_DECK, WordCard.DEFAULT_DECK));
        TextView deckLabel = new TextView(this);
        deckLabel.setText(R.string.settings_deck);
        deck.setId(android.R.id.edit);
        deckLabel.setLabelFor(deck.getId());
        add(content, deckLabel, WRAP_CONTENT);
        content.addView(deck, MATCH_PARENT, WRAP_CONTENT);

        fontLabel = new TextView(this);
        add(content, fontLabel, WRAP_CONTENT);
        SeekBar font = new SeekBar(this);
        font.setId(android.R.id.progress);
        fontLabel.setLabelFor(font.getId());
        font.setMin(MIN_FONT_PX);
        font.setMax(MAX_FONT_PX);
        font.setProgress(settings.getInt(FONT_PX, DEFAULT_FONT_PX));
        content.addView(font, MATCH_PARENT, WRAP_CONTENT);

        sample = new TextView(this);
        sample.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        sample.setTextLocale(Locale.ENGLISH);
        sample.setPadding(padding, padding, padding, padding);
        sample.setIncludeFontPadding(false);
        sample.setFallbackLineSpacing(true);
        sample.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
        sample.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL);
        sample.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        previewPalette(night.isChecked());
        previewSize(font.getProgress());
        add(content, sample, WRAP_CONTENT);
        font.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int size, boolean fromUser) {
                previewSize(size);
                if (fromUser) settings.edit().putInt(FONT_PX, size).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        setContentView(scroll);
    }

    @Override protected void onPause() {
        String name = Whitespace.strip(deck.getText().toString());
        if (name.isEmpty()) settings.edit().remove(WordCard.PREF_DECK).apply();
        else settings.edit().putString(WordCard.PREF_DECK, name).apply();
        super.onPause();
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
        sample.setTextColor(palette.text);
        if (night) sample.setBackgroundColor(palette.background);
        else sample.setBackgroundResource(R.drawable.bg_paper);
    }

    private void previewSize(int size) {
        fontLabel.setText(getString(R.string.settings_font_size, size));
        SpannableString text = new SpannableString(SAMPLE);
        text.setSpan(new LeadingMarginSpan.Standard(Math.round(1.2f * size), 0),
                0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sample.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        sample.setText(text);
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
            setResult(RESULT_OK);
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
}
