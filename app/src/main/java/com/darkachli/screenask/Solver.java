package com.darkachli.screenask;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

/**
 * Equation solving for the calculator's EQN mode (like Casio's MODE → EQN). It counts in decimals, as the real one
 * does: 0.2² − 4×0.01 has to be exactly 0 there for X² − 0.2X + 0.01 = 0 to have one root and not two.
 */
final class Solver {

    private static final MathContext DIGITS = new MathContext(50);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private Solver() {
    }

    /**
     * Roots of a polynomial given its coefficients from the highest power down (degree 2 or 3). Each root is
     * {real, imaginary}: the real ones first, the largest of them first, like Casio. A double root is there twice.
     */
    static List<double[]> polyRoots(double[] c) {
        if (c[0] == 0) throw Val.math();
        BigDecimal[] x = new BigDecimal[c.length];
        boolean typed = true;
        for (int k = 0; k < c.length; k++) {
            x[k] = decimal(c[k]);
            typed &= isTyped(x[k]);
        }
        List<double[]> r = new ArrayList<>();
        if (c.length == 3) quadratic(x[0], x[1], x[2], typed, r);
        else cubic(x[0], x[1], x[2], x[3], typed, r);
        r.sort((p, q) -> {
            if ((p[1] == 0) != (q[1] == 0)) return p[1] == 0 ? -1 : 1;
            if (p[0] != q[0]) return Double.compare(q[0], p[0]);
            return Double.compare(q[1], p[1]);
        });
        return r;
    }

    private static void quadratic(BigDecimal a, BigDecimal b, BigDecimal c, boolean typed, List<double[]> out) {
        Sum disc = new Sum().add(1, b, b).add(-4, a, c);
        BigDecimal middle = b.negate().divide(a.multiply(TWO), DIGITS);
        BigDecimal reach = sqrt(disc.total.abs()).divide(a.abs().multiply(TWO), DIGITS);
        if (disc.isZero(typed)) twice(out, middle);
        else two(out, middle, reach, disc.total.signum() > 0);
    }

    private static void cubic(BigDecimal a, BigDecimal b, BigDecimal c, BigDecimal d, boolean typed, List<double[]> out) {
        if (d.signum() == 0) {
            quadratic(a, b, c, typed, out);
            real(out, BigDecimal.ZERO);
            return;
        }
        Sum disc = new Sum().add(18, a, b, c, d).add(-4, b, b, b, d).add(1, b, b, c, c).add(-4, a, c, c, c).add(-27, a, a, d, d);
        if (disc.isZero(typed)) { // roots that fall together
            Sum turn = new Sum().add(1, b, b).add(-3, a, c);
            if (turn.isZero(typed)) {
                BigDecimal x = b.negate().divide(a.multiply(BigDecimal.valueOf(3)), DIGITS);
                twice(out, x);
                real(out, x);
            } else {
                twice(out, new Sum().add(9, a, d).add(-1, b, c).total.divide(turn.total.multiply(TWO), DIGITS));
                real(out, new Sum().add(4, a, b, c).add(-9, a, a, d).add(-1, b, b, b).total.divide(a.multiply(turn.total), DIGITS));
            }
            return;
        }
        BigDecimal x = realRoot(a, b, c, d);
        real(out, x);
        // The other two are the roots of what is left: x² − s·x + n.
        BigDecimal s = b.divide(a, DIGITS).negate().subtract(x);
        if (s.abs().compareTo(x.abs().movePointLeft(40)) < 0) s = BigDecimal.ZERO; // what the last halving left
        BigDecimal n = c.divide(a, DIGITS).subtract(x.multiply(s, DIGITS));
        BigDecimal middle = s.divide(TWO, DIGITS);
        two(out, middle, sqrt(middle.multiply(middle, DIGITS).subtract(n).abs()), disc.total.signum() > 0);
    }

    /** One real root, which a cubic always has: between two places where it has different signs, halved until it is found. */
    private static BigDecimal realRoot(BigDecimal a, BigDecimal b, BigDecimal c, BigDecimal d) {
        double p = Math.abs(b.divide(a, DIGITS).doubleValue()), q = Math.abs(c.divide(a, DIGITS).doubleValue()),
                r = Math.abs(d.divide(a, DIGITS).doubleValue());
        BigDecimal high = new BigDecimal(2.1 * Math.max(p, Math.max(Math.sqrt(q), Math.cbrt(r)))), low = high.negate(); // no root lies beyond
        for (int k = 0; k < 160; k++) {
            BigDecimal mid = low.add(high).divide(TWO, DIGITS);
            BigDecimal y = a.multiply(mid, DIGITS).add(b).multiply(mid, DIGITS).add(c).multiply(mid, DIGITS).add(d);
            if (y.signum() == 0) return mid;
            if (y.signum() == a.signum()) high = mid;
            else low = mid;
        }
        return low.add(high).divide(TWO, DIGITS);
    }

