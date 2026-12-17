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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Scientific calculator laid out like the fx-350ES PLUS most students already know:
 * SHIFT (gold labels) / ALPHA (red labels), a 4-way cursor pad, MODE / SETUP, green DEL and AC,
 * and every key where it is on the real calculator. It always opens as a floating window.
 */
public class CalculatorActivity extends Activity {

    private static final int GOLD = 0xFFE3B341;
    private static final int RED = 0xFFF06478;

    private final StringBuilder expr = new StringBuilder();
    private int cursor = 0;
    private double ans = 0;
    private boolean degrees = true;
    private boolean shift = false, alpha = false, hyp = false;
    private boolean justEvaluated = false;
    private boolean mathFormat = true; // SETUP MthIO: show exact fractions
    private boolean showFraction = false, showMixed = false, eng = false;
    private final Map<Character, Double> vars = new HashMap<>();
    private final List<String> history = new ArrayList<>();
    private int historyPos = -1;

    /** Where the calculator window is on screen (null when closed), so on-screen translation can skip it. */
    static volatile android.graphics.Rect shownBounds;

    private TextView exprView, resultView, modeView;
    private FractionView fractionView;
    private SharedPreferences prefs;

    /** Always a floating window, whatever the user chose for opening the AI apps. */
    static void open(Context c) {
        Intent i = new Intent(c, CalculatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.round(Math.min(dm.widthPixels * 0.92f, 380 * dm.density));
        int h = Math.round(Math.min(dm.heightPixels * 0.94f, 780 * dm.density));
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

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("calc", MODE_PRIVATE);
        ans = Double.longBitsToDouble(prefs.getLong("ans", 0));
        degrees = prefs.getBoolean("deg", true);
        mathFormat = prefs.getBoolean("math", true);
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            if (prefs.contains("var_" + v)) vars.put(v, Double.longBitsToDouble(prefs.getLong("var_" + v, 0)));
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF1B1B1D);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        root.addView(buildLcd(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buildControlArea(), rowLp(2.3f, 6));

        // Each key: {label, SHIFT label (gold), ALPHA label (red), action, SHIFT action, ALPHA action}
        String[][][] fnRows = {
                {{"⅟", "■⅟", "", "⁄", "⌟", ""}, {"√■", "∛■", "", "√(", "∛(", ""}, {"x²", "", "", "²", "", ""},
                        {"x▴", "▴√□", "", "^(", "ˣ√(", ""}, {"log", "10▴", "", "log(", "10^(", ""},
                        {"ln", "e▴", "", "ln(", "e^(", ""}},
                {{"(−)", "", "A", "−", "", "A"}, {"°′″", "FACT", "B", "°", "#fact", "B"}, {"hyp", "", "C", "#hyp", "", "C"},
                        {"sin", "sin⁻¹", "D", "sin(", "asin(", "D"}, {"cos", "cos⁻¹", "E", "cos(", "acos(", "E"},
                        {"tan", "tan⁻¹", "F", "tan(", "atan(", "F"}},
                {{"RCL", "STO", "", "#rcl", "#sto", ""}, {"ENG", "←", "", "#eng", "#eng", ""}, {"(", "%", "", "(", "%", ""},
                        {")", ",", "X", ")", ",", "X"}, {"S⇔D", "a b/c⇔d/c", "Y", "#sd", "#mixed", "Y"},
                        {"M+", "M−", "M", "#mplus", "#mminus", "M"}},
        };
        for (String[][] row : fnRows) root.addView(row(row, false), rowLp(1f, 4));

        String[][][] numRows = {
                {{"7", "", "", "7", "", ""}, {"8", "", "", "8", "", ""}, {"9", "CLR", "", "9", "#clr", ""},
                        {"DEL", "INS", "", "#del", "#ins", ""}, {"AC", "OFF", "", "#ac", "#off", ""}},
                {{"4", "", "", "4", "", ""}, {"5", "", "", "5", "", ""}, {"6", "", "", "6", "", ""},
                        {"×", "nPr", "", "×", "ℙ", ""}, {"÷", "nCr", "", "÷", "ℂ", ""}},
                {{"1", "STAT", "", "1", "#stat", ""}, {"2", "", "", "2", "", ""}, {"3", "", "", "3", "", ""},
                        {"+", "Pol", "", "+", "Pol(", ""}, {"−", "Rec", "", "−", "Rec(", ""}},
                {{"0", "Rnd", "", "0", "#rnd", ""}, {"•", "Ran#", "RanInt", ".", "Ran#", "RanInt("},
                        {"×10ˣ", "π", "e", "ᴇ", "π", "e"}, {"Ans", "DRG▶", "", "Ans", "#drg", ""}, {"=", "", "", "#eq", "", ""}},
        };
        View gap = new View(this);
        root.addView(gap, new LinearLayout.LayoutParams(1, dp(6)));
        for (String[][] row : numRows) root.addView(row(row, true), rowLp(1.3f, 5));

        setContentView(root);
        showResultText("0");
        render();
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

    private View buildLcd() {
        LinearLayout lcd = new LinearLayout(this);
        lcd.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFC9D2C1);
        bg.setCornerRadius(dp(5));
        bg.setStroke(dp(4), 0xFF3A3A3D);
        lcd.setBackground(bg);
        lcd.setPadding(dp(12), dp(6), dp(12), dp(8));

        modeView = new TextView(this);
        modeView.setTextColor(0xFF20231F);
        modeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        modeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        lcd.addView(modeView);

        exprView = new TextView(this);
        exprView.setTextColor(0xFF1A1C19);
        exprView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        exprView.setMaxLines(2);
        exprView.setTextDirection(View.TEXT_DIRECTION_LTR);
        exprView.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        exprView.setTypeface(Typeface.MONOSPACE);
        lcd.addView(exprView);

        FrameLayout resultBox = new FrameLayout(this);
        resultBox.setMinimumHeight(dp(64));
        resultView = new TextView(this);
        resultView.setTextColor(0xFF1A1C19);
        resultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        resultView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        resultView.setGravity(Gravity.END);
        resultView.setTextDirection(View.TEXT_DIRECTION_LTR);
        resultView.setMaxLines(4);
        resultBox.addView(resultView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fractionView = new FractionView(this);
        fractionView.setVisibility(View.GONE);
        resultBox.addView(fractionView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        lcd.addView(resultBox);
        return lcd;
    }

    // ---------- Top area: SHIFT ALPHA | cursor pad | MODE ON, then Abs x³ / x⁻¹ log□ ----------

    private View buildControlArea() {
        LinearLayout area = new LinearLayout(this);
        area.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(row(new String[][]{{"SHIFT", "", "", "#shift", "", ""}, {"ALPHA", "", "", "#alpha", "", ""}}, false, true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f));
        left.addView(row(new String[][]{{"Abs", "", "", "Abs(", "", ""}, {"x³", "", "", "³", "", ""}}, false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.addView(row(new String[][]{{"MODE", "", "", "#mode", "#setup", ""}, {"ON", "", "", "#ac", "", ""}}, false, true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.1f));
        right.addView(row(new String[][]{{"x⁻¹", "x!", "", "⁻¹", "!", ""}, {"log▿□", "", "", "log(", "", ""}}, false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        area.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        padLp.setMarginStart(dp(2));
        padLp.setMarginEnd(dp(2));
        area.addView(new CursorPad(this), padLp);
        area.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return area;
    }

    private LinearLayout row(String[][] keys, boolean numberRow) {
        return row(keys, numberRow, false);
    }

    private LinearLayout row(String[][] keys, boolean numberRow, boolean round) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (String[] k : keys) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMarginStart(dp(3));
            lp.setMarginEnd(dp(3));
            r.addView(keyCell(k, numberRow, round), lp);
        }
        return r;
    }

    /** A key with its SHIFT label (gold, left) and ALPHA label (red, right) printed above it, as on the real one. */
    private View keyCell(String[] k, boolean numberRow, boolean round) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.HORIZONTAL);
        TextView sl = small(k[1], GOLD);
        TextView al = small(k[2], RED);
        if (round) {
            // The round keys have their names printed on the body above them.
            sl.setText(k[0]);
            sl.setTextColor(k[0].equals("SHIFT") ? GOLD : k[0].equals("ALPHA") ? RED : 0xFFE0E0E0);
            sl.setGravity(Gravity.CENTER | Gravity.BOTTOM);
            sl.setMinLines(2);
            if (k[0].equals("MODE")) {
                // SETUP (gold, the SHIFT function) and MODE, on two short lines so neither is cut off.
                android.text.SpannableString ss = new android.text.SpannableString("SETUP\nMODE");
                ss.setSpan(new android.text.style.ForegroundColorSpan(GOLD), 0, 5, 0);
                sl.setSingleLine(false);
                sl.setMaxLines(2);
                sl.setText(ss);
            }
        } else {
            sl.setGravity(Gravity.START);
        }
        labels.addView(sl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!round) labels.addView(al, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.addView(labels);

        TextView key = new TextView(this);
        key.setGravity(Gravity.CENTER);
        key.setText(round ? "" : glyphs(k[0]));
        key.setTextColor(Color.WHITE);
        key.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        key.setTextSize(TypedValue.COMPLEX_UNIT_SP, numberRow ? (k[0].length() > 3 ? 15 : 21) : (k[0].length() > 4 ? 11 : 15));
        key.setIncludeFontPadding(false);
        GradientDrawable bg = new GradientDrawable();
        boolean green = k[0].equals("DEL") || k[0].equals("AC");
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
        key.setContentDescription(k[0]);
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
     * Key labels draw the input slots as the real keys do, instead of with font characters that show as odd boxes:
     * ■ a filled slot, □ an empty slot, ▴ a small raised slot (x▴ = x to the power), ▿ a small lowered slot
     * (log▿□ = log with a base), ⅟ a fraction (a slot over a bar over a slot).
     */
    static CharSequence glyphs(String label) {
        android.text.SpannableString ss = null;
        for (int i = 0; i < label.length(); i++) {
            int kind = "■□▴▿⅟".indexOf(label.charAt(i));
            if (kind < 0) continue;
            if (ss == null) ss = new android.text.SpannableString(label);
            ss.setSpan(new SlotSpan(kind), i, i + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ss != null ? ss : label;
    }

    /** Draws one input slot of a key label, sized from the label's text. */
    private static final class SlotSpan extends android.text.style.ReplacementSpan {
        static final int FILLED = 0, EMPTY = 1, RAISED = 2, LOWERED = 3, FRACTION = 4;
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
                    return Math.round(ts * 0.42f);
                case FRACTION:
                    return Math.round(ts * 0.62f);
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
            float mid = y - ts * 0.36f; // the middle of a lowercase letter
            switch (kind) {
                case FILLED:
                    square(c, p, x + ts * 0.31f, mid, ts * 0.46f, true);
                    break;
                case EMPTY:
                    square(c, p, x + ts * 0.31f, mid, ts * 0.46f, false);
                    break;
                case RAISED:
                    square(c, p, x + ts * 0.21f, y - ts * 0.78f, ts * 0.32f, true);
                    break;
                case LOWERED:
                    square(c, p, x + ts * 0.21f, y + ts * 0.02f, ts * 0.32f, true);
                    break;
                case FRACTION: {
                    float cx = x + ts * 0.31f, side = ts * 0.30f;
                    square(c, p, cx, mid - ts * 0.30f, side, true);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(cx - ts * 0.26f, mid - ts * 0.035f, cx + ts * 0.26f, mid + ts * 0.035f, p);
                    square(c, p, cx, mid + ts * 0.30f, side, false);
                    break;
                }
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

    // ---------- Keys ----------

    private void press(String[] k) {
        String action = shift && !k[4].isEmpty() ? k[4] : alpha && !k[5].isEmpty() ? k[5] : k[3];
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
        shift = false;
        alpha = false;
        switch (action) {
            case "#hyp":
                hyp = !hyp;
                break;
            case "#drg":
                degrees = !degrees;
                prefs.edit().putBoolean("deg", degrees).apply();
                break;
            case "#ac":
                expr.setLength(0);
                cursor = 0;
                hyp = false;
                justEvaluated = false;
                historyPos = -1;
                showResultText("0");
                break;
            case "#off":
                finish();
                return;
            case "#del":
                if (justEvaluated) {
                    justEvaluated = false;
                    cursor = expr.length();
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
            case "#sd":
                if (justEvaluated) {
                    showFraction = !showFraction;
                    showMixed = false;
                    eng = false;
                    showValue(ans);
                }
                break;
            case "#mixed":
                if (justEvaluated) {
                    showMixed = !showMixed;
                    showFraction = true;
                    eng = false;
                    showValue(ans);
                }
                break;
            case "#eng":
                if (justEvaluated) {
                    eng = !eng;
                    showValue(ans);
                }
                break;
            case "#rcl":
                pickVariable(false);
                break;
            case "#sto":
                pickVariable(true);
                break;
            case "#mplus":
            case "#mminus":
                memoryAdd(action.equals("#mplus") ? 1 : -1);
                break;
            case "#mode":
                showModeMenu();
                break;
            case "#setup":
                showSetup();
                break;
            case "#clr":
                clearMemory();
                break;
            case "#stat":
                Toast.makeText(this, R.string.calc_stat, Toast.LENGTH_SHORT).show();
                break;
            case "#rnd":
                if (justEvaluated && !Double.isNaN(ans) && !Double.isInfinite(ans)) {
                    ans = new BigDecimal(ans).round(new MathContext(10)).doubleValue();
                    saveAns();
                    showValue(ans);
                }
                break;
            case "#fact": {
                String f = Calc.factor(justEvaluated ? ans : safeEval());
                showResultText(f == null ? "Math ERROR" : f);
                break;
            }
            default:
                insert(applyHyp(action));
                break;
        }
        render();
    }

    private double safeEval() {
        try {
            return Calc.evaluate(expr.toString(), degrees, ans, vars).value;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    /** With hyp on, sin/cos/tan become sinh/cosh/tanh (and their inverses). */
    private String applyHyp(String action) {
        if (!hyp) return action;
        String[] trig = {"asin(", "acos(", "atan(", "sin(", "cos(", "tan("};
        for (String t : trig) {
            if (action.equals(t)) {
                hyp = false;
                return t.replace("(", "h(");
            }
        }
        return action;
    }

    private void insert(String text) {
        if (justEvaluated) {
            // Like the real calculator: an operator continues from Ans, anything else starts a new line.
            expr.setLength(0);
            cursor = 0;
            String[] ops = {"×", "÷", "+", "−", "^(", "²", "³", "⁻¹", "!", "ℂ", "ℙ", "⁄", "%", "ˣ√("};
            for (String op : ops) {
                if (text.startsWith(op)) {
                    expr.append("Ans");
                    cursor = 3;
                    break;
                }
            }
            justEvaluated = false;
        }
        expr.insert(cursor, text);
        cursor += text.length();
        historyPos = -1;
    }

    private static final String[] TOKENS = {"asinh(", "acosh(", "atanh(", "sinh(", "cosh(", "tanh(", "asin(", "acos(",
            "atan(", "sin(", "cos(", "tan(", "ln(", "log(", "e^(", "10^(", "ˣ√(", "√(", "∛(", "^(", "Ans", "⁻¹",
            "Abs(", "Pol(", "Rec(", "∫(", "d/dx(", "Σ(", "RanInt(", "Ran#"};

    /** Length of the token that ends at position p, so DEL and ◀ treat "sin(" as one key. */
    private int tokenBefore(int p) {
        String cur = expr.substring(0, p);
        for (String t : TOKENS) if (cur.endsWith(t)) return t.length();
        return p > 0 ? 1 : 0;
    }

    private int tokenAfter(int p) {
        String cur = expr.substring(p);
        for (String t : TOKENS) if (cur.startsWith(t)) return t.length();
        return p < expr.length() ? 1 : 0;
    }

    private void deleteBeforeCursor() {
        int n = tokenBefore(cursor);
        if (n == 0) return;
        expr.delete(cursor - n, cursor);
        cursor -= n;
    }

    private void moveCursor(int dir) {
        if (justEvaluated) {
            // As on the real calculator: an arrow after = brings the calculation back for editing.
            justEvaluated = false;
            if (expr.length() == 0 && !history.isEmpty()) expr.append(history.get(history.size() - 1));
            cursor = dir < 0 ? expr.length() : 0;
        } else if (dir < 0) {
            cursor = cursor == 0 ? expr.length() : cursor - tokenBefore(cursor);
        } else {
            cursor = cursor == expr.length() ? 0 : cursor + tokenAfter(cursor);
        }
        render();
    }

    /** ▲ / ▼ go through earlier calculations. */
    private void browseHistory(int dir) {
        if (history.isEmpty()) return;
        if (historyPos == -1) historyPos = history.size();
        historyPos = Math.max(0, Math.min(history.size() - 1, historyPos + dir));
        expr.setLength(0);
        expr.append(history.get(historyPos));
        cursor = expr.length();
        justEvaluated = false;
        render();
    }

    private void evaluate() {
        if (expr.length() == 0) return;
        try {
            Calc.Result r = Calc.evaluate(expr.toString(), degrees, ans, vars);
            ans = r.value;
            saveAns();
            saveVars();
            if (history.isEmpty() || !history.get(history.size() - 1).contentEquals(expr)) history.add(expr.toString());
            if (history.size() > 30) history.remove(0);
            historyPos = -1;
            justEvaluated = true;
            eng = false;
            showMixed = false;
            showFraction = mathFormat;
            if (r.note != null) showResultText(r.note);
            else showValue(ans);
        } catch (RuntimeException e) {
            String msg = e.getMessage();
            showResultText(msg != null && msg.endsWith("ERROR") ? msg : "Syntax ERROR");
        }
    }

    private void showValue(double v) {
        if (eng) {
            showResultText(Calc.formatEng(v));
            return;
        }
        long[] f = showFraction ? Calc.toFraction(v) : null;
        if (f != null && f[1] != 1) {
            long whole = 0, num = f[0];
            if (showMixed && Math.abs(num) > f[1]) {
                whole = num / f[1];
                num = Math.abs(num % f[1]);
            }
            fractionView.set(whole, num, f[1]);
            fractionView.setVisibility(View.VISIBLE);
            resultView.setVisibility(View.INVISIBLE);
        } else {
            showResultText(Calc.format(v));
        }
    }

    private void showResultText(String t) {
        fractionView.setVisibility(View.GONE);
        resultView.setVisibility(View.VISIBLE);
        resultView.setText(t);
    }

    private void saveAns() {
        prefs.edit().putLong("ans", Double.doubleToLongBits(ans)).apply();
    }

    // ---------- Variables, memory, setup ----------

    private void pickVariable(boolean store) {
        String[] items = new String[Calc.VAR_NAMES.length()];
        for (int k = 0; k < items.length; k++) {
            char v = Calc.VAR_NAMES.charAt(k);
            Double val = vars.get(v);
            items[k] = v + " = " + Calc.format(val == null ? 0 : val);
        }
        new AlertDialog.Builder(this)
                .setTitle(store ? getString(R.string.calc_store_title) : getString(R.string.calc_var_title))
                .setItems(items, (d, which) -> {
                    char v = Calc.VAR_NAMES.charAt(which);
                    if (store) {
                        vars.put(v, ans);
                        saveVars();
                        showResultText("Ans → " + v);
                    } else {
                        insert(String.valueOf(v));
                    }
                    render();
                })
                .show();
    }

    private void memoryAdd(int sign) {
        if (!justEvaluated && expr.length() > 0) evaluate();
        Double m = vars.get('M');
        vars.put('M', (m == null ? 0 : m) + sign * ans);
        saveVars();
    }

    private void saveVars() {
        SharedPreferences.Editor e = prefs.edit();
        for (Map.Entry<Character, Double> en : vars.entrySet()) {
            e.putLong("var_" + en.getKey(), Double.doubleToLongBits(en.getValue()));
        }
        e.apply();
    }

    private void clearMemory() {
        new AlertDialog.Builder(this)
                .setTitle("CLR")
                .setItems(new String[]{getString(R.string.calc_clr_memory), getString(R.string.calc_clr_all)}, (d, which) -> {
                    SharedPreferences.Editor e = prefs.edit();
                    for (char v : Calc.VAR_NAMES.toCharArray()) e.remove("var_" + v);
                    vars.clear();
                    if (which == 1) {
                        ans = 0;
                        history.clear();
                        e.putLong("ans", Double.doubleToLongBits(0));
                    }
                    e.apply();
                    expr.setLength(0);
                    cursor = 0;
                    justEvaluated = false;
                    showResultText("0");
                    render();
                })
                .show();
    }

    /** SHIFT MODE (SETUP): angle unit and answer format, like the real menu. */
    private void showSetup() {
        String[] items = {"1: MthIO  —  " + getString(R.string.calc_setup_math), "2: LineIO  —  " + getString(R.string.calc_setup_line),
                "3: Deg", "4: Rad"};
        new AlertDialog.Builder(this)
                .setTitle("SETUP")
                .setItems(items, (d, which) -> {
                    if (which <= 1) {
                        mathFormat = which == 0;
                        prefs.edit().putBoolean("math", mathFormat).apply();
                    } else {
                        degrees = which == 2;
                        prefs.edit().putBoolean("deg", degrees).apply();
                    }
                    render();
                })
                .show();
    }

    // ---------- MODE: equations and calculus ----------

    private void showModeMenu() {
        String[] items = {"1: COMP  —  " + getString(R.string.calc_mode_comp), "2: ax² + bx + c = 0", "3: ax³ + bx² + cx + d = 0",
                "4: " + getString(R.string.calc_mode_lin2), "5: " + getString(R.string.calc_mode_lin3),
                "6: ∫dx  —  ∫(f(X), a, b)", "7: d/dx  —  d/dx(f(X), x)", "8: Σ  —  Σ(f(X), a, b)"};
        new AlertDialog.Builder(this)
                .setTitle("MODE")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 1:
                            askCoefficients(new String[]{"a", "b", "c"}, 1, v -> showRoots(Solver.polyRoots(v)));
                            break;
                        case 2:
                            askCoefficients(new String[]{"a", "b", "c", "d"}, 1, v -> showRoots(Solver.polyRoots(v)));
                            break;
                        case 3:
                            askCoefficients(new String[]{"a₁", "b₁", "c₁", "a₂", "b₂", "c₂"}, 2,
                                    v -> showLinear(Solver.linear(new double[][]{{v[0], v[1], v[2]}, {v[3], v[4], v[5]}}), "xy"));
                            break;
                        case 4:
                            askCoefficients(new String[]{"a₁", "b₁", "c₁", "d₁", "a₂", "b₂", "c₂", "d₂", "a₃", "b₃", "c₃", "d₃"}, 3,
                                    v -> showLinear(Solver.linear(new double[][]{{v[0], v[1], v[2], v[3]},
                                            {v[4], v[5], v[6], v[7]}, {v[8], v[9], v[10], v[11]}}), "xyz"));
                            break;
                        case 5:
                            insert("∫(");
                            render();
                            break;
                        case 6:
                            insert("d/dx(");
                            render();
                            break;
                        case 7:
                            insert("Σ(");
                            render();
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private interface Coeffs {
        void solve(double[] v);
    }

    /** A small form for the coefficients (each box accepts an expression such as 1/2 or √2). */
    private void askCoefficients(String[] names, int rows, Coeffs then) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        TextView hint = new TextView(this);
        hint.setText(rows == 1 ? getString(R.string.calc_coef_hint_poly) : getString(R.string.calc_coef_hint_lin));
        box.addView(hint);
        int perRow = names.length / rows;
        EditText[] fields = new EditText[names.length];
        for (int r = 0; r < rows; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (int c = 0; c < perRow; c++) {
                int idx = r * perRow + c;
                EditText e = new EditText(this);
                e.setHint(names[idx]);
                e.setSingleLine();
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                e.setTextDirection(View.TEXT_DIRECTION_LTR);
                fields[idx] = e;
                line.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            box.addView(line);
        }
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("EQN")
                .setView(box)
                .setPositiveButton(R.string.calc_solve, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double[] vals = new double[fields.length];
            for (int k = 0; k < fields.length; k++) {
                String t = fields[k].getText().toString().trim().replace('-', '−').replace('/', '⁄')
                        .replace('*', '×');
                try {
                    vals[k] = t.isEmpty() ? 0 : Calc.evaluate(t, degrees, ans, vars).value;
                } catch (RuntimeException e) {
                    fields[k].setError("Syntax ERROR");
                    return;
                }
            }
            try {
                then.solve(vals);
            } catch (RuntimeException e) {
                showResultText("Math ERROR");
            }
            dlg.dismiss();
        }));
        dlg.show();
    }

    private void showRoots(List<double[]> roots) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < roots.size(); k++) {
            if (k > 0) sb.append('\n');
            sb.append("x").append((char) ('₁' + k)).append(" = ").append(Solver.niceComplex(roots.get(k)));
        }
        if (!roots.isEmpty() && roots.get(0)[1] == 0) ans = roots.get(0)[0];
        expr.setLength(0);
        cursor = 0;
        justEvaluated = true;
        showResultText(sb.toString());
        render();
    }

    private void showLinear(double[] x, String names) {
        expr.setLength(0);
        cursor = 0;
        justEvaluated = true;
        if (x == null) {
            showResultText(getString(R.string.calc_no_single));
        } else {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < x.length; k++) {
                if (k > 0) sb.append('\n');
                sb.append(names.charAt(k)).append(" = ").append(Solver.nice(x[k]));
            }
            ans = x[0];
            showResultText(sb.toString());
        }
        render();
    }

    // ---------- Rendering ----------

    private void render() {
        StringBuilder top = new StringBuilder();
        top.append(shift ? "S " : "  ").append(alpha ? "A " : "  ").append(hyp ? "hyp " : "    ");
        Double m = vars.get('M');
        top.append(m != null && m != 0 ? "M  " : "   ");
        top.append(degrees ? "D" : "R").append(mathFormat ? "   Math▲" : "");
        modeView.setText(top.toString());
        if (justEvaluated) {
            exprView.setText(pretty(history.isEmpty() ? expr.toString() : history.get(history.size() - 1)));
        } else {
            // The blinking-cursor bar shows where the next key goes.
            exprView.setText(pretty(new StringBuilder(expr).insert(cursor, "▏").toString()));
        }
    }

    /** Shows functions the way the real calculator prints them (sin⁻¹ rather than asin). */
    private static String pretty(String e) {
        return e.replace("asinh(", "sinh⁻¹(").replace("acosh(", "cosh⁻¹(").replace("atanh(", "tanh⁻¹(")
                .replace("asin(", "sin⁻¹(").replace("acos(", "cos⁻¹(").replace("atan(", "tan⁻¹(")
                .replace("ᴇ", "×10^");
    }

    /** The round 4-way pad: ◀ ▶ move the cursor, ▲ ▼ recall earlier calculations. */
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
            float[][] centers = {{cx, cy - d}, {cx + d, cy}, {cx, cy + d}, {cx - d, cy}}; // up, right, down, left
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
                if (dir == 1) moveCursor(1);
                else if (dir == 3) moveCursor(-1);
                else browseHistory(dir == 0 ? -1 : 1);
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                pressed = -1;
                invalidate();
            }
            return true;
        }
    }

    /** Shows a fraction the way students write it: numerator over a line over the denominator. */
    private final class FractionView extends View {
        private long whole, num, den;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        FractionView(Context c) {
            super(c);
            paint.setColor(0xFF1A1C19);
            paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void set(long whole, long n, long d) {
            this.whole = whole;
            num = n;
            den = d;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float size = getHeight() * 0.36f;
            paint.setTextSize(size);
            String top = String.valueOf(Math.abs(num)), bottom = String.valueOf(den);
            float w = Math.max(paint.measureText(top), paint.measureText(bottom)) + size * 0.3f;
            float right = getWidth() - dp(2), cx = right - w / 2, mid = getHeight() / 2f;
            paint.setStrokeWidth(Math.max(2, size / 12));
            c.drawLine(right - w, mid, right, mid, paint);
            c.drawText(top, cx, mid - size * 0.25f, paint);
            c.drawText(bottom, cx, mid + size * 0.95f, paint);
            float leftEdge = right - w;
            if (whole != 0) {
                paint.setTextSize(size * 1.3f);
                String ws = String.valueOf(whole).replace('-', '−');
                float ww = paint.measureText(ws);
                c.drawText(ws, leftEdge - ww / 2 - size * 0.2f, mid + size * 0.45f, paint);
            } else if (num < 0) {
                c.drawText("−", leftEdge - size * 0.45f, mid + size * 0.35f, paint);
            }
        }
    }
}
