package com.darkachli.screenask;

import java.util.HashMap;
import java.util.Map;

/**
 * Expression engine for the Casio-style scientific calculator (fx-991 class).
 *
 * Operators: + − × ÷ ^ ⁄(fraction) ! % ² ³ ⁻¹, implicit multiplication (2π, 3(4), 2sin30)
 * Functions: sin cos tan (+ inverse), sinh cosh tanh (+ inverse), ln log log(a,b) √ ∛ Abs
 *            Pol(x,y) Rec(r,θ) ∫(f,a,b) d/dx(f,x) Σ(f,a,b) Ran#
 * Constants: π e Ans, variables A B C D E F X Y M
 * nCr nPr use ℂ and ℙ; ×10ˣ uses ᴇ (so C, P and E stay free as variables).
 */
final class Calc {

    private final String s;
    private final boolean degrees;
    private final double ans;
    private final Map<Character, Double> vars;
    private int i;
    /** Set by Pol/Rec: the two results to show. */
    String note;

    private Calc(String s, boolean degrees, double ans, Map<Character, Double> vars) {
        this.s = s;
        this.degrees = degrees;
        this.ans = ans;
        this.vars = vars;
    }

    static final String VAR_NAMES = "ABCDEFXYM";

    /** Result of an evaluation: the value, and the Pol/Rec note if any. */
    static final class Result {
        final double value;
        final String note;

        Result(double value, String note) {
            this.value = value;
            this.note = note;
        }
    }

    static double eval(String expr, boolean degrees, double ans) {
        return evaluate(expr, degrees, ans, new HashMap<>()).value;
    }

    static Result evaluate(String expr, boolean degrees, double ans, Map<Character, Double> vars) {
        Calc c = new Calc(closeBrackets(expr), degrees, ans, vars);
        double v = c.sum();
        if (c.i != c.s.length()) throw new IllegalArgumentException("Syntax ERROR");
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new ArithmeticException("Math ERROR");
        return new Result(v, c.note);
    }

    /** Closes any brackets left open, as Casio does. */
    private static String closeBrackets(String expr) {
        int open = 0;
        for (char ch : expr.toCharArray()) {
            if (ch == '(') open++;
            else if (ch == ')') open--;
        }
        StringBuilder sb = new StringBuilder(expr);
        while (open-- > 0) sb.append(')');
        return sb.toString();
    }

    private boolean eat(String tok) {
        if (s.startsWith(tok, i)) {
            i += tok.length();
            return true;
        }
        return false;
    }

    private void expect(String tok) {
        if (!eat(tok)) throw new IllegalArgumentException("Syntax ERROR");
    }

    private double sum() {
        double v = term();
        while (true) {
            if (eat("+")) v += term();
            else if (eat("−") || eat("-")) v -= term();
            else return v;
        }
    }

    private double term() {
        double v = combo();
        while (true) {
            if (eat("×") || eat("*")) v *= combo();
            else if (eat("÷") || eat("/")) {
                double d = combo();
                if (d == 0) throw new ArithmeticException("Math ERROR");
                v /= d;
            } else if (startsFactor()) v *= combo(); // implicit multiplication
            else return v;
        }
    }

    private double combo() {
        double v = unary();
        while (true) {
            if (eat("ℂ")) {
                double r = unary();
                v = nPr(v, r) / fact(r);
            } else if (eat("ℙ")) {
                v = nPr(v, unary());
            } else return v;
        }
    }

    private double unary() {
        if (eat("−") || eat("-")) return -unary();
        if (eat("+")) return unary();
        return power();
    }

    private double power() {
        double base = postfix();
        if (eat("^")) return Math.pow(base, unary()); // right-associative
        return base;
    }

    private double postfix() {
        return applyPostfix(fraction());
    }

    private double applyPostfix(double v) {
        while (true) {
            if (eat("!")) v = fact(v);
            else if (eat("²")) v = v * v;
            else if (eat("³")) v = v * v * v;
            else if (eat("⁻¹")) {
                if (v == 0) throw new ArithmeticException("Math ERROR");
                v = 1 / v;
            } else if (eat("%")) v = v / 100;
            else if (eat("ˣ√(")) { // n-th root: 3ˣ√(8) = 2
                double x = sum();
                eat(")");
                if (v == 0) throw new ArithmeticException("Math ERROR");
                if (x < 0 && Math.abs(v % 2) == 1) v = -Math.pow(-x, 1 / v);
                else if (x < 0) throw new ArithmeticException("Math ERROR");
                else v = Math.pow(x, 1 / v);
            }
            else if (eat("°")) v = degrees ? v : Math.toRadians(v); // a value entered in degrees
            else return v;
        }
    }

