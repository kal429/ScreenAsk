package com.darkachli.screenask;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Casio fx-991 style scientific calculator in a floating window:
 * SHIFT functions, hyperbolic functions, fractions (S⇔D, shown stacked), ENG, variables (STO/RCL, M+),
 * log(a,b), Pol/Rec, ∫, d/dx, Σ, nCr/nPr, and an equation solver (MODE → EQN).
 */
public class CalculatorActivity extends Activity {

    private final StringBuilder expr = new StringBuilder();
    private double ans = 0;
    private boolean degrees = true;
    private boolean shift = false;
    private boolean hyp = false;
    private boolean justEvaluated = false;
    private boolean showFraction = false;
    private boolean eng = false;
    private final Map<Character, Double> vars = new HashMap<>();

    private TextView exprView, resultView, modeView;
    private FractionView fractionView;
    private final java.util.List<Button> shiftable = new java.util.ArrayList<>();
    private SharedPreferences prefs;

    /** Opens the calculator as a floating window (full screen where pop-ups are not supported). */
    static void open(Context c) {
        Intent i = new Intent(c, CalculatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.round(Math.min(dm.widthPixels * 0.92f, 400 * dm.density));
        int h = Math.round(Math.min(dm.heightPixels * 0.9f, 760 * dm.density));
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
        for (char v : Calc.VAR_NAMES.toCharArray()) {
            if (prefs.contains("var_" + v)) vars.put(v, Double.longBitsToDouble(prefs.getLong("var_" + v, 0)));
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF1B1D21);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        root.addView(buildLcd(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // {label, shifted label, insert/action, shifted insert/action, style}
        // style: 0 function (dark), 1 number (light), 2 DEL/AC (orange), 3 SHIFT (gold), 4 mode keys (grey-blue)
        String[][][] fn = {
                {{"SHIFT", "SHIFT", "#shift", "#shift", "3"}, {"VAR", "STO", "#var", "#sto", "4"},
                        {"MODE", "MODE", "#mode", "#mode", "4"}, {"DRG", "DRG", "#drg", "#drg", "4"},
                        {"S⇔D", "S⇔D", "#sd", "#sd", "4"}, {"ENG", "ENG", "#eng", "#eng", "4"}},
                {{"∫dx", "d/dx", "∫(", "d/dx(", "0"}, {"Σ", "Ran#", "Σ(", "Ran#", "0"},
                        {"x⁻¹", "x!", "⁻¹", "!", "0"}, {"logₐb", "Abs", "log(", "Abs(", "0"},
                        {"hyp", "hyp", "#hyp", "#hyp", "0"}, {",", ",", ",", ",", "0"}},
                {{"a⁄b", "a⁄b", "⁄", "⁄", "0"}, {"√", "∛", "√(", "∛(", "0"}, {"x²", "x³", "²", "³", "0"},
                        {"xʸ", "ʸ√x", "^(", "^(1÷", "0"}, {"log", "10ˣ", "log(", "10^(", "0"}, {"ln", "eˣ", "ln(", "e^(", "0"}},
                {{"(−)", "(−)", "−", "−", "0"}, {"M+", "M−", "#mplus", "#mminus", "0"},
                        {"sin", "sin⁻¹", "sin(", "asin(", "0"}, {"cos", "cos⁻¹", "cos(", "acos(", "0"},
                        {"tan", "tan⁻¹", "tan(", "atan(", "0"}, {"Pol", "Rec", "Pol(", "Rec(", "0"}},
                {{"nCr", "nPr", "ℂ", "ℙ", "0"}, {"π", "e", "π", "e", "0"}, {"(", "(", "(", "(", "0"},
                        {")", ")", ")", ")", "0"}, {"X", "Y", "X", "Y", "0"}, {"%", "%", "%", "%", "0"}},
        };
        String[][][] num = {
                {{"7", "7", "7", "7", "1"}, {"8", "8", "8", "8", "1"}, {"9", "9", "9", "9", "1"},
                        {"DEL", "DEL", "#del", "#del", "2"}, {"AC", "AC", "#ac", "#ac", "2"}},
                {{"4", "4", "4", "4", "1"}, {"5", "5", "5", "5", "1"}, {"6", "6", "6", "6", "1"},
                        {"×", "×", "×", "×", "1"}, {"÷", "÷", "÷", "÷", "1"}},
                {{"1", "1", "1", "1", "1"}, {"2", "2", "2", "2", "1"}, {"3", "3", "3", "3", "1"},
                        {"+", "+", "+", "+", "1"}, {"−", "−", "−", "−", "1"}},
                {{"0", "0", "0", "0", "1"}, {".", ".", ".", ".", "1"}, {"×10ˣ", "×10ˣ", "ᴇ", "ᴇ", "1"},
                        {"Ans", "Ans", "Ans", "Ans", "1"}, {"=", "=", "#eq", "#eq", "1"}},
        };
        for (String[][] row : fn) root.addView(row(row), rowLp(0.85f));
        for (String[][] row : num) root.addView(row(row), rowLp(1.15f));
        setContentView(root);
        render();
    }

    private View buildLcd() {
        LinearLayout lcd = new LinearLayout(this);
        lcd.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFC9D3C0);
        bg.setCornerRadius(dp(8));
        lcd.setBackground(bg);
        lcd.setPadding(dp(12), dp(6), dp(12), dp(8));

        modeView = new TextView(this);
        modeView.setTextColor(0xFF2B2F2A);
        modeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        modeView.setTypeface(Typeface.MONOSPACE);
        lcd.addView(modeView);

        exprView = new TextView(this);
        exprView.setTextColor(0xFF1A1C19);
        exprView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        exprView.setMaxLines(2);
        exprView.setTextDirection(View.TEXT_DIRECTION_LTR);
        exprView.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        lcd.addView(exprView);

        FrameLayout resultBox = new FrameLayout(this);
        resultView = new TextView(this);
        resultView.setTextColor(0xFF1A1C19);
        resultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        resultView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        resultView.setGravity(Gravity.END);
        resultView.setTextDirection(View.TEXT_DIRECTION_LTR);
        resultView.setMaxLines(4);
        resultBox.addView(resultView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fractionView = new FractionView(this);
        fractionView.setVisibility(View.GONE);
        resultBox.addView(fractionView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(70)));
        lcd.addView(resultBox);
        return lcd;
    }

    private LinearLayout.LayoutParams rowLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        lp.topMargin = dp(4);
        return lp;
    }

    private LinearLayout row(String[][] keys) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (String[] k : keys) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMarginStart(dp(2));
            lp.setMarginEnd(dp(2));
            r.addView(key(k), lp);
        }
        return r;
    }

    private Button key(String[] k) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(k[0]);
        b.setTag(k);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, k[4].equals("1") ? 20 : 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(9));
        switch (k[4]) {
            case "1":
                bg.setColor(0xFFE8E8E8);
                b.setTextColor(0xFF111111);
                break;
            case "2":
                bg.setColor(0xFFE8833A); // DEL / AC
                b.setTextColor(Color.WHITE);
                break;
            case "3":
                bg.setColor(0xFFD4AF37); // SHIFT
                b.setTextColor(0xFF111111);
                break;
            case "4":
                bg.setColor(0xFF55606E);
                b.setTextColor(Color.WHITE);
                break;
            default:
                bg.setColor(0xFF33363C);
                b.setTextColor(Color.WHITE);
                break;
        }
        b.setBackground(bg);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            press(k);
        });
        if (!k[0].equals(k[1])) shiftable.add(b);
        return b;
    }

    // ---------- Keys ----------

    private void press(String[] k) {
        String action = shift ? k[3] : k[2];
        boolean wasShift = shift;
        if (!action.equals("#shift")) shift = false;
        switch (action) {
            case "#shift":
                shift = !shift;
                break;
            case "#hyp":
                hyp = !hyp;
                break;
            case "#drg":
                degrees = !degrees;
                prefs.edit().putBoolean("deg", degrees).apply();
                break;
            case "#ac":
                expr.setLength(0);
                hyp = false;
                justEvaluated = false;
                showResultText("0");
                break;
            case "#del":
                if (justEvaluated) justEvaluated = false;
                else if (expr.length() > 0) deleteLastToken();
                break;
            case "#eq":
                evaluate();
                break;
            case "#sd":
                showFraction = !showFraction;
                eng = false;
                if (justEvaluated) showValue(ans);
                break;
            case "#eng":
                eng = !eng;
                if (justEvaluated) showValue(ans);
                break;
            case "#var":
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
            default:
                insert(applyHyp(action));
                break;
        }
        if (wasShift != shift || action.equals("#shift")) updateShiftLabels();
        render();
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
            // Like Casio: an operator continues from Ans, anything else starts a new calculation.
            expr.setLength(0);
            String[] ops = {"×", "÷", "+", "−", "^(", "²", "³", "⁻¹", "!", "ℂ", "ℙ", "⁄", "%"};
            for (String op : ops) {
                if (text.startsWith(op)) {
                    expr.append("Ans");
                    break;
                }
            }
            justEvaluated = false;
        }
        expr.append(text);
    }

    /** Deletes the last key's worth of text (a whole function name like "sin(" at once). */
    private void deleteLastToken() {
        String[] tokens = {"asinh(", "acosh(", "atanh(", "sinh(", "cosh(", "tanh(", "asin(", "acos(", "atan(",
                "sin(", "cos(", "tan(", "ln(", "log(", "e^(", "10^(", "^(1÷", "√(", "∛(", "^(", "Ans", "⁻¹",
                "Abs(", "Pol(", "Rec(", "∫(", "d/dx(", "Σ(", "Ran#"};
        String cur = expr.toString();
        for (String t : tokens) {
            if (cur.endsWith(t)) {
                expr.setLength(expr.length() - t.length());
                return;
            }
        }
        expr.setLength(expr.length() - 1);
    }

    private void evaluate() {
        if (expr.length() == 0) return;
        try {
            Calc.Result r = Calc.evaluate(expr.toString(), degrees, ans, vars);
            ans = r.value;
            prefs.edit().putLong("ans", Double.doubleToLongBits(ans)).apply();
            saveVars();
            justEvaluated = true;
            eng = false;
            // Casio shows a fraction answer when the calculation used fractions.
            showFraction = expr.indexOf("⁄") >= 0;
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
        if (f != null) {
            fractionView.set(f[0], f[1]);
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

    // ---------- Variables and memory ----------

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

    // ---------- MODE: equations ----------

    private void showModeMenu() {
        String[] items = {getString(R.string.calc_mode_comp), "ax² + bx + c = 0", "ax³ + bx² + cx + d = 0",
                getString(R.string.calc_mode_lin2), getString(R.string.calc_mode_lin3)};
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
                        default:
                            break; // COMP: normal calculation
                    }
                })
                .show();
    }

    private interface Coeffs {
        void solve(double[] v);
    }

    /** A small form for the coefficients (each box accepts an expression, e.g. 1⁄2 or √2). */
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
                String t = fields[k].getText().toString().trim().replace('-', '−').replace('/', '⁄');
                try {
                    vals[k] = t.isEmpty() ? 0 : Calc.evaluate(t, degrees, ans, vars).value;
                } catch (RuntimeException e) {
                    fields[k].setError("Syntax ERROR");
                    return;
                }
            }
            try {
                then.solve(vals);
                dlg.dismiss();
            } catch (RuntimeException e) {
                showResultText("Math ERROR");
                dlg.dismiss();
            }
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
        justEvaluated = true;
        showResultText(sb.toString());
        render();
    }

    private void showLinear(double[] x, String names) {
        expr.setLength(0);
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

    // ---------- Display ----------

    private void updateShiftLabels() {
        for (Button b : shiftable) {
            String[] k = (String[]) b.getTag();
            b.setText(shift ? k[1] : k[0]);
        }
    }

    private void render() {
        modeView.setText((shift ? "S " : "  ") + (hyp ? "hyp " : "    ") + (degrees ? "D" : "R")
                + (vars.containsKey('M') && vars.get('M') != 0 ? "  M" : ""));
        exprView.setText(expr.toString());
        if (resultView.getVisibility() == View.VISIBLE && resultView.getText().length() == 0) resultView.setText("0");
    }

    /** Shows a fraction the way students write it: numerator over a line over the denominator. */
    private final class FractionView extends View {
        private long num, den;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        FractionView(Context c) {
            super(c);
            paint.setColor(0xFF1A1C19);
            paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void set(long n, long d) {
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
            if (num < 0) c.drawText("−", right - w - size * 0.45f, mid + size * 0.35f, paint);
        }
    }
}
