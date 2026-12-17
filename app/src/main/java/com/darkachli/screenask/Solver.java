package com.darkachli.screenask;

import java.util.ArrayList;
import java.util.List;

/** Equation solving for the calculator's EQN mode (like Casio's MODE → EQN). */
final class Solver {

    private Solver() {
    }

    /**
     * Roots of a polynomial given its coefficients from the highest power down (degree 2 or 3).
     * Each root is {real, imaginary}. Uses the Durand–Kerner method, then polishes and cleans.
     */
    static List<double[]> polyRoots(double[] c) {
        int n = c.length - 1;
        if (c[0] == 0) throw new ArithmeticException("Math ERROR");
        double[] a = new double[n + 1];
        for (int k = 0; k <= n; k++) a[k] = c[k] / c[0];

        // Quadratic: exact formula
        if (n == 2) {
            double b = a[1], cc = a[2], d = b * b - 4 * cc;
            List<double[]> r = new ArrayList<>();
            if (d >= 0) {
                double sq = Math.sqrt(d);
                // Numerically stable form
                double q = -0.5 * (b + Math.copySign(sq, b));
                double x1 = q, x2 = q == 0 ? 0 : cc / q;
                if (q == 0) x1 = 0;
                r.add(new double[]{Calc.clean(Math.max(x1, x2)), 0});
                r.add(new double[]{Calc.clean(Math.min(x1, x2)), 0});
            } else {
                double re = -b / 2, im = Math.sqrt(-d) / 2;
                r.add(new double[]{Calc.clean(re), im});
                r.add(new double[]{Calc.clean(re), -im});
            }
            return r;
        }

        // Durand–Kerner for the cubic
        double[][] z = new double[n][2];
        for (int k = 0; k < n; k++) {
            double ang = 2 * Math.PI * k / n + 0.4;
            z[k][0] = 0.9 * Math.cos(ang);
            z[k][1] = 0.9 * Math.sin(ang);
        }
        for (int it = 0; it < 2000; it++) {
            double change = 0;
            for (int k = 0; k < n; k++) {
                double[] num = evalPoly(a, z[k]);
                double[] den = {1, 0};
                for (int j = 0; j < n; j++) {
                    if (j == k) continue;
                    den = mul(den, new double[]{z[k][0] - z[j][0], z[k][1] - z[j][1]});
                }
                double[] step = div(num, den);
                z[k][0] -= step[0];
                z[k][1] -= step[1];
                change = Math.max(change, Math.hypot(step[0], step[1]));
            }
            if (change < 1e-15) break;
        }
        List<double[]> r = new ArrayList<>();
        for (double[] root : z) {
            double re = root[0], im = root[1];
            if (Math.abs(im) < 1e-9 * Math.max(1, Math.abs(re))) im = 0;
            r.add(new double[]{Calc.clean(round12(re)), Calc.clean(round12(im))});
        }
        // Real roots first, largest first (like Casio)
        r.sort((p, q) -> {
            if ((p[1] == 0) != (q[1] == 0)) return p[1] == 0 ? -1 : 1;
            if (p[0] != q[0]) return Double.compare(q[0], p[0]);
            return Double.compare(q[1], p[1]);
        });
        return r;
    }

    private static double round12(double v) {
        if (v == 0) return 0;
        double scale = Math.pow(10, 11 - (int) Math.floor(Math.log10(Math.abs(v))));
        return Math.rint(v * scale) / scale;
    }

    private static double[] evalPoly(double[] a, double[] x) {
        double[] r = {a[0], 0};
        for (int k = 1; k < a.length; k++) {
            r = mul(r, x);
            r[0] += a[k];
        }
        return r;
    }

    private static double[] mul(double[] p, double[] q) {
        return new double[]{p[0] * q[0] - p[1] * q[1], p[0] * q[1] + p[1] * q[0]};
    }

    private static double[] div(double[] p, double[] q) {
        double d = q[0] * q[0] + q[1] * q[1];
        if (d == 0) return new double[]{0, 0};
        return new double[]{(p[0] * q[0] + p[1] * q[1]) / d, (p[1] * q[0] - p[0] * q[1]) / d};
    }

    /**
     * Solves a linear system given the augmented matrix rows {a1, a2, ..., c} (Gaussian elimination
     * with partial pivoting). Returns null when there is no single solution.
     */
    static double[] linear(double[][] m) {
        int n = m.length;
        double[][] a = new double[n][];
        for (int r = 0; r < n; r++) a[r] = m[r].clone();
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) piv = r;
            if (Math.abs(a[piv][col]) < 1e-12) return null;
            double[] t = a[col];
            a[col] = a[piv];
            a[piv] = t;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double f = a[r][col] / a[col][col];
                for (int k = col; k <= n; k++) a[r][k] -= f * a[col][k];
            }
        }
        double[] x = new double[n];
        for (int r = 0; r < n; r++) x[r] = Calc.clean(round12(a[r][n] / a[r][r]));
        return x;
    }

    /** A number for the Math display: an exact fraction or surd when it is one, otherwise decimal. */
    static String nice(double v) {
        String e = Calc.exact(v, false, true, false);
        return e != null ? e : Calc.format(v, Calc.NORM1, 0, false);
    }

    /** A complex root for the display: 2, or −1+1.414213562i */
    static String niceComplex(double[] z) {
        if (z[1] == 0) return nice(z[0]);
        String im = nice(Math.abs(z[1]));
        String sign = z[1] < 0 ? "−" : "+";
        String re = z[0] == 0 ? "" : nice(z[0]);
        if (re.isEmpty()) return (z[1] < 0 ? "−" : "") + im + "i";
        return re + sign + im + "i";
    }
}
