package com.darkachli.screenask;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

import static com.darkachli.screenask.MathText.*;

/**
 * Scientific calculator laid out and behaving like the fx-991ES PLUS 2nd edition: the same keys with
 * their SHIFT (gold), ALPHA (red) and BASE-N (blue) labels, the Math display (stacked fractions,
 * raised powers), the eight modes COMP, CMPLX, STAT, BASE-N, EQN, MATRIX, TABLE and VECTOR, SETUP,
 * CALC and SOLVE, 40 constants and 40 unit conversions. It always opens as a floating window.
 */
public class CalculatorActivity extends Activity {

    private static final int GOLD = 0xFFE3B341, RED = 0xFFF06478, BLUE = 0xFF5AB4F0, PURPLE = 0xFFB48CF0;
    private static final int COMP = 1, CMPLX = 2, STAT = 3, BASEN = 4, EQN = 5, MATRIX = 6, TABLE = 7, VECTOR = 8;

    private int mode = COMP;
    private final Calc.Env env = new Calc.Env();
    private boolean mathIO = true, mixedFrac = false, polar = false, statFreq = false, comma = false;
    private int fmt = Calc.NORM1, fmtDigits = 0, contrast = 1;
    private int base = BaseN.DEC;
    private long baseAns = 0;

    private final StringBuilder expr = new StringBuilder();
    private int cursor = 0;
    private boolean shift, alpha, hyp, stoArmed, rclArmed;
    private boolean justEvaluated;
    private Calc.Result last;
    private String lastInput = "";
    private boolean showExact = true, showMixed, showDms;
    private Integer engShift;
    private List<String> eqnLines;
    private int eqnIdx;
    private final List<String> history = new ArrayList<>();
    private int historyPos = -1;

    /** Where the calculator window is on screen (null when closed), so on-screen translation can skip it. */
    static volatile android.graphics.Rect shownBounds;

    private TextView modeView;
    private MathView inputView, resultView;
    private SharedPreferences prefs;