    /**
     * Solves a linear system given the augmented matrix rows {a1, a2, ..., c}, for two or three unknowns
     * (Cramer's rule). Returns null when there is no single solution.
     */
    static double[] linear(double[][] m) {
        int n = m.length;
        BigDecimal[][] a = new BigDecimal[n][n + 1];
        boolean typed = true;
        for (int r = 0; r < n; r++) {
            for (int k = 0; k <= n; k++) {
                a[r][k] = decimal(m[r][k]);
                typed &= isTyped(a[r][k]);
            }
        }
        Sum all = determinant(a, -1);
        if (all.isZero(typed)) return null;
        double[] x = new double[n];
        for (int k = 0; k < n; k++) {
            Sum one = determinant(a, k);
            x[k] = one.isZero(typed) ? 0 : tidy(one.total.divide(all.total, DIGITS));
        }
        return x;
    }

    /** The determinant of the left part, with the right side in place of column {@code swap} if that is not −1. */
    private static Sum determinant(BigDecimal[][] a, int swap) {
        int n = a.length, x = swap == 0 ? n : 0, y = swap == 1 ? n : 1, z = swap == 2 ? n : 2;
        if (n == 2) return new Sum().add(1, a[0][x], a[1][y]).add(-1, a[0][y], a[1][x]);
        return new Sum().add(1, a[0][x], a[1][y], a[2][z]).add(1, a[0][y], a[1][z], a[2][x]).add(1, a[0][z], a[1][x], a[2][y])
                .add(-1, a[0][z], a[1][y], a[2][x]).add(-1, a[0][y], a[1][x], a[2][z]).add(-1, a[0][x], a[1][z], a[2][y]);
    }

    // ---------- Decimals ----------

    /** A sum of products without any rounding. */
    private static final class Sum {
        BigDecimal total = BigDecimal.ZERO;
        private BigDecimal most = BigDecimal.ZERO; // the largest product

        Sum add(int times, BigDecimal... factors) {
            BigDecimal p = BigDecimal.valueOf(times);
            for (BigDecimal f : factors) p = p.multiply(f);
            total = total.add(p);
            most = most.max(p.abs());
            return this;
        }

        /** Numbers as they were typed have to cancel out exactly. After a calculation such as 1÷3 they cannot, but nearly. */
        boolean isZero(boolean typed) {
            return total.signum() == 0 || !typed && total.abs().compareTo(most.movePointLeft(14)) < 0;
        }
    }

    /** The number as it was typed: 0.1, not the nearest one a computer has for it. */
    private static BigDecimal decimal(double v) {
        return new BigDecimal(Double.toString(v)).stripTrailingZeros();
    }

    private static boolean isTyped(BigDecimal v) {
        return v.precision() <= 14;
    }

    private static BigDecimal sqrt(BigDecimal v) {
        if (v.signum() == 0) return v;
        // Near 1 first, where a double can start it, then two steps of Newton's method: 16, 32, 64 digits.
        int half = (v.precision() - v.scale()) / 2;
        BigDecimal m = v.movePointLeft(2 * half), x = new BigDecimal(Math.sqrt(m.doubleValue()));
        for (int k = 0; k < 2; k++) x = x.add(m.divide(x, DIGITS)).divide(TWO, DIGITS);
        return x.movePointRight(half);
    }

    private static void twice(List<double[]> r, BigDecimal x) {
        real(r, x);
        real(r, x);
    }

    /** middle ± reach, or middle ± reach·i. */
    private static void two(List<double[]> r, BigDecimal middle, BigDecimal reach, boolean areReal) {
        if (areReal) {
            real(r, middle.add(reach));
            real(r, middle.subtract(reach));
        } else {
            r.add(new double[]{tidy(middle), tidy(reach)});
            r.add(new double[]{tidy(middle), -tidy(reach)});
        }
    }

    private static void real(List<double[]> r, BigDecimal x) {
        r.add(new double[]{tidy(x), 0});
    }

    /** To 14 digits, more than the display shows. */
    private static double tidy(BigDecimal v) {
        return v.round(new MathContext(14)).doubleValue();
    }
}
