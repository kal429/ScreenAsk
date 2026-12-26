package com.darkachli.screenask;

import static com.darkachli.screenask.MathText.*;

/**
 * BASE-N mode: whole numbers in decimal, hexadecimal, binary or octal, with + − × ÷ and the logic
 * operations and, or, xor, xnor, Not, Neg. Like the fx-991ES PLUS: 32-bit numbers, 16 bits in binary, and
 * the upper half of them negative: FFFFFFFF is −1.
 */
final class BaseN {

    static final int DEC = 10, HEX = 16, BIN = 2, OCT = 8;

    private final String s;
    private final int base;
    private final long ans;
    private int i;

    private BaseN(String s, int base, long ans) {
        this.s = s;
        this.base = base;
        this.ans = ans;
    }

    static long evaluate(String input, int base, long ans) {
        String in = input.trim();
        int open = 0;
        for (char c : in.toCharArray()) {
            if (c == '(' || c == NOT || c == NEG) open++;
            else if (c == ')') open--;
        }
        StringBuilder sb = new StringBuilder(in);
        while (open-- > 0) sb.append(')');
        BaseN b = new BaseN(sb.toString(), base, ans);
        long v = b.or();
        if (b.i != b.s.length()) throw Calc.syntax();
        return check(v, base);
    }

    /** A number that the base has no room for is a Math ERROR, also halfway through a calculation. */
    static long check(long v, int base) {
        long most = base == BIN ? 0x7FFF : 0x7FFFFFFF;
        if (v > most || v < -most - 1) throw Val.math();
        return v;
    }

    /** The value written in the base: binary in 16 digits, octal in 11, hexadecimal in 8. */
    static String format(long v, int base) {
        switch (base) {
            case BIN: return pad(Long.toBinaryString(v & 0xFFFF), 16);
            case OCT: return pad(Long.toOctalString(v & 0xFFFFFFFFL), 11);
            case HEX: return pad(Long.toHexString(v & 0xFFFFFFFFL).toUpperCase(), 8);
            default: return Calc.minus(String.valueOf(v));
        }
    }

    private static String pad(String t, int n) {
        StringBuilder sb = new StringBuilder();
        for (int k = t.length(); k < n; k++) sb.append('0');
        return sb.append(t).toString();
    }

    private boolean eat(char c) {
        if (i < s.length() && s.charAt(i) == c) {
            i++;
            return true;
        }
        return false;
    }

    // Order, lowest first: or / xor / xnor, and, + −, × ÷, unary.
    private long or() {
        long v = and();
        while (true) {
            if (eat(OR)) v = v | and();
            else if (eat(XOR)) v = v ^ and();
            else if (eat(XNOR)) v = ~(v ^ and());
            else return v;
        }
    }

    private long and() {
        long v = sum();
        while (eat(AND)) v = v & sum();
        return v;
    }

    private long sum() {
        long v = term();
        while (true) {
            if (eat('+')) v = check(v + term(), base);
            else if (eat(MINUS) || eat('-')) v = check(v - term(), base);
            else return v;
        }
    }

    private long term() {
        long v = unary();
        while (true) {
            if (eat(TIMES)) v = check(v * unary(), base);
            else if (eat(DIVIDE)) {
                long d = unary();
                if (d == 0) throw Val.math();
                v = check(v / d, base);
            } else return v;
        }
    }

    private long unary() {
        if (eat(MINUS) || eat('-')) return -unary();
        if (eat(NOT)) {
            long v = or();
            eat(')');
            return ~v;
        }
        if (eat(NEG)) {
            long v = or();
            eat(')');
            return -v;
        }
        if (eat('(')) {
            long v = or();
            if (!eat(')')) throw Calc.syntax();
            return v;
        }
        if (eat(ANS)) return ans;
        int b = base;
        if (eat(PRE_D)) b = DEC;
        else if (eat(PRE_H)) b = HEX;
        else if (eat(PRE_B)) b = BIN;
        else if (eat(PRE_O)) b = OCT;
        if (b != base && (eat(MINUS) || eat('-'))) return -literal(b);
        return literal(b);
    }

    /** A number as typed. In hexadecimal, binary and octal all bits can be typed, so the first one may be the sign. */
    private long literal(int b) {
        int start = i;
        long most = b == DEC ? 0x80000000L : base == BIN ? 0xFFFF : 0xFFFFFFFFL; // −2147483648 is typed as 2147483648
        long v = 0;
        while (i < s.length()) {
            int d = Character.digit(s.charAt(i), 16);
            if (d < 0 || d >= b) break;
            v = v * b + d;
            if (v > most) throw Val.math();
            i++;
        }
        if (start == i) throw Calc.syntax();
        return b == DEC ? v : base == BIN ? (short) v : (int) v;
    }
}