    /** Always a floating window, whatever the user chose for opening the AI apps. */
    static void open(Context c) {
        Intent i = new Intent(c, CalculatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.round(Math.min(dm.widthPixels * 0.92f, 380 * dm.density));
        int h = Math.round(Math.min(dm.heightPixels * 0.94f, 800 * dm.density));
        int left = dm.widthPixels - w - Math.round(24 * dm.density);
        int top = (dm.heightPixels - h) / 2;
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(new android.graphics.Rect(left, top, left + w, top + h));
        try {
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
        } catch (Throwable ignored) {
        }
        c.startActivity(i, o.toBundle());
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ---------- Keys ----------

    /** A key: what is printed on it, its gold / red / blue labels, and what it does plain, after SHIFT and after ALPHA. */
    private static final class Key {
        final String face, gold, red, blue, act, shiftAct, alphaAct;

        Key(String face, String gold, String red, String blue, String act, String shiftAct, String alphaAct) {
            this.face = face;
            this.gold = gold;
            this.red = red;
            this.blue = blue;
            this.act = act;
            this.shiftAct = shiftAct;
            this.alphaAct = alphaAct;
        }
    }

    private static Key k(String face, String gold, String red, String blue, String act, String shiftAct, String alphaAct) {
        return new Key(face, gold, red, blue, act, shiftAct, alphaAct);
    }

    private static String t(char open) {
        return template(open);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("calc", MODE_PRIVATE);
        loadPrefs();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF1B1B1D);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));
        // Full screen on a phone: keep clear of the status bar, the camera cut-out and the gesture bar.
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int l, t, r, b;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = ins.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = ins.getSystemWindowInsetLeft();
                t = ins.getSystemWindowInsetTop();
                r = ins.getSystemWindowInsetRight();
                b = ins.getSystemWindowInsetBottom();
            }
            v.setPadding(dp(8) + l, dp(8) + t, dp(8) + r, dp(8) + b);
            return ins;
        });

        root.addView(buildLcd(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buildControlArea(), rowLp(2.3f, 6));

        Key[][] fnRows = {
                {k("⅟", "■⅟", "", "", t(FRAC), t(MIXED), ""),
                        k("√■", "∛■", "", "", t(SQRT), ROOT + "3" + SEP + END, ""),
                        k("x²", "x³", "", "DEC", "²", "³", ""),
                        k("x▴", "▴√□", "", "HEX", t(POW), t(ROOT), ""),
                        k("log", "10▴", "", "BIN", String.valueOf(LOG), "10" + t(POW), ""),
                        k("ln", "e▴", "", "OCT", String.valueOf(LN), "e" + t(POW), "")},
                {k("(−)", "∠", "A", "", "#neg", String.valueOf(ANGLE), "A"),
                        k("°′″", "←", "B", "", "#dms", "#dmsback", "B"),
                        k("hyp", "Abs", "C", "", "#hyp", t(ABS), "C"),
                        k("sin", "sin⁻¹", "D", "", String.valueOf(SIN), String.valueOf(ASIN), "D"),
                        k("cos", "cos⁻¹", "E", "", String.valueOf(COS), String.valueOf(ACOS), "E"),
                        k("tan", "tan⁻¹", "F", "", String.valueOf(TAN), String.valueOf(ATAN), "F")},
                {k("RCL", "STO", "", "", "#rcl", "#sto", ""),
                        k("ENG", "←", "i", "", "#eng", "#engback", String.valueOf(IMAG)),
                        k("(", "%", "", "", "(", "%", ""),
                        k(")", ",", "X", "", ")", ",", "X"),
                        k("S⇔D", "a b/c⇔d/c", "Y", "", "#sd", "#mixed", "Y"),
                        k("M+", "M−", "M", "", "#mplus", "#mminus", "M")},
        };
        for (Key[] row : fnRows) root.addView(row(row, false, false), rowLp(1f, 4));

        Key[][] numRows = {
                {k("7", "CONST", "", "", "7", "#const", ""), k("8", "CONV", "", "", "8", "#conv", ""),
                        k("9", "CLR", "", "", "9", "#clr", ""), k("DEL", "INS", "", "", "#del", "#ins", ""),
                        k("AC", "OFF", "", "", "#ac", "#off", "")},
                {k("4", "MATRIX", "", "", "4", "#matrix", ""), k("5", "VECTOR", "", "", "5", "#vector", ""),
                        k("6", "", "", "", "6", "", ""), k("×", "nPr", "", "", "×", String.valueOf(NPR), ""),
                        k("÷", "nCr", "", "", "÷", String.valueOf(NCR), "")},
                {k("1", "STAT", "", "", "1", "#stat", ""), k("2", "CMPLX", "", "", "2", "#cmplx", ""),
                        k("3", "BASE", "", "", "3", "#base", ""), k("+", "Pol", "", "", "+", String.valueOf(POL), ""),
                        k("−", "Rec", "", "", "−", String.valueOf(REC), "")},
                {k("0", "Rnd", "", "", "0", "#rnd", ""), k("•", "Ran#", "RanInt", "", ".", String.valueOf(RAN), String.valueOf(RANINT)),
                        k("×10ˣ", "π", "e", "", String.valueOf(EXP10), String.valueOf(PI), String.valueOf(EULER)),
                        k("Ans", "DRG▶︎", "", "", String.valueOf(ANS), "#drg", ""), k("=", "", "", "", "#eq", "", "")},
        };
        View gap = new View(this);
        root.addView(gap, new LinearLayout.LayoutParams(1, dp(6)));
        for (Key[] row : numRows) root.addView(row(row, true, false), rowLp(1.3f, 5));

        setContentView(root);
        clearLine();
        render();
    }

    private void loadPrefs() {
        env.ans = Val.num(Double.longBitsToDouble(prefs.getLong("ans", 0)));
        env.angle = prefs.getInt("angle", prefs.getBoolean("deg", true) ? Calc.DEG : Calc.RAD);
        mathIO = prefs.getBoolean("math", true);
        fmt = prefs.getInt("fmt", Calc.NORM1);
        fmtDigits = prefs.getInt("fmtDigits", 0);
        mixedFrac = prefs.getBoolean("mixed", false);
        polar = prefs.getBoolean("polar", false);
        statFreq = prefs.getBoolean("freq", false);
        comma = prefs.getBoolean("comma", false);
        contrast = prefs.getInt("contrast", 1);
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            if (prefs.contains("var_" + v)) env.vars.put(v, Val.num(Double.longBitsToDouble(prefs.getLong("var_" + v, 0))));
        }
    }

    private void savePrefs() {
        SharedPreferences.Editor e = prefs.edit();
        e.putLong("ans", Double.doubleToLongBits(env.ans.isNum() ? env.ans.re : 0));
        e.putInt("angle", env.angle);
        e.putBoolean("math", mathIO);
        e.putInt("fmt", fmt);
        e.putInt("fmtDigits", fmtDigits);
        e.putBoolean("mixed", mixedFrac);
        e.putBoolean("polar", polar);
        e.putBoolean("freq", statFreq);
        e.putBoolean("comma", comma);
        e.putInt("contrast", contrast);
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            Val x = env.vars.get(v);
            if (x != null && x.isNum()) e.putLong("var_" + v, Double.doubleToLongBits(x.re));
            else e.remove("var_" + v);
        }
        e.apply();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        View d = getWindow().getDecorView();
        int[] loc = new int[2];
        d.getLocationOnScreen(loc);
        shownBounds = new android.graphics.Rect(loc[0], loc[1], loc[0] + d.getWidth(), loc[1] + d.getHeight());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        shownBounds = null;
    }

    private LinearLayout.LayoutParams rowLp(float weight, int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        lp.topMargin = dp(topMargin);
        return lp;
    }

    // ---------- Display ----------

    private int lcdInk() {
        return contrast == 0 ? 0xFF4A5048 : contrast == 2 ? 0xFF000000 : 0xFF1A1C19;
    }

    private View buildLcd() {
        LinearLayout lcd = new LinearLayout(this);
        lcd.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFC9D2C1);
        bg.setCornerRadius(dp(5));
        bg.setStroke(dp(4), 0xFF3A3A3D);
        lcd.setBackground(bg);
        lcd.setPadding(dp(10), dp(4), dp(10), dp(6));

        modeView = new TextView(this);
        modeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        modeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        modeView.setSingleLine(true);
        lcd.addView(modeView);

        inputView = new MathView(this, 19, false);
        // Besides the arrows: tap anywhere in the calculation to put the cursor there.
        inputView.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) tapInput(e.getX(), e.getY());
            return true;
        });
        lcd.addView(inputView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        resultView = new MathView(this, 24, true);
        lcd.addView(resultView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        applyContrast();
        return lcd;
    }

    private void applyContrast() {
        int ink = lcdInk();
        modeView.setTextColor(ink);
        inputView.setColor(ink);
        resultView.setColor(ink);
    }

    // ---------- Top area: SHIFT ALPHA | cursor pad | MODE ON, then CALC ∫ / x⁻¹ log▿□ ----------

    private View buildControlArea() {
        LinearLayout area = new LinearLayout(this);
        area.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(row(new Key[]{k("SHIFT", "", "", "", "#shift", "", ""), k("ALPHA", "", "", "", "#alpha", "", "")}, false, true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f));
        left.addView(row(new Key[]{k("CALC", "SOLVE", "=", "", "#calc", "#solve", "="),
                        k("∫⫶■", "d/dx■", ":", "", t(INTEG), t(DIFF), ":")}, false, false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.addView(row(new Key[]{k("MODE", "", "", "", "#mode", "#setup", ""), k("ON", "", "", "", "#ac", "", "")}, false, true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f));
        right.addView(row(new Key[]{k("x⁻¹", "x!", "", "", String.valueOf(INV), "!", ""),
                        k("log▿□", "Σ⫶■", "", "", t(LOGB), t(SUM), "")}, false, false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        area.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        padLp.setMarginStart(dp(2));
        padLp.setMarginEnd(dp(2));
        area.addView(new CursorPad(this), padLp);
        area.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return area;
    }

    private LinearLayout row(Key[] keys, boolean numberRow, boolean round) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (Key k : keys) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMarginStart(dp(3));
            lp.setMarginEnd(dp(3));
            r.addView(keyCell(k, numberRow, round), lp);
        }
        return r;
    }

    /** A key with its SHIFT label (gold), BASE-N label (blue) and ALPHA label (red) printed above it, as on the real one. */
    private View keyCell(Key k, boolean numberRow, boolean round) {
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
        key.setTextSize(TypedValue.COMPLEX_UNIT_SP, numberRow ? (k.face.length() > 3 ? 15 : 21) : (k.face.length() > 4 ? 11 : 15));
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
            press(k);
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    // ---------- Pressing keys ----------

    private void press(Key k) {
        String action = shift && !k.shiftAct.isEmpty() ? k.shiftAct : alpha && !k.alphaAct.isEmpty() ? k.alphaAct : k.act;
        if (action.equals("#shift")) {
            shift = !shift;
            alpha = false;
            render();
            return;
        }
        if (action.equals("#alpha")) {
            alpha = !alpha;
            shift = false;
            render();
            return;
        }
        // STO / RCL wait for a variable key: the one with a red letter.
        if (stoArmed || rclArmed) {
            boolean sto = stoArmed;
            stoArmed = rclArmed = false;
            shift = alpha = false;
            if (k.red.length() == 1 && Calc.VAR_NAMES.contains(k.red)) {
                if (sto) storeTo(k.red.charAt(0));
                else recall(k.red.charAt(0));
            }
            render();
            return;
        }
        boolean wasShift = shift, wasAlpha = alpha;
        shift = false;
        alpha = false;
        if (mode == BASEN && !wasShift && !wasAlpha) action = baseKey(k, action);

        switch (action) {
            case "":
                break;
            case "#hyp":
                hyp = !hyp;
                break;
            case "#drg":
                drgMenu();
                break;
            case "#ac":
                clearLine();
                break;
            case "#off":
                finish();
                return;
            case "#del":
                if (justEvaluated) {
                    justEvaluated = false;
                    eqnLines = null;
                    cursor = expr.length();
                    resultView.set("", -1);
                } else {
                    deleteBeforeCursor();
                }
                break;
            case "#ins":
                Toast.makeText(this, R.string.calc_ins, Toast.LENGTH_SHORT).show();
                break;
            case "#eq":
                evaluate();
                break;
            case "#neg":
                insert(String.valueOf(MINUS), false);
                break;
            case "#sd":
                if (justEvaluated && last != null) {
                    showExact = !showExact;
                    engShift = null;
                    showDms = false;
                    showResult();
                }
                break;
            case "#mixed":
                if (justEvaluated && last != null) {
                    showMixed = !showMixed;
                    showExact = true;
                    engShift = null;
                    showResult();
                }
                break;
            case "#eng":
            case "#engback":
                if (justEvaluated && last != null && last.value.isReal()) {
                    boolean up = action.equals("#eng");
                    engShift = engShift == null ? (up ? 0 : -1) : engShift + (up ? 1 : -1);
                    showResult();
                }
                break;
            case "#dms":
                if (justEvaluated && last != null && last.value.isReal()) {
                    showDms = !showDms;
                    showResult();
                } else {
                    insert(String.valueOf(DMS), false);
                }
                break;
            case "#dmsback":
                if (justEvaluated && last != null) {
                    showDms = false;
                    showExact = false;
                    showResult();
                }
                break;
            case "#rcl":
                rclArmed = true;
                break;
            case "#sto":
                stoArmed = true;
                break;
            case "#mplus":
            case "#mminus":
                memoryAdd(action.equals("#mplus") ? 1 : -1);
                break;
            case "#mode":
                modeMenu();
                break;
            case "#setup":
                setupMenu();
                break;
            case "#clr":
                clrMenu();
                break;
            case "#const":
                constMenu();
                break;
            case "#conv":
                convMenu();
                break;
            case "#stat":
                if (mode == STAT) statMenu();
                break;
            case "#cmplx":
                if (mode == CMPLX) cmplxMenu();
                break;
            case "#base":
                if (mode == BASEN) baseMenu();
                break;
            case "#matrix":
                if (mode == MATRIX) matrixMenu();
                break;
            case "#vector":
                if (mode == VECTOR) vectorMenu();
                break;
            case "#rnd":
                rnd();
                break;
            case "#calc":
                calcKey();
                break;
            case "#solve":
                solveKey();
                break;
            case "#dec":
            case "#hex":
            case "#bin":
            case "#oct":
                setBase(action);
                break;
            default:
                insert(applyHyp(action), true);
                break;
        }
        render();
    }

    /** In BASE-N the blue keys pick the base and the A–F keys type hexadecimal digits. */
    private String baseKey(Key k, String action) {
        switch (k.blue) {
            case "DEC": return "#dec";
            case "HEX": return "#hex";
            case "BIN": return "#bin";
            case "OCT": return "#oct";
            default: break;
        }
        if (k.red.length() == 1 && "ABCDEF".contains(k.red)) return k.red;
        if (action.equals(".")) return "";
        return action;
    }

    /** With hyp on, sin/cos/tan become sinh/cosh/tanh (and their inverses). */
    private String applyHyp(String action) {
        if (!hyp || action.length() != 1) return action;
        char c = action.charAt(0);
        char[][] map = {{SIN, SINH}, {COS, COSH}, {TAN, TANH}, {ASIN, ASINH}, {ACOS, ACOSH}, {ATAN, ATANH}};
        for (char[] m : map) {
            if (c == m[0]) {
                hyp = false;
                return String.valueOf(m[1]);
            }
        }
        return action;
    }

    /** Keys that carry on from the last answer: pressed after =, they start the line with Ans. */
    private static boolean continuesAns(String text) {
        if (text.isEmpty()) return false;
        char c = text.charAt(0);
        return c == '+' || c == MINUS || c == TIMES || c == DIVIDE || c == SQUARE || c == CUBE || c == INV
                || c == FACTORIAL || c == POW || c == PERCENT || c == NCR || c == NPR || c == FRAC || c == DOT
                || c == AND || c == OR || c == XOR || c == XNOR || c == XHAT || c == YHAT || c == XHAT1 || c == XHAT2
                || c == TO_T || c == TO_POLAR || c == TO_RECT || c == DEG_U || c == RAD_U || c == GRA_U || isConv(c);
    }

    private void insert(String text, boolean carryAns) {
        if (justEvaluated) {
            // Like the real calculator: an operator continues from Ans, anything else starts a new line.
            expr.setLength(0);
            cursor = 0;
            if (carryAns && continuesAns(text) && mode != TABLE) {
                if (text.charAt(0) == FRAC) text = FRAC + String.valueOf(ANS) + SEP + END;
                else {
                    expr.append(ANS);
                    cursor = 1;
                }
            }
            justEvaluated = false;
            eqnLines = null;
            resultView.set("", -1);
        }
        expr.insert(cursor, text);
        int start = cursor;
        cursor += text.length();
        // Put the cursor in the first empty slot of a template just typed.
        for (int p = start; p < start + text.length(); p++) {
            char c = expr.charAt(p);
            if (isOpen(c) || c == SEP) {
                char next = expr.charAt(p + 1);
                if (next == SEP || next == END) {
                    cursor = p + 1;
                    break;
                }
            }
        }
        historyPos = -1;
    }

    private void deleteBeforeCursor() {
        if (cursor == 0) return;
        char c = expr.charAt(cursor - 1);
        if (c == END) {
            int open = enclosingOpen(expr, cursor - 1);
            if (open < 0) open = cursor - 1;
            expr.delete(open, cursor);
            cursor = open;
        } else if (isOpen(c) || c == SEP) {
            int open = isOpen(c) ? cursor - 1 : enclosingOpen(expr, cursor - 1);
            if (open >= 0 && isEmptyTemplate(expr, open)) {
                int close = closeOf(expr, open);
                expr.delete(open, Math.min(expr.length(), close + 1));
                cursor = open;
            } else {
                cursor--;
            }
        } else {
            expr.deleteCharAt(cursor - 1);
            cursor--;
        }
    }

    private void moveCursor(int dir) {
        if (justEvaluated) {
            // As on the real calculator: an arrow after = brings the calculation back for editing.
            justEvaluated = false;
            eqnLines = null;
            if (expr.length() == 0 && !history.isEmpty()) expr.append(history.get(history.size() - 1));
            cursor = dir < 0 ? expr.length() : 0;
            resultView.set("", -1);
        } else if (dir < 0) {
            cursor = cursor == 0 ? expr.length() : cursor - 1;
        } else {
            cursor = cursor == expr.length() ? 0 : cursor + 1;
        }
    }

    /** A tap on the calculation line: edit it, with the cursor where the finger landed. */
    private void tapInput(float x, float y) {
        if (mode == EQN && eqnLines != null) return;
        if (justEvaluated) {
            justEvaluated = false;
            eqnLines = null;
            if (expr.length() == 0 && !history.isEmpty()) expr.append(history.get(history.size() - 1));
            resultView.set("", -1);
        }
        int at = inputView.caretAt(x, y);
        if (mode == TABLE) at -= 5; // the "f(X)=" in front
        if (at < 0) at = mode == TABLE ? 0 : expr.length();
        cursor = Math.min(at, expr.length());
        shift = alpha = false;
        inputView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        render();
    }

    /** ▲ ▼: between numerator and denominator inside a fraction, between EQN answers, else earlier calculations. */
    private void upDown(int dir) {
        if (eqnLines != null && justEvaluated) {
            eqnIdx = Math.max(0, Math.min(eqnLines.size() - 1, eqnIdx + dir));
            resultView.set(commas(eqnLines.get(eqnIdx)), -1);
            return;
        }
        if (!justEvaluated) {
            int open = enclosingOpen(expr, cursor);
            if (open >= 0 && expr.charAt(open) == FRAC) {
                int[] b = slotBounds(expr, open);
                boolean inNum = cursor < b[1];
                if (dir > 0 && inNum) {
                    cursor = b[2];
                    return;
                }
                if (dir < 0 && !inNum) {
                    cursor = b[1] - 1;
                    return;
                }
            }
        }
        browseHistory(dir);
    }

    private void browseHistory(int dir) {
        if (history.isEmpty()) return;
        if (historyPos == -1) historyPos = history.size();
        historyPos = Math.max(0, Math.min(history.size() - 1, historyPos + dir));
        expr.setLength(0);
        expr.append(history.get(historyPos));
        cursor = expr.length();
        justEvaluated = false;
        eqnLines = null;
        resultView.set("", -1);
    }

    private void clearLine() {
        expr.setLength(0);
        cursor = 0;
        hyp = false;
        stoArmed = rclArmed = false;
        justEvaluated = false;
        eqnLines = null;
        historyPos = -1;
        resultView.set("", -1);
    }

    // ---------- = ----------

    private void evaluate() {
        if (mode == TABLE) {
            if (expr.length() > 0) tableRange();
            return;
        }
        if (mode == EQN) {
            eqnMenu();
            return;
        }
        if (expr.length() == 0) return;
        if (mode == BASEN) {
            try {
                baseAns = BaseN.evaluate(expr.toString(), base, baseAns);
                remember();
                justEvaluated = true;
                resultView.set(BaseN.format(baseAns, base), -1);
            } catch (RuntimeException e) {
                showError(e);
            }
            return;
        }
        try {
            Calc.Result r = Calc.evaluate(expr.toString(), env);
            accept(r, expr.toString());
        } catch (RuntimeException e) {
            showError(e);
        }
    }

    private void remember() {
        if (history.isEmpty() || !history.get(history.size() - 1).contentEquals(expr)) history.add(expr.toString());
        if (history.size() > 30) history.remove(0);
        historyPos = -1;
    }

    private void accept(Calc.Result r, String input) {
        last = r;
        lastInput = input;
        Val v = r.value;
        if (v.m != null) env.mats[3] = v;
        else if (v.v != null) env.vcts[3] = v;
        else env.ans = v;
        remember();
        justEvaluated = true;
        engShift = null;
        showDms = false;
        showMixed = mixedFrac;
        showExact = mathIO;
        savePrefs();
        showResult();
    }

    private void showError(RuntimeException e) {
        String msg = e.getMessage();
        if (msg == null || !(msg.endsWith("ERROR") || msg.equals("Can't Solve"))) msg = "Syntax ERROR";
        resultView.set(msg, -1);
        justEvaluated = false;
    }

    private void showResult() {
        if (last == null) return;
        Val v = last.value;
        String disp;
        if (last.note != null) disp = last.note;
        else if (v.m != null) disp = matrixText(v.m);
        else if (v.v != null) disp = matrixText(new double[][]{v.v});
        else if (env.complex && (v.im != 0 || last.form != 0 || polar)) disp = complexText(v);
        else disp = realText(v.re);
        resultView.set(commas(disp), -1);
    }

    private boolean surdsOk() {
        for (char c : lastInput.toCharArray()) {
            if (c == SQRT || c == SQRT_F || c == SIN || c == COS || c == TAN || c == POW || c == ROOT) return true;
        }
        return false;
    }

    private boolean piOk() {
        for (char c : lastInput.toCharArray()) {
            if (c == PI) return true;
            if ((c == ASIN || c == ACOS || c == ATAN) && env.angle == Calc.RAD) return true;
        }
        return false;
    }

    private String realText(double x) {
        if (showDms) return Calc.formatDms(x);
        if (engShift != null) return Calc.formatEng(x, engShift, false);
        if (showExact) {
            String e = Calc.exact(x, showMixed, surdsOk(), piOk());
            if (e != null) return e;
        }
        return Calc.format(x, fmt, fmtDigits, false);
    }

    private String complexText(Val v) {
        boolean toPolar = last.form == 1 || (last.form == 0 && polar);
        if (toPolar) {
            double r = Math.hypot(v.re, v.im), th = Math.atan2(v.im, v.re);
            th = env.angle == Calc.DEG ? Math.toDegrees(th) : env.angle == Calc.GRA ? th * 200 / Math.PI : th;
            return realText(r) + "∠" + realText(Calc.clean(th));
        }
        double re = Calc.clean(v.re), im = Calc.clean(v.im);
        if (im == 0) return realText(re);
        String ims = Math.abs(im) == 1 ? "" : realText(Math.abs(im));
        String imPart = ims + "i";
        if (re == 0) return (im < 0 ? "−" : "") + imPart;
        return realText(re) + (im < 0 ? "−" : "+") + imPart;
    }

    private String matrixText(double[][] m) {
        String[][] cells = new String[m.length][m[0].length];
        for (int r = 0; r < m.length; r++) {
            for (int c = 0; c < m[0].length; c++) {
                double x = Math.abs(m[r][c]) < 1e-10 ? 0 : m[r][c];
                String e = mathIO ? Calc.exact(x, false, false, false) : null;
                cells[r][c] = e != null ? e : Calc.format(x, fmt, fmtDigits, false);
            }
        }
        return MathText.matrix(cells);
    }

    private String commas(String s) {
        return comma ? s.replace('.', ',') : s;
    }

    private void rnd() {
        if (!justEvaluated || last == null || !last.value.isReal()) return;
        double x = env.ans.re;
        if (fmt == Calc.FIX) x = new BigDecimal(x).setScale(fmtDigits, java.math.RoundingMode.HALF_UP).doubleValue();
        else if (fmt == Calc.SCI) x = new BigDecimal(x).round(new MathContext(fmtDigits == 0 ? 10 : fmtDigits)).doubleValue();
        else x = new BigDecimal(x).round(new MathContext(10)).doubleValue();
        env.ans = Val.num(x);
        last = new Calc.Result(env.ans, null, 0);
        savePrefs();
        showResult();
    }

    // ---------- Variables and memory ----------

    private void storeTo(char v) {
        try {
            Val val;
            if (justEvaluated || expr.length() == 0) val = env.ans;
            else {
                Calc.Result r = Calc.evaluate(expr.toString(), env);
                accept(r, expr.toString());
                val = r.value;
            }
            if (!val.isNum()) throw Val.math();
            env.vars.put(v, val);
            savePrefs();
            Toast.makeText(this, "→" + v, Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            showError(e);
        }
    }

    private void recall(char v) {
        clearLine();
        expr.append(v);
        cursor = 1;
        evaluate();
    }

    private void memoryAdd(int sign) {
        if (!justEvaluated && expr.length() > 0) evaluate();
        if (!justEvaluated || !env.ans.isNum()) return;
        Val m = env.vars.get('M');
        Val add = sign > 0 ? env.ans : env.ans.neg();
        env.vars.put('M', m == null ? add : m.add(add));
        savePrefs();
    }

    // ---------- CALC and SOLVE ----------

    /** The variables the line uses, in order. */
    private List<Character> varsIn(String s, boolean skipTarget) {
        List<Character> out = new ArrayList<>();
        int from = 0;
        if (skipTarget && s.length() > 1 && s.charAt(1) == EQUALS && Calc.VAR_NAMES.indexOf(s.charAt(0)) >= 0) from = 2;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Calc.VAR_NAMES.indexOf(c) >= 0 && !out.contains(c)) out.add(c);
        }
        return out;
    }

    private void calcKey() {
        if (mode == BASEN || mode == TABLE || mode == EQN) return;
        if (justEvaluated) justEvaluated = false;
        if (expr.length() == 0) return;
        String line = expr.toString();
        List<Character> vars = varsIn(line, true);
        askVars("CALC", vars, null, values -> {
            try {
                accept(Calc.evaluate(line, env), line);
            } catch (RuntimeException e) {
                showError(e);
            }
            render();
        });
    }

    private void solveKey() {
        if (mode != COMP || expr.length() == 0) return;
        String line = expr.toString();
        List<Character> vars = varsIn(line, false);
        if (vars.isEmpty()) {
            resultView.set("Syntax ERROR", -1);
            return;
        }
        char target = vars.contains('X') ? 'X' : vars.get(0);
        askVars("SOLVE", vars, target, values -> {
            try {
                double[] r = Calc.solve(line, env, target, env.var(target));
                env.vars.put(target, Val.num(r[0]));
                env.ans = Val.num(r[0]);
                lastInput = line;
                last = new Calc.Result(env.ans, null, 0);
                remember();
                justEvaluated = true;
                showExact = mathIO;
                showMixed = mixedFrac;
                engShift = null;
                showDms = false;
                savePrefs();
                resultView.set(commas(target + "=" + realText(r[0]) + "   L−R=" + Calc.format(r[1], Calc.NORM1, 0, false)), -1);
            } catch (RuntimeException e) {
                showError(e);
            }
            render();
        });
    }

    private interface Done {
        void run(double[] values);
    }

    /** "A?" "X?": one box per variable, filled with its value, like the CALC and SOLVE prompts. */
    private void askVars(String title, List<Character> vars, Character solveFor, Done then) {
        if (vars.isEmpty()) {
            then.run(new double[0]);
            return;
        }
        LinearLayout box = form();
        EditText[] fields = new EditText[vars.size()];
        for (int k = 0; k < vars.size(); k++) {
            char v = vars.get(k);
            String label = v + "?" + (solveFor != null && v == solveFor ? "  (" + getString(R.string.calc_solve_start) + ")" : "");
            fields[k] = field(box, label, plain(env.var(v)));
        }
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(title).setView(scroll(box))
                .setPositiveButton("=", null).setNegativeButton(android.R.string.cancel, null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            double[] vals = new double[fields.length];
            for (int k = 0; k < fields.length; k++) {
                Double d = readNumber(fields[k]);
                if (d == null) return;
                vals[k] = d;
            }
            for (int k = 0; k < fields.length; k++) env.vars.put(vars.get(k), Val.num(vals[k]));
            dlg.dismiss();
            then.run(vals);
        }));
        dlg.show();
    }

    // ---------- Small form helpers ----------

    private LinearLayout form() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        return box;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this);
        s.addView(v);
        return s;
    }

    private EditText field(LinearLayout parent, String label, String value) {
        LinearLayout line = gridRow();
        TextView l = new TextView(this);
        l.setText(label);
        l.setMinWidth(dp(56));
        line.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(value);
        e.setSelectAllOnFocus(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        line.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(line);
        return e;
    }

    /** A number typed in a box; simple expressions such as 1/2, -3 or 2^3 are worked out. Null if invalid. */
    private Double readNumber(EditText e) {
        String t = e.getText().toString().trim();
        if (t.isEmpty()) return 0.0;
        t = t.replace('-', MINUS).replace('/', DIVIDE).replace('*', TIMES).replace(',', '.').replace("pi", "π")
                .replace('E', EXP10);
        try {
            return Calc.evaluate(t, env).value.real();
        } catch (RuntimeException ex) {
            e.setError("Syntax ERROR");
            return null;
        }
    }

    private void menu(String title, String[] items, android.content.DialogInterface.OnClickListener l) {
        new AlertDialog.Builder(this).setTitle(title).setItems(items, l).show();
    }

    private static String[] numbered(String... items) {
        String[] out = new String[items.length];
        for (int k = 0; k < items.length; k++) out[k] = (k + 1) + ": " + items[k];
        return out;
    }

    private void insertAndRender(String s) {
        insert(s, true);
        render();
    }

    // ---------- MODE and SETUP ----------

    private void modeMenu() {
        menu("MODE", numbered("COMP", "CMPLX", "STAT", "BASE-N", "EQN", "MATRIX", "TABLE", "VECTOR"), (d, w) -> {
            setMode(w + 1);
            if (mode == STAT) statType();
            else if (mode == EQN) eqnMenu();
            else if (mode == MATRIX) pickMatrix(true);
            else if (mode == VECTOR) pickVector(true);
            render();
        });
    }

    private void setMode(int m) {
        mode = m;
        env.complex = m == CMPLX;
        if (m == BASEN) base = BaseN.DEC;
        if (m == STAT && env.stat == null) env.stat = new CalcStat();
        clearLine();
        last = null;
        history.clear();
    }

    private void setupMenu() {
        String[] items = {
                "MthIO" + on(mathIO), "LineIO" + on(!mathIO),
                "Deg" + on(env.angle == Calc.DEG), "Rad" + on(env.angle == Calc.RAD), "Gra" + on(env.angle == Calc.GRA),
                "Fix" + (fmt == Calc.FIX ? " " + fmtDigits + "  ◀︎" : ""), "Sci" + (fmt == Calc.SCI ? " " + fmtDigits + "  ◀︎" : ""),
                "Norm" + (fmt == Calc.NORM1 ? " 1  ◀︎" : fmt == Calc.NORM2 ? " 2  ◀︎" : ""),
                "ab/c" + on(mixedFrac), "d/c" + on(!mixedFrac),
                "CMPLX: " + (polar ? "r∠θ" : "a+bi"), "STAT: Frequency " + (statFreq ? "On" : "Off"),
                "Disp: " + (comma ? "Comma" : "Dot"), "CONT ◀︎▶︎"};
        new AlertDialog.Builder(this).setTitle("SETUP").setItems(items, (d, w) -> {
            switch (w) {
                case 0:
                case 1:
                    mathIO = w == 0;
                    break;
                case 2:
                case 3:
                case 4:
                    env.angle = w - 2;
                    break;
                case 5:
                case 6: {
                    boolean fix = w == 5;
                    menu(fix ? "Fix 0~9?" : "Sci 0~9?", new String[]{"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"}, (d2, n) -> {
                        fmt = fix ? Calc.FIX : Calc.SCI;
                        fmtDigits = n;
                        savePrefs();
                        if (justEvaluated) showResult();
                        render();
                    });
                    return;
                }
                case 7:
                    menu("Norm 1~2?", new String[]{"1", "2"}, (d2, n) -> {
                        fmt = n == 0 ? Calc.NORM1 : Calc.NORM2;
                        savePrefs();
                        if (justEvaluated) showResult();
                        render();
                    });
                    return;
                case 8:
                case 9:
                    mixedFrac = w == 8;
                    break;
                case 10:
                    menu("CMPLX", numbered("a+bi", "r∠θ"), (d2, n) -> {
                        polar = n == 1;
                        savePrefs();
                    });
                    return;
                case 11:
                    menu("Frequency?", numbered("On", "Off"), (d2, n) -> {
                        statFreq = n == 0;
                        savePrefs();
                    });
                    return;
                case 12:
                    menu("Disp", numbered("Dot", "Comma"), (d2, n) -> {
                        comma = n == 1;
                        savePrefs();
                        if (justEvaluated) showResult();
                        render();
                    });
                    return;
                case 13:
                    menu("CONT", new String[]{"◀︎ Light", "Normal", "Dark ▶︎"}, (d2, n) -> {
                        contrast = n;
                        savePrefs();
                        applyContrast();
                    });
                    return;
                default:
                    break;
            }
            savePrefs();
            if (justEvaluated) showResult();
            render();
        }).show();
    }

    private static String on(boolean b) {
        return b ? "  ◀︎" : "";
    }

    private void clrMenu() {
        menu("CLR", numbered("Setup", "Memory", "All"), (d, w) -> new AlertDialog.Builder(this)
                .setTitle(w == 0 ? "Reset Setup?" : w == 1 ? "Clear Memory?" : "Reset All?")
                .setPositiveButton("Yes [=]", (d2, x) -> {
                    if (w != 1) {
                        mathIO = true;
                        env.angle = Calc.DEG;
                        fmt = Calc.NORM1;
                        fmtDigits = 0;
                        mixedFrac = polar = statFreq = comma = false;
                        contrast = 1;
                        applyContrast();
                    }
                    if (w != 0) {
                        env.vars.clear();
                        env.ans = Val.num(0);
                        baseAns = 0;
                    }
                    if (w == 2) {
                        setMode(COMP);
                        java.util.Arrays.fill(env.mats, null);
                        java.util.Arrays.fill(env.vcts, null);
                        env.stat = null;
                    }
                    savePrefs();
                    clearLine();
                    render();
                })
                .setNegativeButton("Cancel [AC]", null).show());
    }

    private void drgMenu() {
        menu("DRG▶︎", new String[]{"1: °", "2: ʳ", "3: ᵍ"}, (d, w) -> insertAndRender(String.valueOf(w == 0 ? DEG_U : w == 1 ? RAD_U : GRA_U)));
    }

    private void constMenu() {
        String[] items = new String[CalcData.CONSTS.length];
        for (int k = 0; k < items.length; k++) {
            CalcData.Const c = CalcData.CONSTS[k];
            items[k] = String.format(java.util.Locale.ROOT, "%02d  %s  %s", k + 1, c.symbol, c.name);
        }
        menu("CONSTANT", items, (d, w) -> insertAndRender(String.valueOf((char) (CONST0 + w))));
    }

    private void convMenu() {
        String[] items = new String[CalcData.CONVS.length];
        for (int k = 0; k < items.length; k++) {
            items[k] = String.format(java.util.Locale.ROOT, "%02d  %s", k + 1, CalcData.CONVS[k].symbol);
        }
        menu("CONVERSION", items, (d, w) -> insertAndRender(String.valueOf((char) (CONV0 + w))));
    }

    // ---------- CMPLX and BASE-N ----------

    private void cmplxMenu() {
        menu("CMPLX", numbered("arg", "Conjg", "▶︎r∠θ", "▶︎a+bi"), (d, w) -> insertAndRender(String.valueOf(
                w == 0 ? ARG : w == 1 ? CONJ : w == 2 ? TO_POLAR : TO_RECT)));
    }

    private void baseMenu() {
        menu("BASE", new String[]{"1: and", "2: or", "3: xor", "4: xnor", "5: Not", "6: Neg", "▼ 1: d", "▼ 2: h", "▼ 3: b", "▼ 4: o"},
                (d, w) -> {
                    char[] c = {AND, OR, XOR, XNOR, NOT, NEG, PRE_D, PRE_H, PRE_B, PRE_O};
                    insertAndRender(String.valueOf(c[w]));
                });
    }

    private void setBase(String action) {
        base = action.equals("#hex") ? BaseN.HEX : action.equals("#bin") ? BaseN.BIN : action.equals("#oct") ? BaseN.OCT : BaseN.DEC;
        if (justEvaluated) {
            try {
                baseAns = BaseN.check(baseAns, base);
                resultView.set(BaseN.format(baseAns, base), -1);
            } catch (RuntimeException e) {
                showError(e);
            }
        }
    }

    // ---------- STAT ----------

    private void statType() {
        menu("STAT", numbered(CalcStat.TYPES), (d, w) -> {
            if (env.stat == null) env.stat = new CalcStat();
            boolean pairedBefore = env.stat.paired();
            env.stat.type = w;
            if (pairedBefore != env.stat.paired()) env.stat.rows.clear();
            statEditor();
            render();
        });
    }

    private void statMenu() {
        CalcStat st = env.stat;
        boolean paired = st.paired();
        String[] items = numbered("Type", "Data", "Sum", "Var", paired ? "Reg" : "Distr", "MinMax");
        menu("STAT", items, (d, w) -> {
            switch (w) {
                case 0:
                    statType();
                    break;
                case 1:
                    statEditor();
                    break;
                case 2:
                    pickStat("Sum", paired ? new int[]{7, 8, 9, 10, 11, 12, 13, 14} : new int[]{7, 8});
                    break;
                case 3:
                    pickStat("Var", paired ? new int[]{0, 1, 2, 3, 4, 5, 6} : new int[]{0, 1, 2, 3});
                    break;
                case 4:
                    if (paired) regMenu();
                    else menu("Distr", numbered("P(", "Q(", "R(", "▶︎t"), (d2, n) ->
                            insertAndRender(String.valueOf(n == 0 ? DIST_P : n == 1 ? DIST_Q : n == 2 ? DIST_R : TO_T)));
                    break;
                default:
                    pickStat("MinMax", paired ? new int[]{15, 16, 17, 18} : new int[]{15, 16});
                    break;
            }
        });
    }

    private void pickStat(String title, int[] which) {
        String[] items = new String[which.length];
        for (int k = 0; k < which.length; k++) items[k] = (k + 1) + ": " + STAT_NAMES[which[k]];
        menu(title, items, (d, w) -> insertAndRender(String.valueOf((char) (STAT0 + which[w]))));
    }

    private void regMenu() {
        if (env.stat.type == CalcStat.QUAD) {
            menu("Reg", numbered("A", "B", "C", "x̂₁", "x̂₂", "ŷ"), (d, w) -> insertAndRender(String.valueOf(
                    w < 3 ? (char) (STAT0 + 19 + w) : w == 3 ? XHAT1 : w == 4 ? XHAT2 : YHAT)));
        } else {
            menu("Reg", numbered("A", "B", "r", "x̂", "ŷ"), (d, w) -> insertAndRender(String.valueOf(
                    w == 0 ? (char) (STAT0 + 19) : w == 1 ? (char) (STAT0 + 20) : w == 2 ? (char) (STAT0 + 22) : w == 3 ? XHAT : YHAT)));
        }
    }

    /** The STAT data table: X (and Y), with FREQ when turned on in SETUP. */
    private void statEditor() {
        CalcStat st = env.stat;
        boolean paired = st.paired();
        LinearLayout box = form();
        List<EditText[]> rows = new ArrayList<>();
        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = gridRow();
        gridLabel(head, "");
        gridLabel(head, "X");
        if (paired) gridLabel(head, "Y");
        if (statFreq) gridLabel(head, "FREQ");
        table.addView(head);
        box.addView(table);
        Runnable addRow = () -> {
            LinearLayout line = gridRow();
            gridLabel(line, String.valueOf(rows.size() + 1));
            EditText[] f = new EditText[3];
            f[0] = gridField(line, "");
            if (paired) f[1] = gridField(line, "");
            if (statFreq) f[2] = gridField(line, "1");
            rows.add(f);
            table.addView(line);
        };
        for (double[] r : st.rows) {
            addRow.run();
            EditText[] f = rows.get(rows.size() - 1);
            f[0].setText(plain(r[0]));
            if (f[1] != null) f[1].setText(plain(r[1]));
            if (f[2] != null) f[2].setText(plain(r[2]));
        }
        addRow.run();
        Button more = new Button(this);
        more.setText(R.string.calc_add_row);
        more.setOnClickListener(v -> addRow.run());
        box.addView(more);
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("STAT  " + CalcStat.TYPES[st.type]).setView(scroll(box))
                .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            List<double[]> data = new ArrayList<>();
            for (EditText[] f : rows) {
                if (f[0].getText().toString().trim().isEmpty()) continue; // empty rows are left out
                Double xv = readNumber(f[0]);
                Double yv = f[1] == null ? Double.valueOf(0) : readNumber(f[1]);
                Double fv = f[2] == null ? Double.valueOf(1) : readNumber(f[2]);
                if (xv == null || yv == null || fv == null) return;
                if (fv < 0 || fv != Math.floor(fv)) {
                    f[2].setError("Math ERROR");
                    return;
                }
                data.add(new double[]{xv, yv, fv});
            }
            st.rows.clear();
            st.rows.addAll(data);
            dlg.dismiss();
            clearLine();
            render();
        }));
        dlg.show();
    }

    private LinearLayout gridRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        return r;
    }

    private void gridLabel(LinearLayout row, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = s.isEmpty() || Character.isDigit(s.charAt(0))
                ? new LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(t, lp);
    }

    private EditText gridField(LinearLayout row, String value) {
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(value);
        e.setSelectAllOnFocus(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.END);
        row.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return e;
    }

    private static String plain(double v) {
        return Calc.format(v, Calc.NORM2, 0, true).replace('−', '-').replace("×10^", "E");
    }

    // ---------- MATRIX and VECTOR ----------

    private void matrixMenu() {
        menu("MATRIX", numbered("Dim", "Data", "MatA", "MatB", "MatC", "MatAns", "det", "Trn"), (d, w) -> {
            if (w == 0) pickMatrix(true);
            else if (w == 1) pickMatrix(false);
            else if (w <= 5) insertAndRender(String.valueOf((char) (MAT_A + w - 2)));
            else insertAndRender(String.valueOf(w == 6 ? DET : TRN));
        });
    }

    private void pickMatrix(boolean dim) {
        menu("Matrix?", numbered("MatA", "MatB", "MatC"), (d, w) -> {
            Val m = env.mats[w];
            String name = "Mat" + (char) ('A' + w);
            if (dim || m == null) {
                String[] sizes = {"3×3", "3×2", "3×1", "2×3", "2×2", "2×1", "1×3", "1×2", "1×1"};
                menu(name + " (m×n)", numbered(sizes), (d2, s) -> {
                    int r = sizes[s].charAt(0) - '0', c = sizes[s].charAt(2) - '0';
                    gridEditor(name, new double[r][c], vals -> {
                        env.mats[w] = Val.mat(vals);
                        render();
                    });
                });
            } else {
                gridEditor(name, m.m, vals -> {
                    env.mats[w] = Val.mat(vals);
                    render();
                });
            }
        });
    }

    private void vectorMenu() {
        menu("VECTOR", numbered("Dim", "Data", "VctA", "VctB", "VctC", "VctAns", "Dot"), (d, w) -> {
            if (w == 0) pickVector(true);
            else if (w == 1) pickVector(false);
            else if (w <= 5) insertAndRender(String.valueOf((char) (VCT_A + w - 2)));
            else insertAndRender(String.valueOf(DOT));
        });
    }

    private void pickVector(boolean dim) {
        menu("Vector?", numbered("VctA", "VctB", "VctC"), (d, w) -> {
            Val v = env.vcts[w];
            String name = "Vct" + (char) ('A' + w);
            if (dim || v == null) {
                menu(name + " (m)", numbered("3", "2"), (d2, s) -> gridEditor(name, new double[1][s == 0 ? 3 : 2], vals -> {
                    env.vcts[w] = Val.vec(vals[0]);
                    render();
                }));
            } else {
                gridEditor(name, new double[][]{v.v}, vals -> {
                    env.vcts[w] = Val.vec(vals[0]);
                    render();
                });
            }
        });
    }

    private interface GridDone {
        void run(double[][] values);
    }

    private void gridEditor(String title, double[][] init, GridDone then) {
        int rows = init.length, cols = init[0].length;
        LinearLayout box = form();
        EditText[][] f = new EditText[rows][cols];
        for (int r = 0; r < rows; r++) {
            LinearLayout line = gridRow();
            for (int c = 0; c < cols; c++) f[r][c] = gridField(line, plain(init[r][c]));
            box.addView(line);
        }
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(title).setView(scroll(box))
                .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            double[][] vals = new double[rows][cols];
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    Double d = readNumber(f[r][c]);
                    if (d == null) return;
                    vals[r][c] = d;
                }
            }
            dlg.dismiss();
            then.run(vals);
        }));
        dlg.show();
    }

    // ---------- EQN ----------

    private void eqnMenu() {
        menu("EQN", numbered("anX+bnY=cn", "anX+bnY+cnZ=dn", "aX²+bX+c=0", "aX³+bX²+cX+d=0"), (d, w) -> {
            switch (w) {
                case 0:
                    askCoefficients(new String[]{"a", "b", "c"}, 2,
                            v -> showLinear(Solver.linear(new double[][]{{v[0], v[1], v[2]}, {v[3], v[4], v[5]}}), "XY"));
                    break;
                case 1:
                    askCoefficients(new String[]{"a", "b", "c", "d"}, 3,
                            v -> showLinear(Solver.linear(new double[][]{{v[0], v[1], v[2], v[3]},
                                    {v[4], v[5], v[6], v[7]}, {v[8], v[9], v[10], v[11]}}), "XYZ"));
                    break;
                case 2:
                    askCoefficients(new String[]{"a", "b", "c"}, 1, v -> showRoots(Solver.polyRoots(v)));
                    break;
                default:
                    askCoefficients(new String[]{"a", "b", "c", "d"}, 1, v -> showRoots(Solver.polyRoots(v)));
                    break;
            }
        });
    }

    private interface Coeffs {
        void solve(double[] v);
    }

    /** The coefficient table, one row per equation; each box accepts an expression such as 1/2 or -3. */
    private void askCoefficients(String[] cols, int rows, Coeffs then) {
        LinearLayout box = form();
        TextView hint = new TextView(this);
        hint.setText(rows == 1 ? getString(R.string.calc_coef_hint_poly) : getString(R.string.calc_coef_hint_lin));
        box.addView(hint);
        LinearLayout head = gridRow();
        for (String c : cols) gridLabel(head, c);
        box.addView(head);
        EditText[] fields = new EditText[cols.length * rows];
        for (int r = 0; r < rows; r++) {
            LinearLayout line = gridRow();
            for (int c = 0; c < cols.length; c++) fields[r * cols.length + c] = gridField(line, "");
            box.addView(line);
        }
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("EQN").setView(scroll(box))
                .setPositiveButton("=", null).setNegativeButton(android.R.string.cancel, null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double[] vals = new double[fields.length];
            for (int k = 0; k < fields.length; k++) {
                Double d = readNumber(fields[k]);
                if (d == null) return;
                vals[k] = d;
            }
            dlg.dismiss();
            try {
                then.solve(vals);
            } catch (RuntimeException e) {
                showError(e);
            }
            render();
        }));
        dlg.show();
    }

    private void showRoots(List<double[]> roots) {
        List<String> lines = new ArrayList<>();
        for (int k = 0; k < roots.size(); k++) {
            lines.add("X" + (char) ('₁' + k) + "=" + Solver.niceComplex(roots.get(k)));
        }
        if (!roots.isEmpty() && roots.get(0)[1] == 0) env.ans = Val.num(roots.get(0)[0]);
        showLines(lines);
    }

    private void showLinear(double[] x, String names) {
        if (x == null) {
            expr.setLength(0);
            cursor = 0;
            resultView.set(getString(R.string.calc_no_single), -1);
            return;
        }
        List<String> lines = new ArrayList<>();
        for (int k = 0; k < x.length; k++) lines.add(names.charAt(k) + "=" + Solver.nice(x[k]));
        env.ans = Val.num(x[0]);
        showLines(lines);
    }

    private void showLines(List<String> lines) {
        expr.setLength(0);
        cursor = 0;
        justEvaluated = true;
        eqnLines = lines;
        eqnIdx = 0;
        resultView.set(commas(lines.get(0)), -1);
    }

    // ---------- TABLE ----------

    private void tableRange() {
        LinearLayout box = form();
        EditText start = field(box, "Start?", "1");
        EditText end = field(box, "End?", "5");
        EditText step = field(box, "Step?", "1");
        String f = expr.toString();
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("TABLE  f(X)").setView(box)
                .setPositiveButton("=", null).setNegativeButton(android.R.string.cancel, null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            Double a = readNumber(start), z = readNumber(end), s = readNumber(step);
            if (a == null || z == null || s == null) return;
            if (s == 0 || (z - a) / s < 0 || (z - a) / s > 29) {
                step.setError("Range ERROR");
                return;
            }
            dlg.dismiss();
            showTable(f, a, z, s);
        }));
        dlg.show();
    }

    private void showTable(String f, double a, double z, double s) {
        String lin;
        try {
            lin = MathText.linear(f);
        } catch (RuntimeException e) {
            showError(e);
            return;
        }
        LinearLayout box = form();
        LinearLayout head = gridRow();
        gridLabel(head, "");
        gridLabel(head, "X");
        gridLabel(head, "f(X)");
        box.addView(head);
        int n = (int) Math.floor((z - a) / s + 1e-9);
        for (int k = 0; k <= n; k++) {
            double x = a + k * s;
            String y;
            try {
                y = Calc.format(Calc.withVar(lin, env, 'X', x), fmt, fmtDigits, true);
            } catch (RuntimeException e) {
                y = "ERROR";
            }
            LinearLayout line = gridRow();
            gridLabel(line, String.valueOf(k + 1));
            cellText(line, commas(Calc.format(x, Calc.NORM1, 0, true)));
            cellText(line, commas(y));
            box.addView(line);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(box);
        new AlertDialog.Builder(this).setTitle("TABLE").setView(scroll(hs)).setPositiveButton(android.R.string.ok, null).show();
    }

    private void cellText(LinearLayout row, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(Typeface.MONOSPACE);
        t.setGravity(Gravity.END);
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        row.addView(t, new LinearLayout.LayoutParams(dp(130), ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ---------- Rendering ----------

    private void render() {
        StringBuilder top = new StringBuilder();
        top.append(shift ? "S " : "  ").append(alpha ? "A " : "  ");
        Val m = env.vars.get('M');
        top.append(m != null && m.isNum() && (m.re != 0 || m.im != 0) ? "M " : "  ");
        top.append(stoArmed ? "STO " : rclArmed ? "RCL " : "");
        top.append(hyp ? "hyp " : "");
        if (mode == CMPLX) top.append("CMPLX ");
        else if (mode == STAT) top.append("STAT ");
        else if (mode == MATRIX) top.append("MAT ");
        else if (mode == VECTOR) top.append("VCT ");
        else if (mode == BASEN) top.append(base == BaseN.HEX ? "Hex " : base == BaseN.BIN ? "Bin " : base == BaseN.OCT ? "Oct " : "Dec ");
        else if (mode == EQN) top.append("EQN ");
        else if (mode == TABLE) top.append("TABLE ");
        if (mode != BASEN) top.append(env.angle == Calc.DEG ? "D " : env.angle == Calc.RAD ? "R " : "G ");
        if (fmt == Calc.FIX) top.append("FIX ");
        else if (fmt == Calc.SCI) top.append("SCI ");
        if (mathIO && mode != BASEN) top.append("Math");
        if (eqnLines != null && justEvaluated) {
            if (eqnIdx < eqnLines.size() - 1) top.append(" ▼");
            if (eqnIdx > 0) top.append(" ▲");
        }
        modeView.setText(top.toString());

        String shown = expr.toString();
        int at = justEvaluated ? -1 : cursor;
        if (justEvaluated && eqnLines == null && !history.isEmpty()) shown = history.get(history.size() - 1);
        if (mode == TABLE) {
            shown = "f(X)=" + shown;
            if (at >= 0) at += 5;
        }
        inputView.set(commas(shown), at);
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
                shift = alpha = false;
                if (dir == 1) moveCursor(1);
                else if (dir == 3) moveCursor(-1);
                else upDown(dir == 0 ? -1 : 1);
                render();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                pressed = -1;
                invalidate();
            }
            return true;
        }
    }
}
