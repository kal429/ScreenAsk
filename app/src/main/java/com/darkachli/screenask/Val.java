package com.darkachli.screenask;

/** A calculator value: a number (complex in CMPLX mode), a matrix (up to 3×3) or a vector (2 or 3). */
final class Val {
    final double re, im;
    final double[][] m;
    final double[] v;

    private Val(double re, double im, double[][] m, double[] v) {
        this.re = re;
        this.im = im;
        this.m = m;
        this.v = v;
    }

    static Val num(double re) {
        return new Val(re, 0, null, null);
    }

    static Val cx(double re, double im) {
        return new Val(re, im, null, null);
    }

    static Val mat(double[][] m) {
        return new Val(0, 0, m, null);
    }

    static Val vec(double[] v) {
        return new Val(0, 0, null, v);
    }

    boolean isNum() {
        return m == null && v == null;
    }

    boolean isReal() {
        return isNum() && im == 0;
    }

    static ArithmeticException math() {
        return new ArithmeticException("Math ERROR");
    }

    static ArithmeticException dim() {
        return new ArithmeticException("Dimension ERROR");
    }

    /** The real value; anything else is a Math ERROR. */
    double real() {
        if (!isNum()) throw math();
        if (Math.abs(im) > 1e-12 * Math.max(1, Math.abs(re))) throw math();
        return re;
    }

    /**
     * a + b. When two almost equal numbers are taken from each other, as in 0.1 + 0.2 − 0.3, all that is left is
     * rounding. The real calculator counts in decimals and shows 0 there.
     */
    static double sum(double a, double b) {
        double r = a + b;
        return Math.abs(r) < 4e-15 * Math.max(Math.abs(a), Math.abs(b)) ? 0 : r;
    }

    Val neg() {
        if (m != null) return mat(map(m, -1));
        if (v != null) return vec(scale(v, -1));
        return cx(-re, -im);
    }

    Val add(Val o) {
        return addSub(o, 1);
    }

    Val sub(Val o) {
        return addSub(o, -1);
    }

    private Val addSub(Val o, double sign) {
        if (isNum() && o.isNum()) return cx(sum(re, sign * o.re), sum(im, sign * o.im));
        if (m != null && o.m != null) {
            if (m.length != o.m.length || m[0].length != o.m[0].length) throw dim();
            double[][] r = new double[m.length][m[0].length];
            for (int i = 0; i < m.length; i++) for (int j = 0; j < m[0].length; j++) r[i][j] = sum(m[i][j], sign * o.m[i][j]);
            return mat(r);
        }
        if (v != null && o.v != null) {
            if (v.length != o.v.length) throw dim();
            double[] r = new double[v.length];
            for (int i = 0; i < v.length; i++) r[i] = sum(v[i], sign * o.v[i]);
            return vec(r);
        }
        throw dim();
    }

    Val mul(Val o) {
        if (isReal() && o.isReal()) return num(re * o.re);
        if (isNum() && o.isNum()) return cx(sum(re * o.re, -im * o.im), sum(re * o.im, im * o.re));
        if (isNum() && o.m != null) return mat(map(o.m, real()));
        if (m != null && o.isNum()) return mat(map(m, o.real()));
        if (isNum() && o.v != null) return vec(scale(o.v, real()));
        if (v != null && o.isNum()) return vec(scale(v, o.real()));
        if (m != null && o.m != null) {
            if (m[0].length != o.m.length) throw dim();
            double[][] r = new double[m.length][o.m[0].length];
            for (int i = 0; i < m.length; i++)
                for (int j = 0; j < o.m[0].length; j++)
                    for (int k = 0; k < o.m.length; k++) r[i][j] = sum(r[i][j], m[i][k] * o.m[k][j]);
            return mat(r);
        }
        if (v != null && o.v != null) { // × of two vectors is the cross product
            if (v.length != 3 || o.v.length != 3) throw dim();
            return vec(new double[]{sum(v[1] * o.v[2], -v[2] * o.v[1]), sum(v[2] * o.v[0], -v[0] * o.v[2]),
                    sum(v[0] * o.v[1], -v[1] * o.v[0])});
        }
        throw dim();
    }

    Val div(Val o) {
        if (!o.isNum()) throw math();
        if (o.re == 0 && o.im == 0) throw math();
        if (isReal() && o.isReal()) return num(re / o.re);
        if (!isNum()) return mul(num(1 / o.real()));
        double d = o.re * o.re + o.im * o.im;
        return cx(sum(re * o.re, im * o.im) / d, sum(im * o.re, -re * o.im) / d);
    }

    Val dot(Val o) {
        if (v == null || o.v == null) throw math();
        if (v.length != o.v.length) throw dim();
        double s = 0;
        for (int i = 0; i < v.length; i++) s = sum(s, v[i] * o.v[i]);
        return num(s);
    }

