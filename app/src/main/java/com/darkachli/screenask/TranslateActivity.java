package com.darkachli.screenask;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-tap translation in place, like Google Lens: the screenshot stays where it is and each block of text
 * is covered by its translation, in the same spot. Reading and translating happen on the device
 * (the language pack is downloaded once). The source language is detected by itself unless the user picks one,
 * and the user picks the language to translate into (Arabic by default). Text can be selected and copied
 * like in Google Lens: tap a paragraph to select it, or long-press a word and drag; two handles adjust the selection.
 */
public class TranslateActivity extends Activity {

    private static Bitmap pending;
    private static Rect pendingArea;

    private Bitmap shot;
    private Rect area; // only translate inside this box (null = whole screen)
    private final List<Block> blocks = new ArrayList<>();
    private boolean showOriginal = false;
    private String target;      // language to translate into
    private String source;      // language picked by the user, or null to detect it
    private String detected;    // language found by detection
    private final List<Word> words = new ArrayList<>(); // every word shown, in reading order (empty = not built yet)
    private int selA = -1, selB = -1; // the selected words, first and last (-1 = nothing selected)
    private com.google.android.material.button.MaterialButton copyChip;
    private int run;            // counts translation runs, so a late answer from an older run is ignored

    /** Languages written in Latin script: the only ones the on-device reader can read. */
    private static final Set<String> READABLE = new HashSet<>(Arrays.asList(
            "af", "ca", "cs", "cy", "da", "de", "en", "eo", "es", "et", "fi", "fr", "ga", "gl", "hr", "ht", "hu",
            "id", "is", "it", "lt", "lv", "ms", "mt", "nl", "no", "pl", "pt", "ro", "sk", "sl", "sq", "sv", "sw",
            "tl", "tr", "vi"));

    private ShotView view;
    private TextView status;
    private com.google.android.material.button.MaterialButton original, srcBtn, tgtBtn;
    private com.google.android.material.progressindicator.CircularProgressIndicator spinner;
    private LinearLayout statusBox;
    private TextRecognizer recognizer;
    private LanguageIdentifier identifier;
    private Translator translator;
    private final Handler main = new Handler(Looper.getMainLooper());

    /** A piece of text found on the screen and its translation. */
    private static final class Block {
        final Rect box;
        final String text;
        final int lines;
        final List<Rect> elemBoxes = new ArrayList<>(); // where each word of the original is
        final List<int[]> elemRanges = new ArrayList<>(); // where each word of the original is in text
        boolean keep; // an equation or a number: left as it is on the screen
        String translated;
        int bg = Color.WHITE, fg = Color.BLACK;
        StaticLayout layout;
        RectF drawBox;

        Block(Rect box, String text, int lines) {
            this.box = box;
            this.text = text;
            this.lines = Math.max(1, lines);
        }

        boolean showsTranslation(boolean showOriginal) {
            return !showOriginal && translated != null;
        }
    }

    /** One selectable word on the screen. start/end index the text the block shows. */
    private static final class Word {
        final int block, start, end;
        final RectF r;
        final boolean rtl;

        Word(int block, int start, int end, RectF r, boolean rtl) {
            this.block = block;
            this.start = start;
            this.end = end;
            this.r = r;
            this.rtl = rtl;
        }
    }

