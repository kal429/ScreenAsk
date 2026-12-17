package com.darkachli.screenask;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A Casio-style scientific calculator that opens in a floating window. */
public class CalculatorActivity extends Activity {

    private final StringBuilder expr = new StringBuilder();
    private double ans = 0;
    private boolean degrees = true;
    private boolean shift = false;
    private boolean justEvaluated = false;

    private TextView exprView, resultView, modeView;
    private final java.util.List<Button> shiftable = new java.util.ArrayList<>();

    /** Opens the calculator as a small floating window (full screen where pop-ups are not supported). */
    static void open(Context c) {
        Intent i = new Intent(c, CalculatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.round(Math.min(dm.widthPixels * 0.9f, 380 * dm.density));
        int h = Math.round(Math.min(dm.heightPixels * 0.85f, 640 * dm.density));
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
        getSharedPreferences("calc", MODE_PRIVATE);
        ans = Double.longBitsToDouble(getSharedPreferences("calc", MODE_PRIVATE).getLong("ans", 0));
        degrees = getSharedPreferences("calc", MODE_PRIVATE).getBoolean("deg", true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF1B1D21);
        root.setPadding(dp(10), dp(10), dp(10), dp(10));

        // Display: LCD-like panel
        LinearLayout lcd = new LinearLayout(this);
        lcd.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable lcdBg = new GradientDrawable();
        lcdBg.setColor(0xFFC9D3C0);
        lcdBg.setCornerRadius(dp(8));
        lcd.setBackground(lcdBg);
        lcd.setPadding(dp(12), dp(8), dp(12), dp(8));

        modeView = new TextView(this);
        modeView.setTextColor(0xFF2B2F2A);
        modeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lcd.addView(modeView);

        exprView = new TextView(this);
        exprView.setTextColor(0xFF1A1C19);
        exprView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        exprView.setGravity(Gravity.START);
        exprView.setMaxLines(2);
        exprView.setTextDirection(View.TEXT_DIRECTION_LTR);
        lcd.addView(exprView);

        resultView = new TextView(this);
        resultView.setTextColor(0xFF1A1C19);
        resultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        resultView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        resultView.setGravity(Gravity.END);
        resultView.setSingleLine(true);
        resultView.setTextDirection(View.TEXT_DIRECTION_LTR);
        lcd.addView(resultView);
        root.addView(lcd, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Keys: {label, shifted label, action, shifted action}; style 0 = function, 1 = number, 2 = red/orange
        String[][][] rows = {
                {{"SHIFT", "SHIFT", "#shift", "#shift", "3"}, {"DRG", "DRG", "#drg", "#drg", "0"}, {"(", "(", "(", "(", "0"},
                        {")", ")", ")", ")", "0"}, {"x⁻¹", "x!", "⁻¹", "!", "0"}},
                {{"sin", "sin⁻¹", "sin(", "asin(", "0"}, {"cos", "cos⁻¹", "cos(", "acos(", "0"},
                        {"tan", "tan⁻¹", "tan(", "atan(", "0"}, {"ln", "eˣ", "ln(", "e^(", "0"}, {"log", "10ˣ", "log(", "10^(", "0"}},
                {{"x²", "x³", "²", "³", "0"}, {"xʸ", "ʸ√x", "^(", "^(1÷", "0"}, {"√", "∛", "√(", "∛(", "0"},
                        {"π", "e", "π", "e", "0"}, {"nCr", "nPr", "C", "P", "0"}},
                {{"7", "7", "7", "7", "1"}, {"8", "8", "8", "8", "1"}, {"9", "9", "9", "9", "1"},
                        {"DEL", "DEL", "#del", "#del", "2"}, {"AC", "AC", "#ac", "#ac", "2"}},
                {{"4", "4", "4", "4", "1"}, {"5", "5", "5", "5", "1"}, {"6", "6", "6", "6", "1"},
                        {"×", "×", "×", "×", "1"}, {"÷", "÷", "÷", "÷", "1"}},
                {{"1", "1", "1", "1", "1"}, {"2", "2", "2", "2", "1"}, {"3", "3", "3", "3", "1"},
                        {"+", "+", "+", "+", "1"}, {"−", "−", "−", "−", "1"}},
                {{"0", "0", "0", "0", "1"}, {".", ".", ".", ".", "1"}, {"×10ˣ", "×10ˣ", "E", "E", "1"},
                        {"Ans", "Ans", "Ans", "Ans", "1"}, {"=", "=", "#eq", "#eq", "1"}},
        };
        for (String[][] row : rows) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (String[] k : row) r.addView(key(k), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            lp.topMargin = dp(4);
            root.addView(r, lp);
        }
        setContentView(root);
        render();
    }

    private Button key(String[] k) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(k[0]);
        b.setTag(k);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, k[4].equals("1") ? 20 : 15);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        switch (k[4]) {
            case "1":
                bg.setColor(0xFFE8E8E8);
                b.setTextColor(0xFF111111);
                break;
            case "2":
                bg.setColor(0xFFE8833A); // DEL / AC, like Casio's orange keys
                b.setTextColor(Color.WHITE);
                break;
            case "3":
                bg.setColor(0xFFD4AF37); // SHIFT (gold)
                b.setTextColor(0xFF111111);
                break;
            default:
                bg.setColor(0xFF3A3D44);
                b.setTextColor(Color.WHITE);
                break;
        }
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            press(k);
        });
        if (!k[0].equals(k[1])) shiftable.add(b);
        // Small gap between keys
        ViewGroup.MarginLayoutParams m = lp;
        m.setMarginStart(dp(2));
        m.setMarginEnd(dp(2));
        return b;
    }

    private void press(String[] k) {
        String action = shift ? k[3] : k[2];
        boolean wasShift = shift;
        if (!action.equals("#shift")) shift = false;
        switch (action) {
            case "#shift":
                shift = !shift;
                break;
            case "#drg":
                degrees = !degrees;
                getSharedPreferences("calc", MODE_PRIVATE).edit().putBoolean("deg", degrees).apply();
                break;
            case "#ac":
                expr.setLength(0);
                resultView.setText("0");
                justEvaluated = false;
                break;
            case "#del":
                if (justEvaluated) {
                    justEvaluated = false;
                } else if (expr.length() > 0) {
                    deleteLastToken();
                }
                break;
            case "#eq":
                evaluate();
                break;
            default:
                if (justEvaluated) {
                    // Like Casio: an operator continues from Ans, anything else starts fresh.
                    expr.setLength(0);
                    if (action.startsWith("×") || action.startsWith("÷") || action.equals("+") || action.equals("−")
                            || action.startsWith("^") || action.equals("²") || action.equals("³")
                            || action.equals("⁻¹") || action.equals("!") || action.equals("C") || action.equals("P")) {
                        expr.append("Ans");
                    }
                    justEvaluated = false;
                }
                expr.append(action);
                break;
        }
        if (wasShift != shift || action.equals("#shift")) updateShiftLabels();
        render();
    }

    /** Deletes the last key's worth of text (a whole function name like "sin(" at once). */
    private void deleteLastToken() {
        String[] tokens = {"asin(", "acos(", "atan(", "sin(", "cos(", "tan(", "ln(", "log(", "e^(", "10^(", "^(1÷",
                "√(", "∛(", "^(", "Ans", "⁻¹"};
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
            double v = Calc.eval(expr.toString(), degrees, ans);
            if (Double.isNaN(v) || Double.isInfinite(v)) throw new ArithmeticException("Math ERROR");
            ans = v;
            getSharedPreferences("calc", MODE_PRIVATE).edit().putLong("ans", Double.doubleToLongBits(ans)).apply();
            resultView.setText(Calc.format(v));
            justEvaluated = true;
        } catch (RuntimeException e) {
            String msg = e.getMessage();
            resultView.setText(msg != null && msg.endsWith("ERROR") ? msg : "Syntax ERROR");
        }
    }

    private void updateShiftLabels() {
        for (Button b : shiftable) {
            String[] k = (String[]) b.getTag();
            b.setText(shift ? k[1] : k[0]);
        }
    }

    private void render() {
        modeView.setText((shift ? "S   " : "    ") + (degrees ? "D" : "R"));
        exprView.setText(expr.length() == 0 ? "" : expr.toString());
        if (resultView.getText().length() == 0) resultView.setText("0");
    }
}
