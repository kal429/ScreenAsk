package com.darkachli.screenask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.darkachli.screenask.MathText.*;

/**
 * Expression engine of the fx-991ES PLUS style calculator. It reads the one-line form of the input
 * (MathText.linear) in which every function key is one character, and works with real numbers,
 * complex numbers (CMPLX), matrices (MATRIX) and vectors (VECTOR).
 */
final class Calc {

    static final String VAR_NAMES = "ABCDEFXYM";
    static final int DEG = 0, RAD = 1, GRA = 2;

    /** What the calculator knows: angle unit, mode, Ans, variables, matrices, vectors and statistics. */
    static final class Env {
        int angle = DEG;
        int fmt = NORM1, digits; // number format, for Rnd(
        boolean complex;
        Val ans = Val.num(0);
        final Map<Character, Val> vars = new HashMap<>();
        final Val[] mats = new Val[4]; // MatA, MatB, MatC, MatAns
        final Val[] vcts = new Val[4]; // VctA, VctB, VctC, VctAns
        CalcStat stat;
        private long deadline; // when the calculation under way gives up, 0 for never

        /** An integral inside an integral could go on for minutes: after three seconds it is a "Time Out". */
        void startClock() {
            deadline = System.nanoTime() + 3_000_000_000L;
        }

        Env copy() {
            Env e = new Env();
            e.angle = angle;
            e.fmt = fmt;
            e.digits = digits;
            e.complex = complex;
            e.ans = ans;
            e.vars.putAll(vars);
            System.arraycopy(mats, 0, e.mats, 0, 4);
            System.arraycopy(vcts, 0, e.vcts, 0, 4);
            e.stat = stat;
            e.deadline = deadline;
            return e;
        }

        double var(char name) {
            Val v = vars.get(name);
            return v == null ? 0 : v.re;
        }
    }

    static final class Result {
        final Val value;
        final String note;  // Pol/Rec answer, shown instead of the value
        final int form;     // 0 as set up, 1 r∠θ, 2 a+bi

        Result(Val value, String note, int form) {
            this.value = value;
            this.note = note;
            this.form = form;
        }
    }

    private final String s;
    private final Env env;
    private int i;
    private String note;
    private int form;

    private Calc(String s, Env env) {
        this.s = s;
        this.env = env;
    }

    /** Evaluates the input; statements split by ":" run in turn, "X=…" stores into X. */
    static Result evaluate(String input, Env env) {
        MathText.Linear lin = MathText.linearise(input);
        Result last = null;
        int start = 0;
        for (String st : splitTop(lin.text, COLON)) {
            int at = start;
            start += st.length() + 1;
            if (st.isEmpty()) throw new MathText.ErrorAt("Syntax ERROR", lin.source(at));
            char target = 0;
            int eq = st.indexOf(EQUALS);
            if (eq >= 0) {
                if (eq != 1 || VAR_NAMES.indexOf(st.charAt(0)) < 0) throw new MathText.ErrorAt("Syntax ERROR", lin.source(at + eq));
                target = st.charAt(0);
                st = st.substring(2);
                at += 2;
            }
            int[] stop = {0};
            try {
                last = evalOne(st, env, stop);
            } catch (RuntimeException e) {
                throw new MathText.ErrorAt(message(e), lin.source(at + stop[0]));
            }
            if (target != 0) env.vars.put(target, last.value);
        }
        if (last == null) throw syntax();
        return last;
    }

    /** The calculator's wording of an error; anything unexpected is a Syntax ERROR. */
    static String message(RuntimeException e) {
        String m = e.getMessage();
        return m != null && (m.endsWith("ERROR") || m.equals("Can't Solve") || m.equals("Time Out")) ? m : "Syntax ERROR";
    }

    /** One expression, no statements; {@code stop[0]} is how far the input was read, which is where an error is. */
    private static Result evalOne(String lin, Env env, int[] stop) {
        return evalClosed(closeBrackets(lin), env, stop);
    }

    private static Result evalClosed(String lin, Env env, int[] stop) {
        Calc c = new Calc(lin, env);
        try {
            Val v = c.sum();
            if (c.i != c.s.length()) throw syntax();
            check(v);
            if (!env.complex && v.isNum() && v.im != 0) throw Val.math();
            return new Result(v, c.note, c.form);
        } finally {
            stop[0] = c.i;
        }
    }

    /** f with X set to x, used by TABLE. */
    static double withVar(String lin, Env env, char name, double x) {
        return new Function(lin, env, name).at(x);
    }

