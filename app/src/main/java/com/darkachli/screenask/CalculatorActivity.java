package com.darkachli.screenask;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Scientific calculator laid out like the fx-991ES PLUS 2nd edition: the same keys with their SHIFT
 * (gold), ALPHA (red) and BASE-N (blue) labels. {@link CasioCore} decides what each key does; this class
 * draws the keys and the display. It opens as a floating window, and everything in it grows and shrinks
 * with the window: with − and + at the top, or by dragging the window's corner.
 */
public class CalculatorActivity extends Activity {

    private static final int GOLD = 0xFFE3B341, RED = 0xFFF06478, BLUE = 0xFF5AB4F0, PURPLE = 0xFFB48CF0;
    private static final int BODY = 0xFF1B1B1D, PAPER = 0xFFC9D2C1;

    /** The window's normal size in dp, and how far − and + go from it. */
    private static final int WIDTH = 380, HEIGHT = 800;
    private static final float MIN_SCALE = 0.55f, MAX_SCALE = 1.7f;

    /** The least height, in dp, that the layout needs at its normal width. */
    private static final int LAYOUT_HEIGHT = 640;

    /** Kept while the app runs, so resizing or closing the window loses nothing. */
    private static CasioCore core;

    /** Where the calculator window is on screen (null when closed), so on-screen translation can skip it. */
    static volatile Rect shownBounds;
    private static int shownBy; // which window that is: after − or + the new one opens before the old one has gone
    private boolean started;

    private float unit; // pixels per dp of the layout, at the window's size
    private FrameLayout host;
    private TextView modeView, baseView;
    private MathView inputView, resultView;
    private View calcView;
    private LcdView lcdView;
    private SharedPreferences prefs;