    /** a⁄b binds tighter than everything else, like Casio's fraction template. */
    private double fraction() {
        double v = primary();
        if (eat("⌟")) { // mixed number: 1⌟1⁄2 = 1 + 1⁄2
            double rest = fraction();
            return v < 0 ? v - rest : v + rest;
        }
        while (eat("⁄")) {
            double d = applyPostfix(primary()); // the denominator owns its ² ³ ! (2⁄3² = 2⁄9)
            if (d == 0) throw new ArithmeticException("Math ERROR");
            v /= d;
        }
        return v;
    }

    private static final String[] FACTOR_STARTS = {"(", "π", "e", "√", "∛", "Ans", "sin", "cos", "tan", "asin",
            "acos", "atan", "ln", "log", "Abs", "Pol", "Rec", "∫", "d/dx", "Σ", "Ran#", "RanInt"};

    private boolean startsFactor() {
        if (i >= s.length()) return false;
        char ch = s.charAt(i);
        if (Character.isDigit(ch) || ch == '.' || VAR_NAMES.indexOf(ch) >= 0) return true;
        for (String f : FACTOR_STARTS) if (s.startsWith(f, i)) return true;
        return false;
    }

    private double primary() {
        if (eat("(")) {
            double v = sum();
            expect(")");
            return v;
        }
        if (eat("π")) return Math.PI;
        if (eat("Ans")) return ans;
        if (eat("RanInt(")) {
            double a = sum();
            expect(",");
            double b = sum();
            expect(")");
            if (a != Math.floor(a) || b != Math.floor(b) || b < a) throw new ArithmeticException("Math ERROR");
            return a + Math.floor(Math.random() * (b - a + 1));
        }
        if (eat("Ran#")) return Math.floor(Math.random() * 1000) / 1000.0;
        if (eat("√")) return checkSqrt(unaryArg());
        if (eat("∛")) return Math.cbrt(unaryArg());
        // Longer names first: asinh before asin before sin.
        if (eat("asinh")) return asinh(unaryArg());
        if (eat("acosh")) {
            double x = unaryArg();
            if (x < 1) throw new ArithmeticException("Math ERROR");
            return Math.log(x + Math.sqrt(x * x - 1));
        }
        if (eat("atanh")) {
            double x = unaryArg();
            if (Math.abs(x) >= 1) throw new ArithmeticException("Math ERROR");
            return 0.5 * Math.log((1 + x) / (1 - x));
        }
        if (eat("asin")) return fromRad(checkUnit(Math.asin(unaryArg())));
        if (eat("acos")) return fromRad(checkUnit(Math.acos(unaryArg())));
        if (eat("atan")) return fromRad(Math.atan(unaryArg()));
        if (eat("sinh")) return Math.sinh(unaryArg());
        if (eat("cosh")) return Math.cosh(unaryArg());
        if (eat("tanh")) return Math.tanh(unaryArg());
        if (eat("sin")) return clean(Math.sin(toRad(unaryArg())));
        if (eat("cos")) return clean(Math.cos(toRad(unaryArg())));
        if (eat("tan")) {
            double a = toRad(unaryArg());
            if (Math.abs(Math.cos(a)) < 1e-12) throw new ArithmeticException("Math ERROR");
            return clean(Math.tan(a));
        }
        if (eat("ln")) return checkLog(Math.log(unaryArg()));
        if (eat("log(")) {
            double a = sum();
            if (eat(",")) { // log(base, value)
                double b = sum();
                expect(")");
                if (a <= 0 || a == 1 || b <= 0) throw new ArithmeticException("Math ERROR");
                return Math.log(b) / Math.log(a);
            }
            expect(")");
            return checkLog(Math.log10(a));
        }
        if (eat("log")) return checkLog(Math.log10(unaryArg()));
        if (eat("Abs")) return Math.abs(unaryArg());
        if (eat("Pol(")) {
            double x = sum();
            expect(",");
            double y = sum();
            expect(")");
            double r = Math.hypot(x, y), th = fromRad(Math.atan2(y, x));
            vars.put('X', r);
            vars.put('Y', th);
            note = "r=" + format(r) + "   θ=" + format(th);
            return r;
        }
        if (eat("Rec(")) {
            double r = sum();
            expect(",");
            double th = toRad(sum());
            expect(")");
            double x = clean(r * Math.cos(th)), y = clean(r * Math.sin(th));
            vars.put('X', x);
            vars.put('Y', y);
            note = "X=" + format(x) + "   Y=" + format(y);
            return x;
        }
        if (eat("∫(")) {
            String f = rawArg();
            expect(",");
            double a = sum();
            expect(",");
            double b = sum();
            expect(")");
            return integrate(f, a, b);
        }
        if (eat("d/dx(")) {
            String f = rawArg();
            expect(",");
            double x = sum();
            expect(")");
            double h = 1e-5 * Math.max(1, Math.abs(x));
            return clean((withX(f, x + h) - withX(f, x - h)) / (2 * h));
        }
        if (eat("Σ(")) {
            String f = rawArg();
            expect(",");
            double a = sum();
            expect(",");
            double b = sum();
            expect(")");
            if (a != Math.floor(a) || b != Math.floor(b) || b < a || b - a > 100000) throw new ArithmeticException("Math ERROR");
            double total = 0;
            for (long k = (long) a; k <= (long) b; k++) total += withX(f, k);
            return total;
        }
        if (eat("e")) return Math.E;
        if (i < s.length() && VAR_NAMES.indexOf(s.charAt(i)) >= 0) {
            char name = s.charAt(i++);
            Double v = vars.get(name);
            return v == null ? 0 : v;
        }
        return number();
    }