    /** A calculation as a function of one variable, for ∫, d/dx, Σ and SOLVE, which need its value many times. */
    private static final class Function {
        private final String lin;
        private final Env env; // its own, so that trying numbers leaves the user's variables alone
        private final char name;
        private final boolean changes; // Pol( and Rec( store their answers in X and Y
        private final Val x, y;

        Function(String lin, Env env, char name) {
            this.lin = closeBrackets(lin);
            this.env = env.copy();
            this.name = name;
            changes = lin.indexOf(POL) >= 0 || lin.indexOf(REC) >= 0;
            x = env.vars.get('X');
            y = env.vars.get('Y');
        }

        double at(double x) {
            if (env.deadline != 0 && System.nanoTime() - env.deadline > 0) throw new ArithmeticException("Time Out");
            if (changes) { // every time from the user's own values
                env.vars.put('X', this.x == null ? Val.num(0) : this.x);
                env.vars.put('Y', y == null ? Val.num(0) : y);
            }
            env.vars.put(name, Val.num(x));
            return evalClosed(lin, env, new int[1]).value.real();
        }
    }

    static List<String> splitTop(String s, char sep) {
        List<String> out = new ArrayList<>();
        int depth = 0, start = 0;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '(' || isFn(c)) depth++;
            else if (c == ')') depth--;
            else if (c == sep && depth == 0) {
                out.add(s.substring(start, k));
                start = k + 1;
            }
        }
        out.add(s.substring(start));
        return out;
    }

    static IllegalArgumentException syntax() {
        return new IllegalArgumentException("Syntax ERROR");
    }

    private static void check(Val v) {
        if (v.isNum()) {
            if (Double.isNaN(v.re) || Double.isInfinite(v.re) || Double.isNaN(v.im) || Double.isInfinite(v.im)) throw Val.math();
            if (Math.abs(v.re) >= 1e100 || Math.abs(v.im) >= 1e100) throw Val.math();
        }
    }

    /** A function key: one character that also opens a bracket. */
    static boolean isFn(char c) {
        return c >= SIN && c <= POW_F;
    }

    private static String closeBrackets(String expr) {
        int open = 0;
        for (char ch : expr.toCharArray()) {
            if (ch == '(' || isFn(ch)) open++;
            else if (ch == ')') open--;
        }
        if (open < 0) throw syntax();
        StringBuilder sb = new StringBuilder(expr);
        while (open-- > 0) sb.append(')');
        return sb.toString();
    }

    private boolean eat(char c) {
        if (i < s.length() && s.charAt(i) == c) {
            i++;
            return true;
        }
        return false;
    }

    private void expect(char c) {
        if (!eat(c)) throw syntax();
    }

    private Val sum() {
        Val v = term();
        while (true) {
            if (eat('+')) v = v.add(term());
            else if (eat(MINUS) || eat('-')) v = v.sub(term());
            else return v;
        }
    }

    private Val term() {
        Val v = combo();
        while (true) {
            if (eat(TIMES) || eat('*')) v = v.mul(combo());
            else if (eat(DIVIDE) || eat('/')) v = v.div(combo());
            else return v;
        }
    }

    /** nPr, nCr, ∠ and the vector dot: they bind tighter than × ÷. */
    private Val combo() {
        Val v = implied();
        while (true) {
            if (eat(DOT)) {
                v = v.dot(implied());
            } else if (eat(NCR)) {
                v = Val.num(nCr(v.real(), implied().real()));
            } else if (eat(NPR)) {
                v = Val.num(nPr(v.real(), implied().real()));
            } else if (eat(ANGLE)) {
                if (!env.complex) throw syntax();
                double r = v.real(), th = toRad(implied().real());
                v = Val.cx(r * trig(Math.cos(th), th), r * trig(Math.sin(th), th));
            } else return v;
        }
    }

    /** 2π, 3(4), 2sin(30): a multiplication without its sign goes before × and ÷, so 6÷2(1+2) = 1. */
    private Val implied() {
        Val v = unary();
        while (startsFactor()) v = v.mul(fraction());
        return v;
    }

    private Val unary() {
        if (eat(MINUS) || eat('-')) return unary().neg();
        if (eat('+')) return unary();
        return fraction();
    }

    /** Line input fractions: 2⌟3, and 1⌟2⌟3 for 1 and 2⁄3. */
    private Val fraction() {
        Val v = postfix();
        if (!eat(FRAC_OP)) return v;
        Val d = postfix();
        if (!eat(FRAC_OP)) return v.div(d);
        return v.add(d.div(postfix()));
    }

    private Val postfix() {
        Val v = primary();
        while (true) {
            if (eat('^')) v = v.pow(primary());
            else if (eat(POW_F)) {
                Val e = sum();
                expect(')');
                v = v.pow(e);
            } else if (eat(FACTORIAL)) v = Val.num(fact(v.real()));
            else if (eat(SQUARE)) v = v.isNum() || v.m != null ? v.pow(Val.num(2)) : v.dot(v);
            else if (eat(CUBE)) v = v.pow(Val.num(3));
            else if (eat(INV)) v = v.inverse();
            else if (eat(PERCENT)) v = Val.num(v.real() / 100);
            else if (eat(ROOT_OP)) { // index ROOT_OP radicand )
                double n = v.real(), x = sum().real();
                expect(')');
                if (n == 0) throw Val.math();
                if (x < 0 && Math.abs(n % 2) == 1) v = Val.num(-Math.pow(-x, 1 / n));
                else if (x < 0) throw Val.math();
                else v = Val.num(Math.pow(x, 1 / n));
            } else if (eat(DMS)) v = Val.num(dms(v.real()));
            else if (eat(DEG_U)) v = Val.num(fromRad(Math.toRadians(v.real())));
            else if (eat(RAD_U)) v = Val.num(fromRad(v.real()));
            else if (eat(GRA_U)) v = Val.num(fromRad(v.real() * Math.PI / 200));
            else if (i < s.length() && isConv(s.charAt(i))) v = Val.num(CalcData.CONVS[s.charAt(i++) - CONV0].apply(v.real()));
            else if (eat(TO_POLAR)) form = 1;
            else if (eat(TO_RECT)) form = 2;
            else if (eat(XHAT)) v = Val.num(stat().xHat(v.real(), 0));
            else if (eat(XHAT1)) v = Val.num(stat().xHat(v.real(), 1));
            else if (eat(XHAT2)) v = Val.num(stat().xHat(v.real(), 2));
            else if (eat(YHAT)) v = Val.num(stat().yHat(v.real()));
            else if (eat(TO_T)) v = Val.num(stat().toT(v.real()));
            else return v;
        }
    }

    /** Degrees, minutes, seconds typed as 1°30°0°: the °-key value already read is the degrees. */
    private double dms(double d) {
        double total = Math.abs(d), scale = 60;
        for (int part = 0; part < 2; part++) {
            int save = i;
            if (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) {
                double p = number();
                if (eat(DMS)) {
                    total += p / scale;
                    scale *= 60;
                    continue;
                }
            }
            i = save;
            break;
        }
        return d < 0 ? -total : total;
    }

    private CalcStat stat() {
        if (env.stat == null) throw Val.math();
        return env.stat;
    }

    private boolean startsFactor() {
        if (i >= s.length()) return false;
        char c = s.charAt(i);
        if (Character.isDigit(c) || c == '.' || c == '(' || VAR_NAMES.indexOf(c) >= 0) return true;
        if (c == PI || c == EULER || c == ANS || c == RAN || c == IMAG) return true;
        if (isFn(c) && c != ROOT_OP && c != POW_F) return true;
        return (c >= MAT_A && c <= VCT_ANS) || isConst(c) || isStat(c);
    }

    private Val primary() {
        if (i >= s.length()) throw syntax();
        char c = s.charAt(i);
        if (eat('(')) {
            Val v = sum();
            expect(')');
            return v;
        }
        if (eat(PI)) return Val.num(Math.PI);
        if (eat(EULER)) return Val.num(Math.E);
        if (eat(ANS)) return env.ans;
        if (eat(RAN)) return Val.num(Math.floor(Math.random() * 1000) / 1000.0);
        if (eat(IMAG)) {
            if (!env.complex) throw syntax();
            return Val.cx(0, 1);
        }
        if (c >= MAT_A && c <= MAT_ANS) {
            i++;
            Val m = env.mats[c - MAT_A];
            if (m == null) throw Val.dim();
            return m;
        }
        if (c >= VCT_A && c <= VCT_ANS) {
            i++;
            Val v = env.vcts[c - VCT_A];
            if (v == null) throw Val.dim();
            return v;
        }
        if (isConst(c)) {
            i++;
            return Val.num(CalcData.CONSTS[c - CONST0].value);
        }
        if (isStat(c)) {
            i++;
            return Val.num(stat().value(c - STAT0));
        }
        if (isFn(c)) {
            i++;
            return function(c);
        }
        if (VAR_NAMES.indexOf(c) >= 0) {
            i++;
            Val v = env.vars.get(c);
            return v == null ? Val.num(0) : v;
        }
        return Val.num(number());
    }

    private Val function(char f) {
        switch (f) {
            case POL: {
                double x = sum().real();
                expect(',');
                double y = sum().real();
                expect(')');
                double r = Math.hypot(x, y), th = fromRad(Math.atan2(y, x));
                env.vars.put('X', Val.num(r));
                env.vars.put('Y', Val.num(th));
                note = "r=" + format(r, 0, 0, false) + ",θ=" + format(th, 0, 0, false);
                return Val.num(r);
            }
            case REC: {
                double r = sum().real();
                expect(',');
                double th = toRad(sum().real());
                expect(')');
                double x = r * trig(Math.cos(th), th), y = r * trig(Math.sin(th), th);
                env.vars.put('X', Val.num(x));
                env.vars.put('Y', Val.num(y));
                note = "X=" + format(x, 0, 0, false) + ",Y=" + format(y, 0, 0, false);
                return Val.num(x);
            }
            case RANINT: {
                double a = sum().real();
                expect(',');
                double b = sum().real();
                expect(')');
                if (a != Math.floor(a) || b != Math.floor(b) || b < a) throw Val.math();
                return Val.num(a + Math.floor(Math.random() * (b - a + 1)));
            }
            case LOGB_F: {
                double b = sum().real();
                expect(',');
                double x = sum().real();
                expect(')');
                if (b <= 0 || b == 1 || x <= 0) throw Val.math();
                return Val.num(Math.log(x) / Math.log(b));
            }
            case MIX_F: {
                double w = sum().real();
                expect(',');
                double n = sum().real();
                expect(',');
                double d = sum().real();
                expect(')');
                if (d == 0) throw Val.math();
                return Val.num(w < 0 ? w - n / d : w + n / d);
            }
            case INTEG_F: {
                String fx = rawArg();
                expect(',');
                double a = sum().real();
                expect(',');
                double b = sum().real();
                expect(')');
                return Val.num(integrate(new Function(fx, env, 'X'), a, b));
            }
            case DIFF_F: {
                String fx = rawArg();
                expect(',');
                double x = sum().real();
                expect(')');
                return Val.num(derivative(new Function(fx, env, 'X'), x));
            }
            case SUM_F: {
                String fx = rawArg();
                expect(',');
                double a = sum().real();
                expect(',');
                double b = sum().real();
                expect(')');
                if (a != Math.floor(a) || b != Math.floor(b) || b < a || b - a > 100000) throw Val.math();
                double total = 0;
                Function term = new Function(fx, env, 'X');
                for (long k = (long) a; k <= (long) b; k++) total = Val.sum(total, term.at(k));
                return Val.num(total);
            }
            default:
                break;
        }
        Val a = sum();
        if (f == LOG && eat(',')) { // Line input: log(base, value)
            double b = a.real(), x = sum().real();
            expect(')');
            if (b <= 0 || b == 1 || x <= 0) throw Val.math();
            return Val.num(Math.log(x) / Math.log(b));
        }
        expect(')');
        switch (f) {
            case RND: return Val.num(round(a.real()));
            case SIN: {
                double r = toRad(a.real());
                return Val.num(trig(Math.sin(r), r));
            }
            case COS: {
                double r = toRad(a.real());
                return Val.num(trig(Math.cos(r), r));
            }
            case TAN: {
                double r = toRad(a.real());
                if (Math.abs(Math.cos(r)) < 1e-12) throw Val.math();
                return Val.num(trig(Math.tan(r), r));
            }
            case ASIN: return Val.num(fromRad(unit(Math.asin(a.real()))));
            case ACOS: return Val.num(fromRad(unit(Math.acos(a.real()))));
            case ATAN: return Val.num(fromRad(Math.atan(a.real())));
            case SINH: return Val.num(Math.sinh(a.real()));
            case COSH: return Val.num(Math.cosh(a.real()));
            case TANH: return Val.num(Math.tanh(a.real()));
            case ASINH: {
                double x = Math.abs(a.real()); // log1p keeps all the digits of a small x, and the sign those of a negative one
                return Val.num(Math.copySign(Math.log1p(x + x * x / (1 + Math.sqrt(x * x + 1))), a.real()));
            }
            case ACOSH: {
                double x = a.real() - 1;
                if (x < 0) throw Val.math();
                return Val.num(Math.log1p(x + Math.sqrt(x * (x + 2))));
            }
            case ATANH: {
                double x = a.real();
                if (Math.abs(x) >= 1) throw Val.math();
                return Val.num(0.5 * (Math.log1p(x) - Math.log1p(-x)));
            }
            case LN: {
                double x = a.real();
                if (x <= 0) throw Val.math();
                return Val.num(Math.log(x));
            }
            case LOG: {
                double x = a.real();
                if (x <= 0) throw Val.math();
                return Val.num(Math.log10(x));
            }
            case SQRT_F: return sqrt(a);
            case CBRT: return Val.num(Math.cbrt(a.real()));
            case ABS_F: return a.abs();
            case ARG: return Val.num(fromRad(a.arg()));
            case CONJ: return a.conj();
            case DET: return Val.num(a.det());
            case TRN: return a.trn();
            case DIST_P: return Val.num(CalcStat.dist(0, a.real()));
            case DIST_Q: return Val.num(CalcStat.dist(1, a.real()));
            case DIST_R: return Val.num(CalcStat.dist(2, a.real()));
            default: throw syntax(); // Not( and Neg( belong to BASE-N
        }
    }

    private Val sqrt(Val a) {
        if (a.isReal() && a.re >= 0) return Val.num(Math.sqrt(a.re));
        if (!env.complex || !a.isNum()) throw Val.math();
        double r = Math.hypot(a.re, a.im), re = Math.sqrt((r + a.re) / 2), im = Math.sqrt((r - a.re) / 2);
        return Val.cx(re, a.im < 0 ? -im : im);
    }

    /** The text of a function's first argument, up to the comma at the same depth. */
    private String rawArg() {
        int depth = 0, start = i;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '(' || isFn(ch)) depth++;
            else if (ch == ')') {
                if (depth == 0) break;
                depth--;
            } else if (ch == ',' && depth == 0) break;
            i++;
        }
        if (start == i) throw syntax();
        return s.substring(start, i);
    }

    /** Simpson's rule at two step sizes, then Richardson extrapolation. */
    private static double integrate(Function f, double a, double b) {
        if (a == b) return 0;
        double[] s1 = simpson(f, a, b, 500), s2 = simpson(f, a, b, 1000);
        double v = s2[0] + (s2[0] - s1[0]) / 15;
        if (Double.isNaN(v) || Double.isInfinite(v)) throw Val.math();
        // Where the parts above and below the axis cancel out, as in sin X over a whole turn, only rounding is left.
        return Math.abs(v) < 1e-12 * s2[1] ? 0 : v;
    }

    /** {the integral, the integral of |f|}. */
    private static double[] simpson(Function f, double a, double b, int n) {
        double h = (b - a) / n, total = 0, size = 0;
        for (int k = 0; k <= n; k++) {
            double y = f.at(k == n ? b : a + k * h) * (k == 0 || k == n ? 1 : k % 2 == 1 ? 4 : 2);
            total += y;
            size += Math.abs(y);
        }
        return new double[]{total * h / 3, size * Math.abs(h) / 3};
    }

    private static double derivative(Function f, double x) {
        double h = 1e-3 * Math.max(1, Math.abs(x));
        double up = f.at(x + h), down = f.at(x - h);
        double d1 = (up - down) / (2 * h);
        double d2 = (f.at(x + h / 2) - f.at(x - h / 2)) / h;
        double v = (4 * d2 - d1) / 3;
        if (Double.isNaN(v) || Double.isInfinite(v)) throw Val.math();
        double rounding = 4e-14 * Math.max(Math.abs(up), Math.abs(down)) / h;
        return Math.abs(v) < rounding ? 0 : v;
    }

    private double number() {
        int start = i;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        if (start == i) throw syntax();
        double v;
        try {
            v = Double.parseDouble(s.substring(start, i));
        } catch (NumberFormatException e) {
            throw syntax();
        }
        if (eat(EXP10)) { // 3ᴇ5 = 3 × 10^5
            boolean neg = eat(MINUS) || eat('-');
            int es = i;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            if (es == i) throw syntax();
            if (i - es > 2) throw syntax();
            int exp = Integer.parseInt(s.substring(es, i));
            v = Double.parseDouble(s.substring(start, es - (neg ? 2 : 1)) + "E" + (neg ? "-" : "") + exp);
        }
        return v;
    }

    /** Rnd(: the value rounded to what the display shows. */
    private double round(double x) {
        java.math.BigDecimal b = new java.math.BigDecimal(x);
        if (env.fmt == FIX) return b.setScale(env.digits, java.math.RoundingMode.HALF_UP).doubleValue();
        int sig = env.fmt == SCI && env.digits != 0 ? env.digits : 10;
        return b.round(new java.math.MathContext(sig)).doubleValue();
    }

    /** An angle in radians. Whole turns come off first, in its own unit, where that is exact. */
    private double toRad(double a) {
        return env.angle == DEG ? Math.toRadians(Math.IEEEremainder(a, 360))
                : env.angle == GRA ? Math.IEEEremainder(a, 400) * Math.PI / 200 : a;
    }

    /** sin 180° and cos 90° are 0; what a computer finds there is rounding. A small angle does have a small sine. */
    private static double trig(double v, double angle) {
        return Math.abs(v) < 1e-12 && Math.abs(angle) > 1 ? 0 : v;
    }

    private double fromRad(double a) {
        return env.angle == DEG ? Math.toDegrees(a) : env.angle == GRA ? a * 200 / Math.PI : a;
    }

    private static double unit(double v) {
        if (Double.isNaN(v)) throw Val.math();
        return v;
    }

    static double fact(double n) {
        if (n < 0 || n != Math.floor(n) || n > 69) throw Val.math();
        double r = 1;
        for (int k = 2; k <= n; k++) r *= k;
        return r;
    }

    static double nPr(double n, double r) {
        if (n < 0 || r < 0 || r > n || n != Math.floor(n) || r != Math.floor(r) || n >= 1e10) throw Val.math();
        double v = 1;
        for (double k = n; k > n - r; k--) {
            v *= k;
            if (v >= 1e100) throw Val.math(); // also keeps a huge r from counting for minutes
        }
        return v;
    }

    /** As on the real one: possible while n!⁄r! or n!⁄(n−r)! stays under 10¹⁰⁰. */
    static double nCr(double n, double r) {
        double k = Math.min(r, n - r);
        if (r < 0) throw Val.math();
        double v = nPr(n, k) / fact(k);
        return v < 1e15 ? Math.rint(v) : v;
    }

    // ---------- SOLVE ----------

    /** Solves lhs = rhs (or expr = 0) for X from a first guess, like SHIFT SOLVE. Returns {X, L−R}. */
    static double[] solve(String input, Env env, char var, double guess) {
        String lin = MathText.linear(input);
        int eq = lin.indexOf(EQUALS);
        Function f = new Function(eq < 0 ? lin : "(" + lin.substring(0, eq) + ")−(" + lin.substring(eq + 1) + ")", env, var);
        double x = guess;
        for (int it = 0; it < 200; it++) {
            double fx = f.at(x);
            if (fx == 0) break;
            double h = 1e-6 * Math.max(1, Math.abs(x));
            double d = (f.at(x + h) - f.at(x - h)) / (2 * h);
            if (d == 0 || Double.isNaN(d)) {
                x += h * 100;
                continue;
            }
            double step = fx / d, nx = x - step;
            // Halve the step while it makes things worse.
            for (int k = 0; k < 30; k++) {
                double fn;
                try {
                    fn = f.at(nx);
                } catch (RuntimeException e) {
                    fn = Double.NaN;
                }
                if (!Double.isNaN(fn) && Math.abs(fn) <= Math.abs(fx)) break;
                step /= 2;
                nx = x - step;
            }
            if (Math.abs(nx - x) < 1e-15 * Math.max(1, Math.abs(x))) {
                x = nx;
                break;
            }
            x = nx;
        }
        double lr = f.at(x);
        // Near nothing is not enough where the whole equation is small: 10⁻⁹(X²+1) = 0 has no answer.
        double size = 0;
        for (double step : new double[]{1, -1, 0.37, -0.37}) size = Math.max(size, around(f, x, step)); // it may be 0 at some of them too
        if (Double.isNaN(x) || lr != 0 && Math.abs(lr) > 1e-6 * Math.min(Math.max(1, Math.abs(x)), size)) {
            throw new ArithmeticException("Can't Solve");
        }
        double whole = Math.rint(x);
        if (whole != 0 && Math.abs(x - whole) < 1e-10) x = whole;
        return new double[]{x, f.at(x)};
    }

    /** How large the function is a little away from x, 0 where it has no value. */
    private static double around(Function f, double x, double step) {
        try {
            return Math.abs(f.at(x + step * Math.max(1, Math.abs(x))));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ---------- Display ----------

    static final int NORM1 = 0, NORM2 = 1, FIX = 2, SCI = 3;

    /**
     * A number as the display shows it, under the SETUP number format. Large and small numbers get
     * ×10 with a raised exponent (or "×10^" when plain text is asked for).
     */
    static String format(double v, int fmt, int digits, boolean plain) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Math ERROR";
        if (fmt == FIX) {
            java.math.BigDecimal bd = new java.math.BigDecimal(v).setScale(digits, java.math.RoundingMode.HALF_UP);
            if (Math.abs(v) < 1e10) return minus(bd.toPlainString());
        }
        if (fmt == SCI) return sci(v, Math.max(1, digits == 0 ? 10 : digits), plain, false);
        if (v == 0) return "0";
        // Judged by what is shown: 9999999999.96 is 1×10¹⁰, and 0.03−0.02 is 0.01.
        java.math.BigDecimal bd = new java.math.BigDecimal(v).round(new java.math.MathContext(10));
        double a = bd.abs().doubleValue();
        double low = fmt == NORM1 ? 1e-2 : 1e-9;
        if (a >= 1e10 || a < low) return sci(v, 10, plain, true);
        String out = bd.stripTrailingZeros().toPlainString();
        return out.equals("-0") ? "0" : minus(out);
    }

    private static String sci(double v, int sig, boolean plain, boolean strip) {
        if (v == 0) {
            StringBuilder z = new StringBuilder("0");
            if (!strip && sig > 1) {
                z.append('.');
                for (int k = 1; k < sig; k++) z.append('0');
            }
            return z.toString();
        }
        java.math.BigDecimal bd = new java.math.BigDecimal(v).round(new java.math.MathContext(sig));
        int exp = bd.precision() - bd.scale() - 1;
        java.math.BigDecimal mant = bd.movePointLeft(exp);
        String m = strip ? mant.stripTrailingZeros().toPlainString() : mant.setScale(sig - 1, java.math.RoundingMode.HALF_UP).toPlainString();
        return minus(m) + (plain ? "×10^" + minus(String.valueOf(exp)) : "×10" + pow(minus(String.valueOf(exp))));
    }

    static String minus(String s) {
        return s.replace('-', MINUS);
    }

    /** The number written with the given power of ten: 1234 at 0 is 1234×10⁰. */
    static String formatEngAt(double v, int exp) {
        java.math.BigDecimal bd = new java.math.BigDecimal(v).movePointLeft(exp).round(new java.math.MathContext(10));
        return minus(bd.stripTrailingZeros().toPlainString()) + "×10" + pow(minus(String.valueOf(exp)));
    }

    /** Degrees, minutes, seconds: 1.5 → 1°30′0″. */
    static String formatDms(double v) {
        double a = Math.abs(v);
        long totalSec = Math.round(a * 3600 * 100);
        long d = totalSec / 360000, m = totalSec / 6000 % 60;
        double sec = (totalSec % 6000) / 100.0;
        String ss = sec == Math.floor(sec) ? String.valueOf((long) sec) : String.valueOf(sec);
        return (v < 0 ? "−" : "") + d + "°" + m + "′" + ss + "″";
    }

    /** {numerator, denominator} if the value is a fraction with a small denominator, else null. */
    static long[] toFraction(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 1e10) return null;
        if (v == Math.rint(v)) return null;
        long h0 = 0, h1 = 1, k0 = 1, k1 = 0;
        double x = Math.abs(v);
        for (int n = 0; n < 40; n++) {
            long a = (long) Math.floor(x);
            long h2 = a * h1 + h0, k2 = a * k1 + k0;
            if (k2 > 100000 || h2 > 1e10) break;
            h0 = h1;
            h1 = h2;
            k0 = k1;
            k1 = k2;
            if (Math.abs(Math.abs(v) - (double) h1 / k1) < 1e-12 * Math.abs(v)) {
                return new long[]{v < 0 ? -h1 : h1, k1};
            }
            double frac = x - a;
            if (frac < 1e-15) break;
            x = 1 / frac;
        }
        return null;
    }

    /**
     * The exact form the Math display uses: a fraction (improper, or mixed when {@code mixed}),
     * a√b⁄c when {@code surds}, or bπ⁄c when {@code pi}. Null when the value is none of these.
     */
    static String exact(double v, boolean mixed, boolean surds, boolean pi) {
        if (Math.abs(v - Math.rint(v)) < 1e-12 * Math.max(1, Math.abs(v)) && Math.abs(v) < 1e10) return null;
        long[] f = toFraction(v);
        // Like the real one: a fraction while numerator and denominator together fit in 10 digits.
        if (f != null && String.valueOf(Math.abs(f[0])).length() + String.valueOf(f[1]).length() <= 10) {
            return fraction(f[0], f[1], mixed, "");
        }
        if (pi) {
            long[] p = toFraction(v / Math.PI);
            if (p != null && p[1] <= 100 && Math.abs(p[0]) < 1000) return fraction(p[0], p[1], false, String.valueOf(PI));
            double q = v / Math.PI;
            if (Math.abs(q - Math.rint(q)) < 1e-12 && q != 0) {
                long k = Math.round(q);
                return (k < 0 ? "−" : "") + (Math.abs(k) == 1 ? "" : String.valueOf(Math.abs(k))) + PI;
            }
        }
        if (surds) {
            double sq = v * v;
            long[] g = toFraction(sq);
            long num, den;
            if (g != null) {
                num = Math.abs(g[0]);
                den = g[1];
            } else if (Math.rint(sq) > 0 && Math.abs(sq - Math.rint(sq)) < 1e-10 * Math.max(1, sq)) {
                num = Math.round(sq);
                den = 1;
            } else return surdSum(v);
            if (den > 1000 || num > 1_000_000) return surdSum(v);
            // v = √(num/den) = √(num·den)/den = k√m/den
            long inner = num * den, k = 1, m = inner;
            for (long p = 2; p * p <= m; p++) {
                while (m % (p * p) == 0) {
                    m /= p * p;
                    k *= p;
                }
            }
            if (m == 1 || m > 1000) return surdSum(v);
            long g2 = gcd(k, den);
            k /= g2;
            den /= g2;
            String top = (k == 1 ? "" : String.valueOf(k)) + MathText.sqrt(String.valueOf(m));
            String out = den == 1 ? top : MathText.frac(top, String.valueOf(den));
            return v < 0 ? "−" + out : out;
        }
        return null;
    }

    private static final int[] SQUARE_FREE = {2, 3, 5, 6, 7, 10, 11, 13, 14, 15, 17, 19, 21, 22, 23, 26, 29, 30};

    /** (p+q√r)⁄d, as the real calculator shows 1⁄2+3²+√2 = (19+2√2)⁄2. Null if the value is not of that form. */
    private static String surdSum(double v) {
        for (int d = 1; d <= 60; d++) {
            double vd = v * d;
            if (Math.abs(vd) > 1e5) return null;
            for (int r : SQUARE_FREE) {
                double root = Math.sqrt(r);
                for (int q = -30; q <= 30; q++) {
                    if (q == 0) continue;
                    double p = vd - q * root;
                    if (Math.abs(p) < 0.5 || Math.abs(p - Math.rint(p)) > 1e-10 * Math.max(1, Math.abs(vd))) continue;
                    long pi = Math.round(p);
                    boolean neg = pi < 0 && q < 0;
                    long pp = neg ? -pi : pi;
                    int qq = neg ? -q : q;
                    String sq = (Math.abs(qq) == 1 ? "" : String.valueOf(Math.abs(qq))) + MathText.sqrt(String.valueOf(r));
                    String top = (pp < 0 ? "−" + (-pp) : String.valueOf(pp)) + (qq < 0 ? "−" : "+") + sq;
                    String out = d == 1 ? top : MathText.frac(top, String.valueOf(d));
                    return neg ? "−" + (d == 1 ? "(" + out + ")" : out) : out;
                }
            }
        }
        return twoSurds(v);
    }

    /** (q√r+p√s)⁄d, larger root first, as in sin 15° = (√6−√2)⁄4. Null if the value is not of that form. */
    private static String twoSurds(double v) {
        for (int d = 1; d <= 12; d++) {
            double vd = v * d;
            if (Math.abs(vd) > 1e3) return null;
            for (int a = SQUARE_FREE.length - 1; a > 0; a--) {
                double ra = Math.sqrt(SQUARE_FREE[a]);
                for (int b = 0; b < a; b++) {
                    double rb = Math.sqrt(SQUARE_FREE[b]);
                    for (int q = -20; q <= 20; q++) {
                        if (q == 0) continue;
                        double p = (vd - q * ra) / rb;
                        if (Math.abs(p) < 0.5 || Math.abs(p) > 20 || Math.abs(p - Math.rint(p)) > 1e-11) continue;
                        String top = surd(q, SQUARE_FREE[a], false) + surd((int) Math.rint(p), SQUARE_FREE[b], true);
                        return d == 1 ? top : MathText.frac(top, String.valueOf(d));
                    }
                }
            }
        }
        return null;
    }

    private static String surd(int k, int root, boolean plus) {
        return (k < 0 ? "−" : plus ? "+" : "") + (Math.abs(k) == 1 ? "" : String.valueOf(Math.abs(k)))
                + MathText.sqrt(String.valueOf(root));
    }

    private static String fraction(long n, long d, boolean mixed, String suffix) {
        String sign = n < 0 ? "−" : "";
        n = Math.abs(n);
        if (mixed && n > d && suffix.isEmpty()) {
            return sign + MathText.mixed(String.valueOf(n / d), String.valueOf(n % d), String.valueOf(d));
        }
        return sign + MathText.frac(String.valueOf(n), String.valueOf(d)) + suffix; // π stands after: ⅔π
    }

    static long gcd(long a, long b) {
        a = Math.abs(a);
        b = Math.abs(b);
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a == 0 ? 1 : a;
    }
}
