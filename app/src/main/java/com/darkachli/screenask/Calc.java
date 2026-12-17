package com.darkachli.screenask;

/**
 * Evaluates a calculator expression the way a Casio scientific calculator does:
 * + − × ÷ ^ ( ) √ ! %, sin cos tan and their inverses, ln log, π e, Ans, E (×10^),
 * nCr nPr, and implicit multiplication (2π, 3(4), 2sin30).
 * Recursive descent parser; throws IllegalArgumentException on a syntax error.
 */
final class Calc {

    private final String s;
    private final boolean degrees;
    private final double ans;
    private int i;

    private Calc(String s, boolean degrees, double ans) {
        this.s = s;
        this.degrees = degrees;
        this.ans = ans;
    }

    static double eval(String expr, boolean degrees, double ans) {
        // Close any brackets left open, as Casio does.
        int open = 0;
        for (char ch : expr.toCharArray()) {
            if (ch == '(') open++;
            else if (ch == ')') open--;
        }
        StringBuilder sb = new StringBuilder(expr);
        while (open-- > 0) sb.append(')');
        Calc c = new Calc(sb.toString(), degrees, ans);
        double v = c.sum();
        if (c.i != c.s.length()) throw new IllegalArgumentException("Syntax ERROR");
        return v;
    }

    private boolean eat(String tok) {
        if (s.startsWith(tok, i)) {
            i += tok.length();
            return true;
        }
        return false;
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
            if (eat("C")) {
                double r = unary();
                v = nPr(v, r) / fact(r);
            } else if (eat("P")) {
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
        double v = primary();
        while (true) {
            if (eat("!")) v = fact(v);
            else if (eat("²")) v = v * v;
            else if (eat("³")) v = v * v * v;
            else if (eat("⁻¹")) {
                if (v == 0) throw new ArithmeticException("Math ERROR");
                v = 1 / v;
            } else if (eat("%")) v = v / 100;
            else return v;
        }
    }

    private boolean startsFactor() {
        if (i >= s.length()) return false;
        char ch = s.charAt(i);
        return Character.isDigit(ch) || ch == '.' || ch == '(' || ch == 'π' || ch == 'e' || ch == '√'
                || ch == '∛' || s.startsWith("Ans", i) || s.startsWith("sin", i) || s.startsWith("cos", i)
                || s.startsWith("tan", i) || s.startsWith("ln", i) || s.startsWith("log", i)
                || s.startsWith("asin", i) || s.startsWith("acos", i) || s.startsWith("atan", i)
                || s.startsWith("abs", i);
    }

    private double primary() {
        if (eat("(")) {
            double v = sum();
            if (!eat(")")) throw new IllegalArgumentException("Syntax ERROR");
            return v;
        }
        if (eat("π")) return Math.PI;
        if (eat("Ans")) return ans;
        if (eat("√")) return checkSqrt(unaryArg());
        if (eat("∛")) return Math.cbrt(unaryArg());
        if (eat("asin")) return fromRad(checkUnit(Math.asin(unaryArg())));
        if (eat("acos")) return fromRad(checkUnit(Math.acos(unaryArg())));
        if (eat("atan")) return fromRad(Math.atan(unaryArg()));
        if (eat("sin")) return clean(Math.sin(toRad(unaryArg())));
        if (eat("cos")) return clean(Math.cos(toRad(unaryArg())));
        if (eat("tan")) {
            double a = toRad(unaryArg());
            if (Math.abs(Math.cos(a)) < 1e-12) throw new ArithmeticException("Math ERROR");
            return clean(Math.tan(a));
        }
        if (eat("ln")) return checkLog(Math.log(unaryArg()));
        if (eat("log")) return checkLog(Math.log10(unaryArg()));
        if (eat("abs")) return Math.abs(unaryArg());
        if (eat("e")) return Math.E;
        return number();
    }

    /** Argument of a function: a bracketed expression or a single value (sin30, √2). */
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
        if (eat("E")) { // 3E5 = 3 × 10^5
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

    /** Removes floating-point noise such as sin(180°) = 1.2e-16. */
    private static double clean(double v) {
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
}