    /** Always a floating window, whatever the user chose for opening the AI apps. */
    static void open(Context c) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        SharedPreferences p = c.getSharedPreferences("calc", MODE_PRIVATE);
        int w = Math.round(Math.min(dm.widthPixels * 0.92f, p.getInt("winW", WIDTH) * dm.density));
        int h = Math.round(Math.min(dm.heightPixels * 0.94f, p.getInt("winH", HEIGHT) * dm.density));
        int left = dm.widthPixels - w - Math.round(24 * dm.density);
        int top = (dm.heightPixels - h) / 2;
        open(c, new Rect(left, top, left + w, top + h));
    }

    private static void open(Context c, Rect bounds) {
        Intent i = new Intent(c, CalculatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(bounds);
        c.startActivity(i, Dispatcher.withWindowingMode(o, Dispatcher.floatingMode()));
    }

    private int dp(float v) {
        return Math.round(v * unit);
    }

    private void textSize(TextView t, float size) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("calc", MODE_PRIVATE);
        if (core == null) {
            core = new CasioCore();
            loadPrefs();
        }
        host = new FrameLayout(this) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                post(CalculatorActivity.this::build);
            }
        };
        host.setBackgroundColor(BODY);
        // Full screen on a phone: keep clear of the status bar, the camera cut-out and the gesture bar.
        host.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets i = ins.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            if (i.left != v.getPaddingLeft() || i.top != v.getPaddingTop() || i.right != v.getPaddingRight() || i.bottom != v.getPaddingBottom()) {
                v.setPadding(i.left, i.top, i.right, i.bottom);
                v.post(this::build);
            }
            return ins;
        });
        setContentView(host);
    }

    /** Lays the calculator out for the window's present size. */
    private void build() {
        int w = host.getWidth() - host.getPaddingLeft() - host.getPaddingRight();
        int h = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
        if (w <= 0 || h <= 0 || isDestroyed()) return;
        unit = Math.min(w / (float) WIDTH, h / (float) LAYOUT_HEIGHT);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(8), dp(4), dp(8), dp(8));
        if (isInMultiWindowMode()) root.addView(buildSizeBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        root.addView(buildLcd(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buildControlArea(), rowLp(2.3f, 6));
        root.addView(row(false, false, "FRAC", "SQRT", "SQ", "POW", "LOG", "LN"), rowLp(1f, 4));
        root.addView(row(false, false, "NEG", "DMS", "HYP", "SIN", "COS", "TAN"), rowLp(1f, 4));
        root.addView(row(false, false, "RCL", "ENG", "(", ")", "SD", "M+"), rowLp(1f, 4));
        root.addView(new View(this), new LinearLayout.LayoutParams(1, dp(6)));
        root.addView(row(true, false, "7", "8", "9", "DEL", "AC"), rowLp(1.3f, 5));
        root.addView(row(true, false, "4", "5", "6", "*", "/"), rowLp(1.3f, 5));
        root.addView(row(true, false, "1", "2", "3", "+", "-"), rowLp(1.3f, 5));
        root.addView(row(true, false, "0", ".", "EXP", "ANS", "="), rowLp(1.3f, 5));
        host.removeAllViews();
        host.addView(root);
        render();
        rememberWindow();
    }

    private void loadPrefs() {
        core.env.ans = Val.num(Double.longBitsToDouble(prefs.getLong("ans", 0)));
        core.env.angle = prefs.getInt("angle", prefs.getBoolean("deg", true) ? Calc.DEG : Calc.RAD);
        core.mathIO = prefs.getBoolean("math", true);
        core.mathO = prefs.getBoolean("mathO", true);
        core.fmt = prefs.getInt("fmt", Calc.NORM1);
        core.fmtDigits = prefs.getInt("fmtDigits", 0);
        core.mixedFrac = prefs.getBoolean("mixed", false);
        core.polar = prefs.getBoolean("polar", false);
        core.statFreq = prefs.getBoolean("freq", false);
        core.comma = prefs.getBoolean("comma", false);
        core.contrast = prefs.getInt("contrast", 1);
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            if (prefs.contains("var_" + v)) core.env.vars.put(v, Val.num(Double.longBitsToDouble(prefs.getLong("var_" + v, 0))));
        }
    }

    private void savePrefs() {
        SharedPreferences.Editor e = prefs.edit();
        e.putLong("ans", Double.doubleToLongBits(core.env.ans.isNum() ? core.env.ans.re : 0));
        e.putInt("angle", core.env.angle);
        e.putBoolean("math", core.mathIO);
        e.putBoolean("mathO", core.mathO);
        e.putInt("fmt", core.fmt);
        e.putInt("fmtDigits", core.fmtDigits);
        e.putBoolean("mixed", core.mixedFrac);
        e.putBoolean("polar", core.polar);
        e.putBoolean("freq", core.statFreq);
        e.putBoolean("comma", core.comma);
        e.putInt("contrast", core.contrast);
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            Val x = core.env.vars.get(v);
            if (x != null && x.isNum()) e.putLong("var_" + v, Double.doubleToLongBits(x.re));
            else e.remove("var_" + v);
        }
        e.apply();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        noteBounds();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        if (shownBy == System.identityHashCode(this)) shownBounds = null;
        savePrefs();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        noteBounds();
    }

    private void noteBounds() {
        if (!started) return;
        shownBounds = windowBounds();
        shownBy = System.identityHashCode(this);
    }

    private LinearLayout.LayoutParams rowLp(float weight, int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        lp.topMargin = dp(topMargin);
        return lp;
    }

    // ---------- Size of the window ----------

    private Rect windowBounds() {
        return new Rect(getWindowManager().getCurrentWindowMetrics().getBounds());
    }

    private DisplayMetrics screen() {
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        return dm;
    }

    /** The calculator opens next time at the size it was left at. */
    private void rememberWindow() {
        Rect b = windowBounds();
        noteBounds();
        DisplayMetrics s = screen();
        // A window as wide or as high as the screen is full screen or half of a split screen.
        if (!isInMultiWindowMode() || b.width() >= s.widthPixels * 0.97f || b.height() >= s.heightPixels * 0.97f) return;
        float d = getResources().getDisplayMetrics().density;
        prefs.edit().putInt("winW", Math.round(b.width() / d)).putInt("winH", Math.round(b.height() / d)).apply();
    }

    private View buildSizeBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bar.addView(sizeButton("−", R.string.calc_smaller, 1 / 1.15f), new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT));
        bar.addView(sizeButton("+", R.string.calc_bigger, 1.15f), new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT));
        return bar;
    }

    private View sizeButton(String face, int description, float factor) {
        TextView t = new TextView(this);
        t.setText(face);
        t.setTextColor(0xFFE0E0E0);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        textSize(t, 22);
        t.setContentDescription(getString(description));
        t.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            resize(factor);
        });
        return t;
    }

    /** An app cannot change its own floating window, so the calculator opens again at the new size. */
    private void resize(float factor) {
        Rect b = windowBounds();
        DisplayMetrics s = screen();
        float d = getResources().getDisplayMetrics().density;
        float now = b.width() / (WIDTH * d);
        float most = Math.min(MAX_SCALE, s.widthPixels * 0.95f / (WIDTH * d));
        float scale = Math.max(MIN_SCALE, Math.min(most, now * factor));
        if (Math.abs(scale / now - 1) < 0.02f) return;
        // On a wide screen the height runs out first: from there on it only gets wider.
        int w = Math.round(WIDTH * d * scale), h = Math.round(Math.min(s.heightPixels * 0.92f, HEIGHT * d * scale));
        int left = Math.max(0, Math.min(s.widthPixels - w, b.centerX() - w / 2));
        int top = Math.max(0, Math.min(s.heightPixels - h, b.centerY() - h / 2));
        prefs.edit().putInt("winW", Math.round(w / d)).putInt("winH", Math.round(h / d)).apply();
        Context app = getApplicationContext();
        finishAndRemoveTask();
        open(app, new Rect(left, top, left + w, top + h));
    }

    // ---------- Display ----------

    private View buildLcd() {
        LinearLayout lcd = new LinearLayout(this);
        lcd.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAPER);
        bg.setCornerRadius(dp(5));
        bg.setStroke(dp(4), 0xFF3A3A3D);
        lcd.setBackground(bg);
        lcd.setPadding(dp(10), dp(5), dp(10), dp(6));

        modeView = new TextView(this);
        textSize(modeView, 10);
        modeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        modeView.setSingleLine(true);
        modeView.setIncludeFontPadding(false);
        lcd.addView(modeView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)));

        FrameLayout screen = new FrameLayout(this);
        LinearLayout calc = new LinearLayout(this);
        calc.setOrientation(LinearLayout.VERTICAL);
        inputView = new MathView(this, 19 * unit, false);
        // Besides the arrows: tap anywhere in the calculation to put the cursor there.
        inputView.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                int at = inputView.caretAt(e.getX(), e.getY());
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                core.tapInput(at < 0 ? Integer.MAX_VALUE : at);
                render();
            }
            return true;
        });
        calc.addView(inputView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        resultView = new MathView(this, 24 * unit, true);
        calc.addView(resultView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        calcView = calc;
        screen.addView(calc);

        baseView = new TextView(this);
        baseView.setTypeface(Typeface.MONOSPACE);
        baseView.setIncludeFontPadding(false);
        textSize(baseView, 15);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT);
        lp.bottomMargin = dp(42);
        screen.addView(baseView, lp);

        lcdView = new LcdView(this, core, this::render);
        screen.addView(lcdView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        lcd.addView(screen, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(108)));
        return lcd;
    }

    private void render() {
        int ink = core.contrast == 0 ? 0xFF4A5048 : core.contrast == 2 ? 0xFF000000 : 0xFF1A1C19;
        modeView.setTextColor(ink);
        baseView.setTextColor(ink);
        inputView.setColor(ink);
        resultView.setColor(ink);
        lcdView.setColor(ink);

        SpannableStringBuilder top = new SpannableStringBuilder();
        for (String m : core.marks()) {
            int from = top.length();
            top.append(m);
            if (m.length() == 1 && "SADRG".contains(m)) { // these stand in a dark box
                top.setSpan(new BackgroundColorSpan(ink), from, top.length(), 0);
                top.setSpan(new ForegroundColorSpan(PAPER), from, top.length(), 0);
            }
            top.append(' ');
        }
        modeView.setText(top);

        boolean calc = core.screen() == CasioCore.CALC;
        calcView.setVisibility(calc ? View.VISIBLE : View.INVISIBLE);
        baseView.setVisibility(calc ? View.VISIBLE : View.INVISIBLE);
        lcdView.setVisibility(calc ? View.GONE : View.VISIBLE);
        if (calc) {
            inputView.setInsertCaret(core.waitingInsert());
            inputView.set(core.input(), core.caret());
            resultView.set(core.result(), -1);
            baseView.setText(core.baseName());
        }
    }

    // ---------- Keys ----------

    private void press(String id) {
        try {
            core.press(id);
        } catch (RuntimeException | StackOverflowError e) {
            // The tab lives in the same process: whatever goes wrong here must not take it down.
            android.util.Log.w("ScreenAsk", "calculator, key " + id, e);
            core.press("ON");
        }
        if (core.off) {
            core.off = false;
            core.press("ON");
            finish();
            return;
        }
        render();
    }

    /** SHIFT ALPHA | cursor pad | MODE ON, then CALC ∫ / x⁻¹ log▿□. */
    private View buildControlArea() {
        LinearLayout area = new LinearLayout(this);
        area.setOrientation(LinearLayout.HORIZONTAL);
        area.addView(pair(new String[]{"SHIFT", "ALPHA"}, new String[]{"CALC", "INT"}),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        padLp.setMarginStart(dp(2));
        padLp.setMarginEnd(dp(2));
        area.addView(new CursorPad(this), padLp);
        area.addView(pair(new String[]{"MODE", "ON"}, new String[]{"INV", "LOGB"}),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return area;
    }

    private View pair(String[] round, String[] below) {
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.addView(row(false, true, round), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f));
        side.addView(row(false, false, below), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return side;
    }

    private LinearLayout row(boolean numberRow, boolean round, String... keys) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (String id : keys) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMarginStart(dp(3));
            lp.setMarginEnd(dp(3));
            r.addView(keyCell(id, numberRow, round), lp);
        }
        return r;
    }

    /** A key with its SHIFT label (gold), BASE-N label (blue) and ALPHA label (red) printed above it, as on the real one. */
    private View keyCell(String id, boolean numberRow, boolean round) {
        CasioCore.Key k = CasioCore.key(id);
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.HORIZONTAL);
        TextView sl = small("", GOLD);
        TextView al = small(k.red, k.red.equals("i") ? PURPLE : RED);
        if (round) {
            // The round keys have their names printed on the body above them.
            sl.setText(k.face);
            sl.setTextColor(k.face.equals("SHIFT") ? GOLD : k.face.equals("ALPHA") ? RED : 0xFFE0E0E0);
            sl.setGravity(Gravity.CENTER | Gravity.BOTTOM);
            sl.setMinLines(2);
            if (k.face.equals("MODE")) {
                android.text.SpannableString ss = new android.text.SpannableString("SETUP\nMODE");
                ss.setSpan(new ForegroundColorSpan(GOLD), 0, 5, 0);
                sl.setSingleLine(false);
                sl.setMaxLines(2);
                sl.setText(ss);
            }
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            if (!k.gold.isEmpty()) {
                sb.append(glyphs(k.gold));
                sb.setSpan(new ForegroundColorSpan(GOLD), 0, sb.length(), 0);
            }
            if (!k.blue.isEmpty()) {
                int st = sb.length();
                sb.append(sb.length() > 0 ? " " : "").append(k.blue);
                sb.setSpan(new ForegroundColorSpan(BLUE), st, sb.length(), 0);
            }
            sl.setText(sb);
            sl.setGravity(Gravity.START);
        }
        labels.addView(sl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!round) labels.addView(al, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.addView(labels);

        TextView key = new TextView(this);
        key.setGravity(Gravity.CENTER);
        key.setText(round ? "" : glyphs(k.face));
        key.setTextColor(Color.WHITE);
        key.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textSize(key, numberRow ? (k.face.length() > 3 ? 15 : 21) : (k.face.length() > 4 ? 11 : 15));
        key.setIncludeFontPadding(false);
        GradientDrawable bg = new GradientDrawable();
        boolean green = k.face.equals("DEL") || k.face.equals("AC");
        if (round) {
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xFF333336);
            bg.setStroke(dp(1), 0xFF55555A);
        } else {
            bg.setCornerRadius(dp(numberRow ? 10 : 8));
            bg.setColor(green ? 0xFF7DB83A : numberRow ? 0xFF6B6C70 : 0xFF111112);
            bg.setStroke(dp(1), green ? 0xFF92CC50 : numberRow ? 0xFF808186 : 0xFF3A3A3D);
        }
        key.setBackground(bg);
        key.setContentDescription(k.face);
        key.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            press(id);
        });
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        if (round) {
            klp = new LinearLayout.LayoutParams(dp(34), 0, 1f);
            klp.gravity = Gravity.CENTER_HORIZONTAL;
            klp.bottomMargin = dp(2);
        }
        cell.addView(key, klp);
        return cell;
    }

    /**
     * Key labels draw the input slots as the real keys do: ■ a filled slot, □ an empty slot, ▴ a small raised
     * slot, ▿ a small lowered slot, ⅟ a fraction, ⫶ two small stacked slots (the limits of ∫ and Σ).
     */
    static CharSequence glyphs(String label) {
        android.text.SpannableString ss = null;
        for (int i = 0; i < label.length(); i++) {
            int kind = "■□▴▿⅟⫶".indexOf(label.charAt(i));
            if (kind < 0) continue;
            if (ss == null) ss = new android.text.SpannableString(label);
            ss.setSpan(new SlotSpan(kind), i, i + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ss != null ? ss : label;
    }

    private static final class SlotSpan extends android.text.style.ReplacementSpan {
        static final int FILLED = 0, EMPTY = 1, RAISED = 2, LOWERED = 3, FRACTION = 4, STACK = 5;
        final int kind;

        SlotSpan(int kind) {
            this.kind = kind;
        }

        @Override
        public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            float ts = p.getTextSize();
            if (fm != null) {
                Paint.FontMetricsInt f = p.getFontMetricsInt();
                fm.ascent = f.ascent;
                fm.descent = f.descent;
                fm.top = f.top;
                fm.bottom = f.bottom;
                fm.leading = f.leading;
            }
            switch (kind) {
                case RAISED:
                case LOWERED:
                case STACK:
                    return Math.round(ts * 0.42f);
                default:
                    return Math.round(ts * 0.62f);
            }
        }

        @Override
        public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint p) {
            float ts = p.getTextSize();
            Paint.Style oldStyle = p.getStyle();
            float oldStroke = p.getStrokeWidth();
            p.setStrokeWidth(Math.max(1f, ts * 0.07f));
            float mid = y - ts * 0.36f;
            switch (kind) {
                case FILLED:
                    square(c, p, x + ts * 0.31f, mid, ts * 0.46f, true);
                    break;
                case EMPTY:
                    square(c, p, x + ts * 0.31f, mid, ts * 0.46f, false);
                    break;
                case RAISED:
                    square(c, p, x + ts * 0.19f, y - ts * 0.64f, ts * 0.30f, true);
                    break;
                case LOWERED:
                    square(c, p, x + ts * 0.21f, y + ts * 0.02f, ts * 0.32f, true);
                    break;
                case STACK:
                    square(c, p, x + ts * 0.2f, y - ts * 0.72f, ts * 0.26f, false);
                    square(c, p, x + ts * 0.2f, y + ts * 0.02f, ts * 0.26f, false);
                    break;
                case FRACTION: {
                    float cx = x + ts * 0.31f, side = ts * 0.30f;
                    square(c, p, cx, mid - ts * 0.30f, side, true);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(cx - ts * 0.26f, mid - ts * 0.035f, cx + ts * 0.26f, mid + ts * 0.035f, p);
                    square(c, p, cx, mid + ts * 0.30f, side, false);
                    break;
                }
                default:
                    break;
            }
            p.setStyle(oldStyle);
            p.setStrokeWidth(oldStroke);
        }

        private static void square(Canvas c, Paint p, float cx, float cy, float side, boolean filled) {
            p.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
            float h = side / 2f, inset = filled ? 0 : p.getStrokeWidth() / 2f;
            c.drawRect(cx - h + inset, cy - h + inset, cx + h - inset, cy + h - inset, p);
        }
    }

    private TextView small(String s, int color) {
        TextView t = new TextView(this);
        t.setText(glyphs(s));
        t.setTextColor(color);
        textSize(t, 9);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** The round 4-way pad: ◀ ▶ move the cursor, ▲ ▼ go up and down. */
    private final class CursorPad extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pressed = -1;

        CursorPad(Context c) {
            super(c);
            setContentDescription("REPLAY");
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - dp(3);
            ring.setColor(0xFF3A3A3E);
            c.drawCircle(cx, cy, r, ring);
            ring.setColor(0xFF2A2A2D);
            c.drawCircle(cx, cy, r * 0.93f, ring);
            ring.setColor(0xFF1B1B1D);
            c.drawCircle(cx, cy, r * 0.34f, ring);
            arrow.setTextAlign(Paint.Align.CENTER);
            float a = r * 0.13f, d = r * 0.66f;
            float[][] centers = {{cx, cy - d}, {cx + d, cy}, {cx, cy + d}, {cx - d, cy}};
            for (int k = 0; k < 4; k++) {
                arrow.setColor(k == pressed ? GOLD : 0xFFEDEDED);
                Path p = new Path();
                float x = centers[k][0], y = centers[k][1];
                if (k == 0) {
                    p.moveTo(x, y - a);
                    p.lineTo(x - a, y + a * 0.6f);
                    p.lineTo(x + a, y + a * 0.6f);
                } else if (k == 2) {
                    p.moveTo(x, y + a);
                    p.lineTo(x - a, y - a * 0.6f);
                    p.lineTo(x + a, y - a * 0.6f);
                } else if (k == 1) {
                    p.moveTo(x + a, y);
                    p.lineTo(x - a * 0.6f, y - a);
                    p.lineTo(x - a * 0.6f, y + a);
                } else {
                    p.moveTo(x - a, y);
                    p.lineTo(x + a * 0.6f, y - a);
                    p.lineTo(x + a * 0.6f, y + a);
                }
                p.close();
                c.drawPath(p, arrow);
            }
            arrow.setColor(0xFF9A9AA0);
            arrow.setTextSize(r * 0.13f);
            c.drawText("REPLAY", cx, cy + r * 0.05f, arrow);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float dx = e.getX() - getWidth() / 2f, dy = e.getY() - getHeight() / 2f;
            int dir = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 1 : 3) : (dy > 0 ? 2 : 0);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                pressed = dir;
                invalidate();
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                press(dir == 0 ? "UP" : dir == 1 ? "RIGHT" : dir == 2 ? "DOWN" : "LEFT");
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                pressed = -1;
                invalidate();
            }
            return true;
        }
    }
}