    static void open(Context c, Bitmap screen, Rect area) {
        pending = screen;
        pendingArea = area;
        Intent i = new Intent(c, TranslateActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        c.startActivity(i, CaptureActivity.launchOptions(c));
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle state) {
        Ui.prepare(this);
        super.onCreate(state);
        Bitmap b = pending;
        area = pendingArea;
        pending = null;
        pendingArea = null;
        if (b == null) {
            finish();
            return;
        }
        shot = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        target = Store.translateTarget(this);
        if (TranslateLanguage.fromLanguageTag(target) == null) target = TranslateLanguage.ARABIC;

        FrameLayout root = new FrameLayout(this);
        view = new ShotView(this);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // A floating Material toolbar: from-language, to-language, original/translation, copy all, close.
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(8), dp(4), dp(4), dp(4));
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(Ui.color(this, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        barBg.setCornerRadius(dp(28));
        bar.setBackground(barBg);
        bar.setElevation(dp(6));
        srcBtn = Ui.button(this, Ui.PLAIN, "", v -> pickSource());
        tgtBtn = Ui.button(this, Ui.PLAIN, "", v -> pickTarget());
        for (com.google.android.material.button.MaterialButton m : new com.google.android.material.button.MaterialButton[]{srcBtn, tgtBtn}) {
            m.setIconResource(R.drawable.ic_arrow_drop_down);
            m.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_END);
            m.setIconPadding(dp(2));
            m.setMaxLines(1);
            m.setEllipsize(android.text.TextUtils.TruncateAt.END);
            m.setTextColor(Ui.onSurface(this));
            m.setIconTint(android.content.res.ColorStateList.valueOf(Ui.onSurfaceVariant(this)));
        }
        android.widget.ImageView arrow = new android.widget.ImageView(this);
        arrow.setImageResource(R.drawable.ic_arrow_forward);
        arrow.setColorFilter(Ui.onSurfaceVariant(this));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        View.OnClickListener flip = v -> {
            clearSelection();
            showOriginal = !showOriginal;
            words.clear();
            fitBar();
            view.invalidate();
        };
        original = Ui.button(this, Ui.PLAIN, "", flip);
        originalIcon = Ui.button(this, Ui.ICON, "", flip); // instead of the word, where there is no room for it
        originalIcon.setIconResource(R.drawable.ic_translate);
        copyAllBtn = Ui.button(this, Ui.PLAIN, "", v -> copyAll());
        copyAllBtn.setContentDescription(getString(R.string.tl_copy));
        copyAllBtn.setIconResource(R.drawable.ic_content_copy);
        com.google.android.material.button.MaterialButton close = Ui.button(this, Ui.ICON, "", v -> finish());
        close.setIconResource(R.drawable.ic_close);
        close.setContentDescription(getString(R.string.tl_close));
        close.setIconTint(android.content.res.ColorStateList.valueOf(Ui.onSurfaceVariant(this)));
        View divider = new View(this);
        divider.setBackgroundColor(Ui.color(this, com.google.android.material.R.attr.colorOutlineVariant));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(1), dp(24));
        dlp.setMarginStart(dp(4));
        dlp.setMarginEnd(dp(4));
        bar.addView(srcBtn, Ui.wrap());
        bar.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));
        bar.addView(tgtBtn, Ui.wrap());
        bar.addView(divider, dlp);
        bar.addView(original, Ui.wrap());
        bar.addView(originalIcon, Ui.wrap());
        bar.addView(copyAllBtn, Ui.wrap());
        bar.addView(close, Ui.wrap());
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.addView(bar, barLp);

        // Progress and messages, like a Material snackbar.
        statusBox = new LinearLayout(this);
        statusBox.setGravity(Gravity.CENTER_VERTICAL);
        statusBox.setPaddingRelative(dp(16), dp(12), dp(20), dp(12));
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(Ui.color(this, com.google.android.material.R.attr.colorSurfaceInverse));
        stBg.setCornerRadius(dp(8));
        statusBox.setBackground(stBg);
        statusBox.setElevation(dp(6));
        spinner = new com.google.android.material.progressindicator.CircularProgressIndicator(this);
        spinner.setIndeterminate(true);
        spinner.setIndicatorSize(dp(20));
        spinner.setTrackThickness(dp(2));
        spinner.setIndicatorColor(Ui.color(this, com.google.android.material.R.attr.colorPrimaryInverse));
        LinearLayout.LayoutParams splp = Ui.wrap();
        splp.setMarginEnd(dp(14));
        statusBox.addView(spinner, splp);
        status = Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium, "",
                Ui.color(this, com.google.android.material.R.attr.colorOnSurfaceInverse));
        status.setMaxWidth(dp(520));
        statusBox.addView(status);
        FrameLayout.LayoutParams stLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(statusBox, stLp);

        copyChip = Ui.button(this, Ui.FILLED, getString(R.string.tl_copy_sel), v -> copySelection());
        copyChip.setIconResource(R.drawable.ic_content_copy);
        copyChip.setElevation(dp(6));
        copyChip.setVisibility(View.GONE);
        root.addView(copyChip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        // Keep the buttons clear of the status bar and navigation bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            barLp.topMargin = in.top + dp(10);
            statusBar = in.top;
            insetBottom = in.bottom;
            bar.setLayoutParams(barLp);
            placeStatus(root, stLp);
            return insets;
        });
        // Samsung can open this window a little below the top of the screen, so its bottom runs off the screen.
        root.addOnLayoutChangeListener((v, l, t, r, btm, ol, ot, or, ob) -> placeStatus(root, stLp));
        setContentView(root);
        updateLangButtons();
        readText();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        finish(); // the screenshot no longer matches the screen
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        run++; // whatever still comes in, such as the end of a language pack's download, is for nobody now
        main.removeCallbacksAndMessages(null);
        if (recognizer != null) recognizer.close();
        if (identifier != null) identifier.close();
        if (translator != null) translator.close();
        translator = null;
    }

    private int insetBottom;

    /** Keeps the message above the navigation bar and inside the physical screen. */
    private void placeStatus(View root, FrameLayout.LayoutParams lp) {
        int off = 0;
        if (root.getHeight() > 0) {
            int[] at = new int[2];
            root.getLocationOnScreen(at);
            int screenBottom = getWindowManager().getMaximumWindowMetrics().getBounds().bottom;
            off = Math.max(0, at[1] + root.getHeight() - screenBottom);
        }
        int want = insetBottom + off + dp(24);
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want;
            statusBox.setLayoutParams(lp);
        }
    }

    /** Shows a message at the bottom; work in progress gets a spinner. null hides it. */
    private void setStatus(String s) {
        setStatus(s, false);
    }

    private void setStatus(String s, boolean busy) {
        status.setText(s);
        spinner.setVisibility(busy ? View.VISIBLE : View.GONE);
        statusBox.setVisibility(s == null ? View.GONE : View.VISIBLE);
    }

    /** The language's name in the user's language, e.g. "French" or "الفرنسية". */
    static String langName(String code) {
        Locale ui = Locale.getDefault();
        String n = Locale.forLanguageTag(code).getDisplayLanguage(ui);
        if (n == null || n.isEmpty()) return code;
        return n.substring(0, 1).toUpperCase(ui) + n.substring(1);
    }

    private void updateLangButtons() {
        tgtBtn.setText(langName(target));
        fitBar();
    }

    private LinearLayout bar;
    private com.google.android.material.button.MaterialButton copyAllBtn, originalIcon;

    /**
     * Keeps the whole bar on the screen. It was laid out for a tablet; on a phone the last buttons were pushed off
     * the edge. Where there is no room, words give way to icons one by one.
     */
    private void fitBar() {
        int room = getResources().getDisplayMetrics().widthPixels - dp(16);
        for (int tight = 0; tight <= 3; tight++) {
            String src;
            if (source != null) src = langName(source);
            else if (detected != null) src = tight > 0 ? langName(detected) : getString(R.string.tl_auto_found, langName(detected));
            else src = getString(R.string.tl_auto);
            srcBtn.setText(src);
            int side = dp(tight > 0 ? 8 : 12);
            for (View b : new View[]{srcBtn, tgtBtn, original, copyAllBtn}) {
                b.setPaddingRelative(side, b.getPaddingTop(), side, b.getPaddingBottom());
                b.setMinimumWidth(dp(tight > 0 ? 40 : 48));
                ((TextView) b).setMinWidth(0);
            }
            copyAllBtn.setText(tight > 0 ? "" : getString(R.string.tl_copy));
            copyAllBtn.setIconPadding(tight > 0 ? 0 : dp(8));
            String view = getString(showOriginal ? R.string.tl_translated : R.string.tl_original);
            original.setText(view);
            originalIcon.setContentDescription(view);
            original.setVisibility(tight > 1 ? View.GONE : View.VISIBLE);
            originalIcon.setVisibility(tight > 1 ? View.VISIBLE : View.GONE);
            int most = tight > 2 ? Math.max(dp(56), (room - dp(18 + 9 + 12 + 3 * 48)) / 2) : Integer.MAX_VALUE;
            srcBtn.setMaxWidth(most);
            tgtBtn.setMaxWidth(most);
            bar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            if (bar.getMeasuredWidth() <= room) break;
        }
        bar.requestLayout();
    }

    /** All languages that can be translated into, Arabic and English first, the rest by name. */
    static List<String> sortedLanguages(boolean readableOnly) {
        List<String> all = new ArrayList<>();
        for (String c : TranslateLanguage.getAllLanguages()) {
            if (readableOnly && !READABLE.contains(c)) continue;
            if (!c.equals("ar") && !c.equals("en")) all.add(c);
        }
        Collections.sort(all, (a, b) -> langName(a).compareToIgnoreCase(langName(b)));
        all.add(0, "en");
        if (!readableOnly) all.add(0, "ar");
        return all;
    }

    /** The source button: detect the language by itself, or a language the user picks. */
    private void pickSource() {
        final List<String> codes = sortedLanguages(true);
        String[] names = new String[codes.size() + 1];
        names[0] = getString(R.string.tl_auto_pick);
        int checked = 0;
        for (int k = 0; k < codes.size(); k++) {
            names[k + 1] = langName(codes.get(k));
            if (codes.get(k).equals(source)) checked = k + 1;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.tl_from)
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    d.dismiss();
                    String pick = which == 0 ? null : codes.get(which - 1);
                    if (pick == null ? source == null : pick.equals(source)) return;
                    source = pick;
                    retranslate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The target button: the language to translate into. The choice is kept for next time. */
    private void pickTarget() {
        final List<String> codes = sortedLanguages(false);
        String[] names = new String[codes.size()];
        int checked = 0;
        for (int k = 0; k < codes.size(); k++) {
            names[k] = langName(codes.get(k));
            if (codes.get(k).equals(target)) checked = k;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.tl_to)
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    d.dismiss();
                    String pick = codes.get(which);
                    if (pick.equals(target)) return;
                    target = pick;
                    Store.setTranslateTarget(this, target);
                    retranslate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------- Step 1: read the text on the screen ----------

    private int statusBar; // its height

    private void readText() {
        setStatus(getString(R.string.tl_reading), true);
        final Rect calc = CalculatorActivity.shownBounds;
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        recognizer.process(InputImage.fromBitmap(shot, 0))
                .addOnSuccessListener(result -> {
                    if (isDestroyed()) return;
                    List<String> all = new ArrayList<>();
                    for (Text.TextBlock tb : result.getTextBlocks()) for (Text.Line line : tb.getLines()) all.add(line.getText());
                    symbols = MathGuard.symbols(all);
                    for (Text.TextBlock tb : result.getTextBlocks()) {
                        Rect r = tb.getBoundingBox();
                        if (r == null || tb.getText().trim().isEmpty()) continue;
                        if (area != null && !Rect.intersects(area, r)) continue;
                        if (r.centerY() < statusBar) continue; // the clock and the battery
                        if (calc != null && calc.contains(r.centerX(), r.centerY())) continue; // our own calculator
                        // An equation on a line of its own is not part of the text around it.
                        List<Text.Line> lines = tb.getLines(), group = new ArrayList<>();
                        boolean equation = false;
                        for (Text.Line line : lines) {
                            boolean eq = MathGuard.equation(line.getText(), symbols);
                            if (eq != equation && !group.isEmpty()) {
                                addBlock(group, null);
                                group.clear();
                            }
                            equation = eq;
                            group.add(line);
                        }
                        addBlock(group, group.size() == lines.size() ? r : null);
                    }
                    if (blocks.isEmpty()) {
                        setStatus(getString(R.string.tl_none));
                        return;
                    }
                    startTranslation();
                })
                .addOnFailureListener(e -> setStatus(getString(R.string.tl_none)));
    }

    private Set<String> symbols = new HashSet<>(); // names of quantities on this page, such as Tb

    /**
     * Joins the lines into one sentence, as they are one piece of text, and remembers where each word is
     * so it can be selected. box is null when the lines are only a part of a block.
     */
    private void addBlock(List<Text.Line> lines, Rect box) {
        StringBuilder sb = new StringBuilder();
        List<Rect> boxes = new ArrayList<>();
        List<int[]> ranges = new ArrayList<>();
        Rect union = new Rect();
        for (Text.Line line : lines) {
            if (line.getBoundingBox() != null) union.union(line.getBoundingBox());
            for (Text.Element el : line.getElements()) {
                Rect eb = el.getBoundingBox();
                if (eb == null || el.getText().isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                ranges.add(new int[]{sb.length(), sb.length() + el.getText().length()});
                boxes.add(eb);
                sb.append(el.getText());
            }
        }
        if (box == null) box = union;
        if (sb.length() == 0 || box.isEmpty()) return;
        Block bl = new Block(box, sb.toString(), lines.size());
        bl.elemBoxes.addAll(boxes);
        bl.elemRanges.addAll(ranges);
        bl.keep = MathGuard.nothingToTranslate(bl.text, symbols);
        sampleColors(bl);
        blocks.add(bl);
    }

    // ---------- Step 2: which language is it? ----------

    private void startTranslation() {
        run++;
        if (source != null) translate(source);
        else detectLanguage();
    }

    private void detectLanguage() {
        // Judge by the real sentences: short bits such as the clock, an address bar or button names
        // are often in another language (or none) and made French pages come out as "English".
        StringBuilder all = new StringBuilder();
        for (Block b : blocks) {
            if (all.length() > 2000) break;
            if (b.text.trim().length() >= 20) all.append(b.text).append(". ");
        }
        if (all.length() == 0) for (Block b : blocks) all.append(b.text).append(". ");
        if (identifier == null) {
            identifier = LanguageIdentification.getClient(new com.google.mlkit.nl.languageid.LanguageIdentificationOptions
                    .Builder().setConfidenceThreshold(0.2f).build());
        }
        final int mine = run;
        identifier.identifyPossibleLanguages(all.toString())
                .addOnSuccessListener(list -> {
                    if (mine != run) return;
                    String code = "und";
                    for (com.google.mlkit.nl.languageid.IdentifiedLanguage l : list) {
                        if (!"und".equals(l.getLanguageTag()) && TranslateLanguage.fromLanguageTag(l.getLanguageTag()) != null) {
                            code = l.getLanguageTag();
                            break;
                        }
                    }
                    translate(code);
                })
                .addOnFailureListener(e -> {
                    if (mine == run) translate("en");
                });
    }

    // ---------- Step 3: translate each block ----------

    private void translate(String code) {
        String src = "und".equals(code) ? null : TranslateLanguage.fromLanguageTag(code);
        if (src == null) src = TranslateLanguage.ENGLISH;
        if (source == null) detected = src;
        updateLangButtons();
        String tgt = target;
        if (src.equals(tgt)) {
            if (translator != null) translator.close();
            translator = null;
            setStatus(getString(R.string.tl_same, langName(tgt)));
            return;
        }
        if (translator != null) translator.close();
        translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(tgt)
                .build());
        final Translator tr = translator;
        setStatus(getString(R.string.tl_preparing), true);
        if (offline(this)) {
            // The download waits for a connection and then goes on by itself: say so instead of turning a wheel for hours.
            for (String l : new String[]{src, tgt}) ifMissing(l, () -> {
                if (tr == translator) setStatus(getString(R.string.tl_no_pack));
            });
        }
        tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(x -> {
                    if (tr != translator) return;
                    setStatus(getString(R.string.tl_translating), true);
                    boolean rtl = RTL.contains(tgt);
                    List<Task<String>> tasks = new ArrayList<>();
                    for (Block b : blocks) tasks.add(b.keep ? Tasks.forResult(null) : translateBlock(tr, b, rtl));
                    Tasks.whenAllComplete(tasks).addOnSuccessListener(done -> {
                        if (tr != translator) return;
                        for (int k = 0; k < blocks.size(); k++) {
                            Task<String> t = tasks.get(k);
                            Block b = blocks.get(k);
                            b.translated = t.isSuccessful() ? t.getResult() : null;
                            // Nothing came out of it, as with Arabic text, which the reader takes for Latin letters.
                            if (b.translated != null && !MathGuard.changed(b.text, b.translated, rtl)) b.translated = null;
                            b.layout = null;
                        }
                        showOriginal = false;
                        clearSelection();
                        words.clear();
                        original.setText(R.string.tl_original);
                        setStatus(getString(R.string.tl_tap_hint));
                        main.removeCallbacksAndMessages(null);
                        main.postDelayed(() -> {
                            if (getString(R.string.tl_tap_hint).contentEquals(status.getText())) setStatus(null);
                        }, 3500);
                        view.invalidate();
                    });
                })
                .addOnFailureListener(e -> {
                    if (tr == translator) setStatus(getString(R.string.tl_no_pack)); // not for a language given up in the meantime
                });
    }

    static boolean offline(Context c) {
        android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() == null;
    }

    /** Runs this if a language's pack is not on the device. The one for English comes with the app. */
    static void ifMissing(String language, Runnable then) {
        if (language.equals(TranslateLanguage.ENGLISH)) return;
        com.google.mlkit.common.model.RemoteModelManager.getInstance()
                .isModelDownloaded(new com.google.mlkit.nl.translate.TranslateRemoteModel.Builder(language).build())
                .addOnSuccessListener(there -> {
                    if (!there) then.run();
                });
    }

    private static final Set<String> RTL = new HashSet<>(Arrays.asList("ar", "fa", "he", "iw", "ur"));

    /** Translates the words of a block and puts its symbols, equations and units back as they were. */
    private Task<String> translateBlock(Translator tr, Block b, boolean rtl) {
        List<Task<String>> tasks = new ArrayList<>();
        for (MathGuard.Part p : MathGuard.parts(b.text, symbols)) tasks.add(translatePart(tr, p, rtl));
        return joined(tasks, b.text, rtl);
    }

    private Task<String> translatePart(Translator tr, MathGuard.Part p, boolean rtl) {
        if (p.keep) return Tasks.forResult(MathGuard.isolate(p.text, rtl));
        return tr.translate(p.text).onSuccessTask(s -> {
            String full = MathGuard.restore(s, p, rtl);
            if (full != null) return Tasks.forResult(full);
            // The translator lost a stand-in number: translate the words between them one by one.
            List<Task<String>> tasks = new ArrayList<>();
            for (MathGuard.Part q : MathGuard.split(p)) tasks.add(translatePart(tr, q, rtl));
            return joined(tasks, p.text, rtl);
        });
    }

    private static Task<String> joined(List<Task<String>> tasks, String original, boolean rtl) {
        return Tasks.whenAllSuccess(tasks).onSuccessTask(list -> {
            List<String> parts = new ArrayList<>();
            for (Object o : list) parts.add(String.valueOf(o));
            return Tasks.forResult(MathGuard.join(parts, original, rtl));
        });
    }

    /** Translate again after the user changed a language. */
    private void retranslate() {
        clearSelection();
        words.clear();
        detected = null;
        updateLangButtons();
        if (blocks.isEmpty()) return;
        for (Block b : blocks) {
            b.translated = null;
            b.layout = null;
        }
        view.invalidate();
        startTranslation();
    }

    // ---------- Actions ----------

    private String shownText(Block b) {
        return b.showsTranslation(showOriginal) ? b.translated : b.text;
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("ScreenAsk", MathGuard.clean(text)));
        Toast.makeText(this, R.string.tl_copied, Toast.LENGTH_SHORT).show();
    }

    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (Block b : blocks) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(shownText(b));
        }
        if (sb.length() > 0) copy(sb.toString());
    }

    // ---------- Selecting text ----------

    private static final Pattern WORD = Pattern.compile("\\S+");

    /** Lists every word on the screen with its place, from the translations (or the original text). */
    private void buildWords() {
        words.clear();
        Path path = new Path();
        RectF tmp = new RectF();
        for (int bi = 0; bi < blocks.size(); bi++) {
            Block b = blocks.get(bi);
            if (b.showsTranslation(showOriginal)) {
                if (b.layout == null) buildLayout(b);
                boolean rtl = b.layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT;
                Matcher m = WORD.matcher(b.translated);
                while (m.find()) {
                    path.reset();
                    b.layout.getSelectionPath(m.start(), m.end(), path);
                    path.computeBounds(tmp, true);
                    RectF r = new RectF(tmp);
                    r.offset(b.box.left, b.box.top);
                    words.add(new Word(bi, m.start(), m.end(), r, rtl));
                }
            } else if (!b.elemBoxes.isEmpty()) {
                for (int k = 0; k < b.elemBoxes.size(); k++) {
                    int[] rg = b.elemRanges.get(k);
                    words.add(new Word(bi, rg[0], rg[1], new RectF(b.elemBoxes.get(k)), false));
                }
            } else {
                words.add(new Word(bi, 0, b.text.length(), new RectF(b.box), false));
            }
        }
    }

    /** The word under a point (screen coordinates), or -1. */
    private int wordAt(float x, float y) {
        if (words.isEmpty()) buildWords();
        int slop = dp(4);
        for (int k = 0; k < words.size(); k++) {
            RectF r = words.get(k).r;
            if (x >= r.left - slop && x <= r.right + slop && y >= r.top - slop && y <= r.bottom + slop) return k;
        }
        return -1;
    }

    /** The word closest to a point, for dragging. */
    private int nearestWord(float x, float y) {
        if (words.isEmpty()) buildWords();
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int k = 0; k < words.size(); k++) {
            RectF r = words.get(k).r;
            float dx = x < r.left ? r.left - x : x > r.right ? x - r.right : 0;
            float dy = y < r.top ? r.top - y : y > r.bottom ? y - r.bottom : 0;
            float d = dx * dx + dy * dy * 4; // a different line counts more than a different word
            if (d < bestD) {
                bestD = d;
                best = k;
            }
        }
        return best;
    }

    private boolean hasSelection() {
        return selA >= 0 && selB >= 0;
    }

    private void select(int a, int b) {
        selA = Math.min(a, b);
        selB = Math.max(a, b);
        view.invalidate();
    }

    private void clearSelection() {
        selA = selB = -1;
        if (copyChip != null) copyChip.setVisibility(View.GONE);
        if (view != null) {
            view.stopSelecting();
            view.invalidate();
        }
    }

    /** Selects the whole paragraph the word belongs to. */
    private void selectBlockOf(int k) {
        int bi = words.get(k).block, a = k, b = k;
        while (a > 0 && words.get(a - 1).block == bi) a--;
        while (b < words.size() - 1 && words.get(b + 1).block == bi) b++;
        select(a, b);
    }

    private String selectedText() {
        StringBuilder sb = new StringBuilder();
        int k = selA;
        while (k <= selB) {
            Word first = words.get(k);
            int last = k;
            while (last + 1 <= selB && words.get(last + 1).block == first.block) last++;
            Block b = blocks.get(first.block);
            String t = shownText(b);
            if (sb.length() > 0) sb.append('\n');
            sb.append(t, first.start, Math.min(t.length(), words.get(last).end));
            k = last + 1;
        }
        return sb.toString();
    }

    private void copySelection() {
        if (!hasSelection()) return;
        copy(selectedText());
        clearSelection();
    }

    /** Puts the Copy button just above the selection (below it if there is no room). */
    private void showCopyChip() {
        if (!hasSelection()) return;
        RectF u = new RectF(words.get(selA).r);
        for (int k = selA + 1; k <= selB; k++) u.union(words.get(k).r);
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        copyChip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = copyChip.getMeasuredWidth(), h = copyChip.getMeasuredHeight();
        float x = u.centerX() - loc[0] - w / 2f;
        float y = u.top - loc[1] - h - dp(10);
        if (y < dp(70)) y = u.bottom - loc[1] + dp(30); // under the handles
        x = Math.max(dp(8), Math.min(x, view.getWidth() - w - dp(8)));
        y = Math.max(dp(8), Math.min(y, view.getHeight() - h - dp(8)));
        copyChip.setTranslationX(x);
        copyChip.setTranslationY(y);
        copyChip.setVisibility(View.VISIBLE);
    }

    /** Where a selection handle sits: under the start of the first word, or under the end of the last. */
    private float[] handlePoint(boolean start) {
        Word w = words.get(start ? selA : selB);
        boolean left = start != w.rtl;
        return new float[]{left ? w.r.left : w.r.right, w.r.bottom};
    }

    // ---------- Drawing ----------

    /** Picks the block's background colour from the pixels around it, and a readable text colour. */
    private void sampleColors(Block b) {
        Map<Integer, Integer> count = new HashMap<>();
        Rect r = new Rect(b.box);
        r.inset(-3, -3);
        int w = shot.getWidth(), h = shot.getHeight();
        int stepX = Math.max(1, r.width() / 24), stepY = Math.max(1, r.height() / 8);
        for (int x = r.left; x <= r.right; x += stepX) {
            add(count, x, r.top, w, h);
            add(count, x, r.bottom, w, h);
        }
        for (int y = r.top; y <= r.bottom; y += stepY) {
            add(count, r.left, y, w, h);
            add(count, r.right, y, w, h);
        }
        int best = Color.WHITE, n = -1;
        for (Map.Entry<Integer, Integer> e : count.entrySet()) {
            if (e.getValue() > n) {
                n = e.getValue();
                best = e.getKey();
            }
        }
        b.bg = best | 0xFF000000;
        double lum = 0.299 * Color.red(b.bg) + 0.587 * Color.green(b.bg) + 0.114 * Color.blue(b.bg);
        b.fg = lum > 140 ? 0xFF111111 : 0xFFF5F5F5;
    }

    private void add(Map<Integer, Integer> count, int x, int y, int w, int h) {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        int c = shot.getPixel(x, y) & 0xF0F0F0; // group close colours together
        Integer old = count.get(c);
        count.put(c, old == null ? 1 : old + 1);
    }

    /** Fits the translation into the block: the same size as the original text, smaller if it does not fit. */
    private void buildLayout(Block b) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(b.fg);
        int width = Math.max(dp(24), b.box.width());
        float size = Math.min(b.box.height() / (float) b.lines * 0.78f, dp(40));
        float min = dp(9);
        StaticLayout l;
        while (true) {
            p.setTextSize(size);
            l = StaticLayout.Builder.obtain(b.translated, 0, b.translated.length(), p, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setIncludePad(false)
                    .build();
            if (l.getHeight() <= b.box.height() || size <= min) break;
            size = Math.max(min, size * 0.9f);
        }
        b.layout = l;
        int pad = dp(2);
        b.drawBox = new RectF(b.box.left - pad, b.box.top - pad, b.box.left + width + pad,
                b.box.top + Math.max(b.box.height(), l.getHeight()) + pad);
    }

    /** Shows the screenshot exactly where the screen was, with the translations drawn on top. */
    private final class ShotView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int[] loc = new int[2];
        private float downX, downY;
        private boolean moved, longPressed;
        private int dragging; // 0 none, 1 start handle, 2 end handle
        private int anchor = -1; // the word the long-press started on
        private final Runnable longPress = this::onLongPress;

        ShotView(Context c) {
            super(c);
            int accent = Ui.primary(TranslateActivity.this);
            highlight.setColor((accent & 0x00FFFFFF) | 0x66000000);
            handle.setColor(accent);
        }

        private float sx(MotionEvent e) {
            return e.getX() + loc[0];
        }

        private float sy(MotionEvent e) {
            return e.getY() + loc[1];
        }

        /** The translation can arrive while a finger is selecting words: they are others from then on, so it stops there. */
        void stopSelecting() {
            removeCallbacks(longPress);
            dragging = 0;
            longPressed = false;
            moved = true;
        }

        private void onLongPress() {
            if (moved) return;
            int k = wordAt(downX, downY);
            if (k < 0) return;
            longPressed = true;
            anchor = k;
            copyChip.setVisibility(View.GONE);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            select(k, k);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            getLocationOnScreen(loc);
            float x = sx(e), y = sy(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    moved = longPressed = false;
                    dragging = 0;
                    if (hasSelection()) {
                        float r = dp(30);
                        float[] hs = handlePoint(true), he = handlePoint(false);
                        float hsy = hs[1] + dp(12), hey = he[1] + dp(12);
                        if (Math.hypot(x - he[0], y - hey) < r) dragging = 2;
                        else if (Math.hypot(x - hs[0], y - hsy) < r) dragging = 1;
                        if (dragging != 0) {
                            copyChip.setVisibility(View.GONE);
                            return true;
                        }
                    }
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!moved && Math.hypot(x - downX, y - downY) > dp(10)) {
                        moved = true;
                        if (!longPressed) removeCallbacks(longPress);
                    }
                    if (dragging != 0) {
                        int k = nearestWord(x, y - dp(24)); // the finger sits under the handle
                        if (k < 0) return true;
                        int other = dragging == 1 ? selB : selA;
                        if (dragging == 1 && k > other) dragging = 2;
                        else if (dragging == 2 && k < other) dragging = 1;
                        select(k, other);
                    } else if (longPressed) {
                        int k = nearestWord(x, y);
                        if (k >= 0) select(anchor, k);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(longPress);
                    if (dragging != 0 || longPressed) {
                        dragging = 0;
                        longPressed = false;
                        showCopyChip();
                    } else if (!moved) {
                        int k = wordAt(x, y);
                        if (k >= 0) {
                            selectBlockOf(k);
                            showCopyChip();
                        } else {
                            clearSelection();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    dragging = 0;
                    longPressed = false;
                    return true;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            getLocationOnScreen(loc);
            c.save();
            c.translate(-loc[0], -loc[1]);
            c.drawBitmap(shot, 0, 0, null);
            if (!showOriginal) {
                for (Block b : blocks) {
                    if (b.translated == null) continue;
                    if (b.layout == null) buildLayout(b);
                    fill.setColor(b.bg);
                    c.drawRoundRect(b.drawBox, dp(3), dp(3), fill);
                    c.save();
                    c.translate(b.box.left, b.box.top);
                    b.layout.draw(c);
                    c.restore();
                }
            }
            if (hasSelection() && selB < words.size()) drawSelection(c);
            c.restore();
        }

        private void drawSelection(Canvas c) {
            int k = selA;
            while (k <= selB) {
                Word first = words.get(k);
                int last = k;
                while (last + 1 <= selB && words.get(last + 1).block == first.block) last++;
                Block b = blocks.get(first.block);
                if (b.showsTranslation(showOriginal) && b.layout != null) {
                    path.reset();
                    b.layout.getSelectionPath(first.start, words.get(last).end, path);
                    c.save();
                    c.translate(b.box.left, b.box.top);
                    c.drawPath(path, highlight);
                    c.restore();
                } else {
                    for (int j = k; j <= last; j++) {
                        RectF r = new RectF(words.get(j).r);
                        r.inset(-dp(2), -dp(2));
                        c.drawRect(r, highlight);
                    }
                }
                k = last + 1;
            }
            drawHandle(c, handlePoint(true), true);
            drawHandle(c, handlePoint(false), false);
        }

        /** A teardrop handle hanging under the selection's edge, its point on the edge. */
        private void drawHandle(Canvas c, float[] p, boolean start) {
            Word w = words.get(start ? selA : selB);
            boolean pointLeft = start != w.rtl; // the start handle leans out to the left in left-to-right text
            float r = dp(10);
            float cx = pointLeft ? p[0] - r : p[0] + r, cy = p[1] + r;
            c.drawCircle(cx, cy, r, handle);
            c.drawRect(pointLeft ? cx : p[0], p[1], pointLeft ? p[0] : cx, cy, handle);
            c.drawRect(p[0] - dp(1), p[1] - (w.r.height()), p[0] + dp(1), p[1], handle);
        }
    }
}