    Val abs() {
        if (v != null) return num(Math.sqrt(dot(this).re));
        if (m != null) {
            double[][] r = new double[m.length][m[0].length];
            for (int i = 0; i < m.length; i++) for (int j = 0; j < m[0].length; j++) r[i][j] = Math.abs(m[i][j]);
            return mat(r);
        }
        return num(Math.hypot(re, im));
    }

    double arg() {
        if (!isNum()) throw math();
        return Math.atan2(im, re);
    }

    Val conj() {
        if (!isNum()) throw math();
        return cx(re, -im);
    }

    /** Square, cube and powers: whole powers for matrices and complex numbers, any power for real numbers. */
    Val pow(Val e) {
        if (m != null) {
            double n = e.real();
            if (n != Math.floor(n) || n < 1 || n > 1000 || m.length != m[0].length) throw math();
            Val r = this;
            for (int k = 1; k < n; k++) r = r.mul(this);
            return r;
        }
        if (v != null) throw math();
        if (im == 0 && e.isReal()) {
            double b = re, x = e.re;
            if (b == 0 && x <= 0) throw math();
            if (b < 0 && x != Math.floor(x)) {
                // An odd root of a negative number, like (−8)^(1⁄3), as Casio does.
                double inv = 1 / x;
                if (Math.abs(inv - Math.rint(inv)) < 1e-9 && Math.rint(inv) % 2 != 0) return num(-Math.pow(-b, x));
                throw math();
            }
            return num(Math.pow(b, x));
        }
        double n = e.real();
        if (n != Math.floor(n) || Math.abs(n) > 1000) throw math();
        Val r = num(1), base = n < 0 ? num(1).div(this) : this;
        for (int k = 0; k < Math.abs(n); k++) r = r.mul(base);
        return r;
    }

    Val inverse() {
        if (m != null) {
            if (det() == 0) throw math();
            return mat(inv(m));
        }
        return num(1).div(this);
    }

    double det() {
        if (m == null) throw math();
        int n = m.length;
        if (n != m[0].length) throw dim();
        if (n == 1) return m[0][0];
        double d = n == 2 ? sum(m[0][0] * m[1][1], -m[0][1] * m[1][0])
                : sum(sum(m[0][0] * minor(1, 2), -m[0][1] * minor(0, 2)), m[0][2] * minor(0, 1));
        double size = 1;
        for (double[] row : m) {
            double most = 0;
            for (double x : row) most = Math.max(most, Math.abs(x));
            size *= most;
        }
        return Math.abs(d) < 1e-14 * size ? 0 : d; // the rows depend on each other
    }

    /** Of a 3×3 matrix: the determinant of rows 2 and 3 in columns a and b. */
    private double minor(int a, int b) {
        return sum(m[1][a] * m[2][b], -m[1][b] * m[2][a]);
    }

    Val trn() {
        if (m == null) throw math();
        double[][] r = new double[m[0].length][m.length];
        for (int i = 0; i < m.length; i++) for (int j = 0; j < m[0].length; j++) r[j][i] = m[i][j];
        return mat(r);
    }

    private static double[][] inv(double[][] a) {
        int n = a.length;
        double[][] w = new double[n][2 * n];
        for (int i = 0; i < n; i++) {
            System.arraycopy(a[i], 0, w[i], 0, n);
            w[i][n + i] = 1;
        }
        for (int c = 0; c < n; c++) {
            int p = c;
            for (int r = c + 1; r < n; r++) if (Math.abs(w[r][c]) > Math.abs(w[p][c])) p = r;
            if (w[p][c] == 0) throw math();
            double[] t = w[c];
            w[c] = w[p];
            w[p] = t;
            double d = w[c][c];
            for (int j = 0; j < 2 * n; j++) w[c][j] /= d;
            for (int r = 0; r < n; r++) {
                if (r == c) continue;
                double f = w[r][c];
                for (int j = 0; j < 2 * n; j++) w[r][j] = sum(w[r][j], -f * w[c][j]);
            }
        }
        double[][] out = new double[n][n];
        for (int i = 0; i < n; i++) System.arraycopy(w[i], n, out[i], 0, n);
        return out;
    }

    private static double[][] map(double[][] a, double f) {
        double[][] r = new double[a.length][a[0].length];
        for (int i = 0; i < a.length; i++) for (int j = 0; j < a[0].length; j++) r[i][j] = a[i][j] * f;
        return r;
    }

    private static double[] scale(double[] a, double f) {
        double[] r = new double[a.length];
        for (int i = 0; i < a.length; i++) r[i] = a[i] * f;
        return r;
    }
}
