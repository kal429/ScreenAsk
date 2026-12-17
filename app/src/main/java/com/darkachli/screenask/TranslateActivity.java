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
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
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

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One-tap translation in place, like Google Lens: the screenshot stays where it is and each block of text
 * is covered by its translation, in the same spot. Reading and translating happen on the device
 * (the language pack is downloaded once). Text the device cannot read can still go to the AI.
 */
public class TranslateActivity extends Activity {

    private static Bitmap pending;
    private static Rect pendingArea;

    private Bitmap shot;
    private Rect area; // only translate inside this box (null = whole screen)
    private final List<Block> blocks = new ArrayList<>();
    private boolean showOriginal = false;
    private String target;

    private ShotView view;
    private TextView status, original, langBtn;
    private TextRecognizer recognizer;
    private LanguageIdentifier identifier;
    private Translator translator;
    private final Handler main = new Handler(Looper.getMainLooper());

    /** A piece of text found on the screen and its translation. */
    private static final class Block {
        final Rect box;
        final String text;
        final int lines;
        String translated;
        int bg = Color.WHITE, fg = Color.BLACK;
        StaticLayout layout;
        RectF drawBox;

        Block(Rect box, String text, int lines) {
            this.box = box;
            this.text = text;
            this.lines = Math.max(1, lines);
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
        target = Store.translateLang(this);

        FrameLayout root = new FrameLayout(this);
        view = new ShotView(this);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));
        bar.setBackground(pill(0xEE202124));
        bar.setElevation(dp(6));
        langBtn = barButton("", v -> switchLanguage());
        original = barButton(getString(R.string.tl_original), v -> {
            showOriginal = !showOriginal;
            original.setText(showOriginal ? R.string.tl_translated : R.string.tl_original);
            view.invalidate();
        });
        bar.addView(langBtn);
        bar.addView(original);
        bar.addView(barButton(getString(R.string.tl_copy), v -> copyAll()));
        bar.addView(barButton(getString(R.string.tl_ai), v -> askAi()));
        bar.addView(barButton("✕", v -> finish()));
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.addView(bar, barLp);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setPadding(dp(18), dp(10), dp(18), dp(10));
        status.setBackground(pill(0xEE202124));
        status.setElevation(dp(6));
        FrameLayout.LayoutParams stLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(status, stLp);