    /** The raw text of a function's first argument (up to the comma at the same bracket depth). */
    private String rawArg() {
        int depth = 0, start = i;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '(') depth++;
            else if (ch == ')') {
                if (depth == 0) break;
                depth--;
            } else if (ch == ',' && depth == 0) break;
            i++;
        }
        if (start == i) throw new IllegalArgumentException("Syntax ERROR");
        return s.substring(start, i);
    }

    /** Evaluates f with the variable X set to x. */
    private double withX(String f, double x) {
        Map<Character, Double> v = new HashMap<>(vars);
        v.put('X', x);
        Calc c = new Calc(f, degrees, ans, v);
        double r = c.sum();
        if (c.i != c.s.length()) throw new IllegalArgumentException("Syntax ERROR");
        return r;
    }

    /** Composite Simpson's rule; plenty for calculator-style integrals. */
    private double integrate(String f, double a, double b) {
        if (a == b) return 0;
        int n = 2000;
        double h = (b - a) / n, total = withX(f, a) + withX(f, b);
        for (int k = 1; k < n; k++) total += withX(f, a + k * h) * (k % 2 == 1 ? 4 : 2);
        double v = total * h / 3;
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new ArithmeticException("Math ERROR");
        return clean(v);
    }

    /** Argument of a function written without brackets: sin30, √2, sin−30. */
    private double unaryArg() {
        if (eat("−") || eat("-")) return -unaryArg();
        return postfix();
    }

    private double number() {
        int start = i;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        if (start == i) throw new IllegalArgumentException("Syntax ERROR");
        double v;
        try {
            v = Double.parseDouble(s.substring(start, i));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Syntax ERROR");
        }
        if (eat("ᴇ")) { // 3ᴇ5 = 3 × 10^5
            boolean neg = eat("−") || eat("-");
            int es = i;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            if (es == i) throw new IllegalArgumentException("Syntax ERROR");
            int exp = Integer.parseInt(s.substring(es, i));
            v *= Math.pow(10, neg ? -exp : exp);
        }
        return v;
    }

    private double toRad(double a) {
        return degrees ? Math.toRadians(a) : a;
    }

    private double fromRad(double a) {
        return degrees ? Math.toDegrees(a) : a;
    }

    private static double asinh(double x) {
        return Math.log(x + Math.sqrt(x * x + 1));
    }

    /** Removes floating-point noise such as sin(180°) = 1.2e-16. */
    static double clean(double v) {
        return Math.abs(v) < 1e-12 ? 0 : v;
    }

    private static double checkSqrt(double v) {
        if (v < 0) throw new ArithmeticException("Math ERROR");
        return Math.sqrt(v);
    }

    private static double checkUnit(double v) {
        if (Double.isNaN(v)) throw new ArithmeticException("Math ERROR");
        return v;
    }

    private static double checkLog(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new ArithmeticException("Math ERROR");
        return v;
    }

    private static double fact(double n) {
        if (n < 0 || n != Math.floor(n) || n > 170) throw new ArithmeticException("Math ERROR");
        double r = 1;
        for (int k = 2; k <= n; k++) r *= k;
        return r;
    }

    private static double nPr(double n, double r) {
        if (n < 0 || r < 0 || r > n || n != Math.floor(n) || r != Math.floor(r)) throw new ArithmeticException("Math ERROR");
        double v = 1;
        for (double k = n; k > n - r; k--) v *= k;
        return v;
    }

    /** Prime factorisation for SHIFT FACT, e.g. 360 → 2³×3²×5. Null if not a whole number from 2 to 10¹⁰. */
    static String factor(double v) {
        if (v != Math.floor(v) || v < 2 || v > 1e10) return null;
        long n = (long) v;
        StringBuilder sb = new StringBuilder();
        String sup = "⁰¹²³⁴⁵⁶⁷⁸⁹";
        for (long p = 2; p * p <= n; p++) {
            int e = 0;
            while (n % p == 0) {
                n /= p;
                e++;
            }
            if (e > 0) {
                if (sb.length() > 0) sb.append('×');
                sb.append(p);
                if (e > 1) for (char ch : String.valueOf(e).toCharArray()) sb.append(sup.charAt(ch - '0'));
            }
        }
        if (n > 1) {
            if (sb.length() > 0) sb.append('×');
            sb.append(n);
        }
        return sb.toString();
    }

    // ---------- Display ----------

    /** Formats like a 10-digit calculator display. */
    static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Math ERROR";
        if (v == 0) return "0";
        double a = Math.abs(v);
        if (a >= 1e10 || a < 1e-9) {
            String m = String.format(java.util.Locale.ROOT, "%.9E", v);
            String[] parts = m.split("E");
            String mant = parts[0].replaceAll("0+$", "").replaceAll("\\.$", "");
            return mant + "×10^" + Integer.parseInt(parts[1]);
        }
        java.math.BigDecimal bd = new java.math.BigDecimal(v).round(new java.math.MathContext(10));
        String out = bd.stripTrailingZeros().toPlainString();
        return out.equals("-0") ? "0" : out;
    }

    /** Engineering notation: exponent a multiple of 3 (ENG key). */
    static String formatEng(double v) {
        if (v == 0) return "0";
        int exp = (int) Math.floor(Math.log10(Math.abs(v)));
        exp = Math.floorDiv(exp, 3) * 3;
        double mant = v / Math.pow(10, exp);
        java.math.BigDecimal bd = new java.math.BigDecimal(mant).round(new java.math.MathContext(10));
        return bd.stripTrailingZeros().toPlainString() + "×10^" + exp;
    }

    /**
     * The value as an exact fraction {numerator, denominator} if it is one with a small denominator
     * (like Casio's S⇔D), otherwise null.
     */
    static long[] toFraction(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 1e10) return null;
        if (v == Math.rint(v)) return null; // whole numbers stay as they are
        long h0 = 0, h1 = 1, k0 = 1, k1 = 0;
        double x = Math.abs(v);
        for (int n = 0; n < 40; n++) {
            long a = (long) Math.floor(x);
            long h2 = a * h1 + h0, k2 = a * k1 + k0;
            if (k2 > 100000) break;
            h0 = h1;
            h1 = h2;
            k0 = k1;
            k1 = k2;
            if (Math.abs(Math.abs(v) - (double) h1 / k1) < 1e-12 * Math.max(1, Math.abs(v))) {
                return new long[]{v < 0 ? -h1 : h1, k1};
            }
            double frac = x - a;
            if (frac < 1e-15) break;
            x = 1 / frac;
        }
        return null;
    }
}
