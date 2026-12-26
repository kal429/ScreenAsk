package com.darkachli.screenask;

import java.util.ArrayList;
import java.util.List;

/** STAT mode: the data table, sums, means, the 8 regression types of the fx-991ES PLUS, and the normal distribution. */
final class CalcStat {

    static final int ONE_VAR = 0, LINEAR = 1, QUAD = 2, LOG = 3, EXP = 4, AB_EXP = 5, POWER = 6, INVERSE = 7;

    int type = ONE_VAR;
    final List<double[]> rows = new ArrayList<>(); // {x, y, freq}

    boolean paired() {
        return type != ONE_VAR;
    }

    private double n, sx, sx2, sy, sy2, sxy, sx3, sx2y, sx4, minX, maxX, minY, maxY;

    private void sums() {
        n = sx = sx2 = sy = sy2 = sxy = sx3 = sx2y = sx4 = 0;
        minX = minY = Double.POSITIVE_INFINITY;
        maxX = maxY = Double.NEGATIVE_INFINITY;
        for (double[] r : rows) {
            double x = r[0], y = r[1], f = r[2];
            n += f;
            sx += f * x;
            sx2 += f * x * x;
            sy += f * y;
            sy2 += f * y * y;
            sxy += f * x * y;
            sx3 += f * x * x * x;
            sx2y += f * x * x * y;
            sx4 += f * x * x * x * x;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
    }

    /** The value of one STAT menu item, numbered as MathText.STAT_NAMES. */
    double value(int k) {
        sums();
        if (n <= 0) throw Val.math();
        switch (k) {
            case 0: return n;
            case 1: return sx / n;
            case 2: return population(sx, sx2);
            case 3: return sample(sx, sx2);
            case 4: needPaired(); return sy / n;
            case 5: needPaired(); return population(sy, sy2);
            case 6: needPaired(); return sample(sy, sy2);
            case 7: return sx2;
            case 8: return sx;
            case 9: needPaired(); return sy2;
            case 10: needPaired(); return sy;
            case 11: needPaired(); return sxy;
            case 12: return sx3;
            case 13: needPaired(); return sx2y;
            case 14: return sx4;
            case 15: return minX;
            case 16: return maxX;
            case 17: needPaired(); return minY;
            case 18: needPaired(); return maxY;
            case 19: return reg()[0];
            case 20: return reg()[1];
            case 21:
                if (type != QUAD) throw Val.math();
                return reg()[2];
            case 22:
                if (type == QUAD) throw Val.math();
                return reg()[3];
            default:
                throw Val.math();
        }
    }

    private void needPaired() {
        if (!paired()) throw Val.math();
    }

    private double sample(double s, double s2) {
        if (n <= 1) throw Val.math();
        return Math.sqrt(squares(s, s2) / (n - 1));
    }

    private double population(double s, double s2) {
        return Math.sqrt(squares(s, s2) / n);
    }

    /** The sum of the squared distances from the mean. Taken from whole sums, so numbers like 1000001, 1000002 keep their digits. */
    private double squares(double s, double s2) {
        return Math.max(0, Val.sum(s2, -s * s / n));
    }

    /** {A, B, C, r} of the current regression. */
    double[] reg() {
        needPaired();
        sums();
        if (type == QUAD) {
            double sXX = sx2 - sx * sx / n, sXY = sxy - sx * sy / n, sXX2 = sx3 - sx * sx2 / n,
                    sX2X2 = sx4 - sx2 * sx2 / n, sX2Y = sx2y - sx2 * sy / n;
            double d = sXX * sX2X2 - sXX2 * sXX2;
            if (d == 0) throw Val.math();
            double b = (sXY * sX2X2 - sX2Y * sXX2) / d, c = (sX2Y * sXX - sXY * sXX2) / d;
            double a = sy / n - b * sx / n - c * sx2 / n;
            return new double[]{a, b, c, Double.NaN};
        }
        // The other types are a straight line through transformed data.
        double tn = 0, tx = 0, tx2 = 0, ty = 0, ty2 = 0, txy = 0;
        for (double[] r : rows) {
            double x = r[0], y = r[1], f = r[2];
            if (type == LOG || type == POWER) {
                if (x <= 0) throw Val.math();
                x = Math.log(x);
            } else if (type == INVERSE) {
                if (x == 0) throw Val.math();
                x = 1 / x;
            }
            if (type == EXP || type == AB_EXP || type == POWER) {
                if (y <= 0) throw Val.math();
                y = Math.log(y);
            }
            tn += f;
            tx += f * x;
            tx2 += f * x * x;
            ty += f * y;
            ty2 += f * y * y;
            txy += f * x * y;
        }
        double den = tn * tx2 - tx * tx;
        if (den == 0) throw Val.math();
        double b = (tn * txy - tx * ty) / den, a = (ty - b * tx) / tn;
        double rden = Math.sqrt(den * (tn * ty2 - ty * ty));
        double r = rden == 0 ? Double.NaN : (tn * txy - tx * ty) / rden;
        if (type == EXP || type == POWER) a = Math.exp(a);
        if (type == AB_EXP) {
            a = Math.exp(a);
            b = Math.exp(b);
        }
        return new double[]{a, b, 0, r};
    }

    /** ŷ: the estimated y for an x. */
    double yHat(double x) {
        double[] k = reg();
        switch (type) {
            case QUAD: return k[0] + k[1] * x + k[2] * x * x;
            case LOG: return k[0] + k[1] * Math.log(x);
            case EXP: return k[0] * Math.exp(k[1] * x);
            case AB_EXP: return k[0] * Math.pow(k[1], x);
            case POWER: return k[0] * Math.pow(x, k[1]);
            case INVERSE: return k[0] + k[1] / x;
            default: return k[0] + k[1] * x;
        }
    }

    /** x̂ (which = 0), or x̂₁ / x̂₂ (which = 1 / 2) for the quadratic type. */
    double xHat(double y, int which) {
        double[] k = reg();
        double a = k[0], b = k[1], c = k[2];
        switch (type) {
            case QUAD: {
                if (which == 0) throw Val.math();
                double disc = b * b - 4 * c * (a - y);
                if (disc < 0 || c == 0) throw Val.math();
                return (-b + (which == 1 ? 1 : -1) * Math.sqrt(disc)) / (2 * c);
            }
            case LOG: return Math.exp((y - a) / b);
            case EXP: return Math.log(y / a) / b;
            case AB_EXP: return Math.log(y / a) / Math.log(b);
            case POWER: return Math.exp(Math.log(y / a) / b);
            case INVERSE: return b / (y - a);
            default: return (y - a) / b;
        }
    }

    /** ▶t: the normalised variate of x, using x̄ and σx. */
    double toT(double x) {
        double s = value(2);
        if (s == 0) throw Val.math();
        return (x - value(1)) / s;
    }

    /** P(t): area under the normal curve left of t; Q(t): from 0 to t; R(t): right of t. */
    static double dist(int which, double t) {
        double p = phi(t);
        if (which == 0) return p;
        if (which == 1) return Math.abs(p - 0.5);
        return 1 - p;
    }

    static double phi(double x) {
        return 0.5 * erfc(-x / Math.sqrt(2));
    }

    private static double erfc(double x) {
        if (x < 0) return 2 - erfc(-x);
        if (x < 3) { // series for erf
            double sum = x, term = x, x2 = x * x;
            for (int k = 1; k < 200; k++) {
                term *= -x2 / k;
                double add = term / (2 * k + 1);
                sum += add;
                if (Math.abs(add) < 1e-17) break;
            }
            return 1 - 2 / Math.sqrt(Math.PI) * sum;
        }
        // Continued fraction (Lentz) for erfc at large x.
        double tiny = 1e-300, f = x, c = x, d = 0;
        for (int k = 1; k < 300; k++) {
            double a = k / 2.0;
            d = x + a * d;
            d = d == 0 ? tiny : d;
            c = x + a / c;
            c = c == 0 ? tiny : c;
            d = 1 / d;
            double delta = c * d;
            f *= delta;
            if (Math.abs(delta - 1) < 1e-16) break;
        }
        return Math.exp(-x * x) / Math.sqrt(Math.PI) / f;
    }
}