        // Keep the buttons clear of the status bar and navigation bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0, bottom = 0;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                top = in.top;
                bottom = in.bottom;
            }
            barLp.topMargin = top + dp(10);
            stLp.bottomMargin = bottom + dp(24);
            bar.setLayoutParams(barLp);
            status.setLayoutParams(stLp);
            return insets;
        });
        setContentView(root);
        updateLangButton();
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
        if (recognizer != null) recognizer.close();
        if (identifier != null) identifier.close();
        if (translator != null) translator.close();
    }

    private GradientDrawable pill(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(24));
        return g;
    }

    private TextView barButton(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        t.setOnClickListener(l);
        return t;
    }

    private void setStatus(String s) {
        status.setText(s);
        status.setVisibility(s == null ? View.GONE : View.VISIBLE);
    }

    private void updateLangButton() {
        langBtn.setText(target.equals("ar") ? "إلى العربية" : "To English");
    }

    // ---------- Step 1: read the text on the screen ----------

    private void readText() {
        setStatus(getString(R.string.tl_reading));
        final Rect calc = CalculatorActivity.shownBounds;
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        recognizer.process(InputImage.fromBitmap(shot, 0))
                .addOnSuccessListener(result -> {
                    for (Text.TextBlock tb : result.getTextBlocks()) {
                        Rect r = tb.getBoundingBox();
                        if (r == null || tb.getText().trim().isEmpty()) continue;
                        if (area != null && !Rect.intersects(area, r)) continue;
                        if (calc != null && calc.contains(r.centerX(), r.centerY())) continue; // our own calculator
                        // Join the lines of a block into one sentence, as it is one piece of text.
                        Block bl = new Block(r, tb.getText().replace('\n', ' '), tb.getLines().size());
                        sampleColors(bl);
                        blocks.add(bl);
                    }
                    if (blocks.isEmpty()) {
                        setStatus(getString(R.string.tl_none));
                        return;
                    }
                    detectLanguage();
                })
                .addOnFailureListener(e -> setStatus(getString(R.string.tl_none)));
    }

    // ---------- Step 2: which language is it? ----------

    private void detectLanguage() {
        StringBuilder all = new StringBuilder();
        for (Block b : blocks) {
            if (all.length() > 2000) break;
            all.append(b.text).append(". ");
        }
        identifier = LanguageIdentification.getClient();
        identifier.identifyLanguage(all.toString())
                .addOnSuccessListener(code -> translate(code))
                .addOnFailureListener(e -> translate("en"));
    }

    // ---------- Step 3: translate each block ----------

    private void translate(String code) {
        String src = "und".equals(code) ? null : TranslateLanguage.fromLanguageTag(code);
        if (src == null) src = TranslateLanguage.ENGLISH;
        String tgt = target.equals("ar") ? TranslateLanguage.ARABIC : TranslateLanguage.ENGLISH;
        if (src.equals(tgt)) {
            setStatus(getString(R.string.tl_same));
            return;
        }
        if (translator != null) translator.close();
        translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(tgt)
                .build());
        final Translator tr = translator;
        setStatus(getString(R.string.tl_preparing));
        tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(x -> {
                    if (tr != translator) return;
                    setStatus(getString(R.string.tl_translating));
                    List<Task<String>> tasks = new ArrayList<>();
                    for (Block b : blocks) tasks.add(tr.translate(b.text));
                    Tasks.whenAllComplete(tasks).addOnSuccessListener(done -> {
                        if (tr != translator) return;
                        for (int k = 0; k < blocks.size(); k++) {
                            Task<String> t = tasks.get(k);
                            Block b = blocks.get(k);
                            b.translated = t.isSuccessful() ? t.getResult() : null;
                            b.layout = null;
                        }
                        showOriginal = false;
                        original.setText(R.string.tl_original);
                        setStatus(null);
                        view.invalidate();
                    });
                })
                .addOnFailureListener(e -> setStatus(getString(R.string.tl_no_pack)));
    }

    /** The language button: switch between translating into Arabic and into English. */
    private void switchLanguage() {
        target = target.equals("ar") ? "en" : "ar";
        Store.setTranslateLang(this, target);
        updateLangButton();
        if (blocks.isEmpty()) return;
        for (Block b : blocks) {
            b.translated = null;
            b.layout = null;
        }
        view.invalidate();
        detectLanguage();
    }

    // ---------- Actions ----------

    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (Block b : blocks) {
            String t = !showOriginal && b.translated != null ? b.translated : b.text;
            if (sb.length() > 0) sb.append('\n');
            sb.append(t);
        }
        if (sb.length() == 0) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("ScreenAsk", sb.toString()));
        Toast.makeText(this, R.string.tl_copied, Toast.LENGTH_SHORT).show();
    }

    /** Fallback: send the screen (or the box) to the translation AI, the old way. */
    private void askAi() {
        final Bitmap src = shot;
        final Rect crop = area;
        final Context app = getApplicationContext();
        new Thread(() -> {
            Uri uri = null;
            try {
                Bitmap b = crop != null ? Bitmap.createBitmap(src, crop.left, crop.top, crop.width(), crop.height()) : src;
                File f = Dispatcher.save(app, b);
                uri = ShotProvider.uriFor(f);
            } catch (Exception ignored) {
            }
            final Uri u = uri;
            main.post(() -> {
                if (u == null) {
                    Toast.makeText(app, R.string.t_error, Toast.LENGTH_LONG).show();
                    return;
                }
                AiTarget t = AiTarget.fromKey(Store.translateAi(app));
                if (Dispatcher.translate(app, u) == Dispatcher.APP_MISSING) {
                    Toast.makeText(app, getString(R.string.t_app_missing, t.label), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(app, getString(R.string.t_translating, t.label), Toast.LENGTH_SHORT).show();
                    finish();
                }
            });
        }).start();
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
        private final int[] loc = new int[2];

        ShotView(Context c) {
            super(c);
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
            c.restore();
        }
    }
}
