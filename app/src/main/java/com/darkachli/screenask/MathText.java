package com.darkachli.screenask;

/**
 * The calculator's input text. Like the fx-991ES PLUS in Math mode, the input is a row of keys pressed:
 * digits and operators are ordinary characters, every function key is ONE character (so DEL removes
 * "sin(" in one go), and the two-dimensional keys (fraction, power, root, ∫ …) are templates:
 * an opening character, slots separated by SEP, then END. The cursor is an index into this text.
 */
final class MathText {

    private MathText() {
    }

    // ---------- Templates ----------
    static final char FRAC = '';   // numerator, denominator
    static final char MIXED = '';  // whole, numerator, denominator
    static final char POW = '';    // exponent (the base is what comes before)
    static final char SQRT = '';   // radicand
    static final char ROOT = '';   // index, radicand
    static final char LOGB = '';   // base, value
    static final char INTEG = '';  // f(X), lower, upper
    static final char DIFF = '';   // f(X), at X =
    static final char SUM = '';    // f(X), from, to
    static final char ABS = '';    // value
    static final char MAT = '';    // results only: MAT, rows, cols, then rows×cols slots
    static final char SEP = '';
    static final char END = '';

    static boolean isOpen(char c) {
        return c >= FRAC && c <= MAT;
    }

    static boolean isMarker(char c) {
        return isOpen(c) || c == SEP || c == END;
    }

    static int slots(char open) {
        switch (open) {
            case FRAC:
            case ROOT:
            case LOGB:
            case DIFF:
                return 2;
            case MIXED:
            case INTEG:
            case SUM:
                return 3;
            default:
                return 1;
        }
    }

    /** An empty template, e.g. FRAC SEP END. */
    static String template(char open) {
        StringBuilder sb = new StringBuilder().append(open);
        for (int k = 1; k < slots(open); k++) sb.append(SEP);
        return sb.append(END).toString();
    }

    // ---------- One-character keys that open a bracket ----------
    static final char SIN = '', COS = '', TAN = '', ASIN = '', ACOS = '',
            ATAN = '', SINH = '', COSH = '', TANH = '', ASINH = '', ACOSH = '',
            ATANH = '', LN = '', LOG = '', POL = '', REC = '', RANINT = '',
            ARG = '', CONJ = '', DET = '', TRN = '', NOT = '', NEG = '',
            DIST_P = '', DIST_Q = '', DIST_R = '', ABS_F = '', SQRT_F = '',
            CBRT = '', INTEG_F = '', DIFF_F = '', SUM_F = '', LOGB_F = '',
            MIX_F = '', ROOT_OP = '';

    // ---------- One-character keys without a bracket ----------
    static final char ANS = '', RAN = '', IMAG = '', ANGLE = '', TO_POLAR = '',
            TO_RECT = '', MAT_A = '', MAT_B = '', MAT_C = '', MAT_ANS = '',
            VCT_A = '', VCT_B = '', VCT_C = '', VCT_ANS = '', DOT = '',
            AND = '', OR = '', XOR = '', XNOR = '', PRE_D = '', PRE_H = '',
            PRE_B = '', PRE_O = '', DEG_U = '', RAD_U = '', GRA_U = '',
            TO_T = '', XHAT = '', YHAT = '', XHAT1 = '', XHAT2 = '', INV = '',
            COLON = ':', EQUALS = '=', DMS = '°', EXP10 = 'ᴇ', NCR = 'ℂ', NPR = 'ℙ', PI = 'π', EULER = 'e',
            SQUARE = '²', CUBE = '³', FACTORIAL = '!', PERCENT = '%', MINUS = '−', TIMES = '×', DIVIDE = '÷';

    /** Statistics values (STAT menu), each one character from STAT0. */
    static final char STAT0 = '';
    static final String[] STAT_NAMES = {"n", "x̄", "σx", "sx", "ȳ", "σy", "sy", "Σx²", "Σx", "Σy²", "Σy", "Σxy",
            "Σx³", "Σx²y", "Σx⁴", "minX", "maxX", "minY", "maxY", "A", "B", "C", "r"};
    /** Scientific constants 01–40 (SHIFT 7) from CONST0, unit conversions 01–40 (SHIFT 8) from CONV0. */
    static final char CONST0 = '', CONV0 = '';

    static boolean isStat(char c) {
        return c >= STAT0 && c < STAT0 + STAT_NAMES.length;
    }

    static boolean isConst(char c) {
        return c >= CONST0 && c < CONST0 + CalcData.CONSTS.length;
    }

    static boolean isConv(char c) {
        return c >= CONV0 && c < CONV0 + CalcData.CONVS.length;
    }

    /** How one character looks on the display. */
    static String display(char c) {
        switch (c) {
            case SIN: return "sin(";
            case COS: return "cos(";
            case TAN: return "tan(";
            case ASIN: return "sin⁻¹(";
            case ACOS: return "cos⁻¹(";
            case ATAN: return "tan⁻¹(";
            case SINH: return "sinh(";
            case COSH: return "cosh(";
            case TANH: return "tanh(";
            case ASINH: return "sinh⁻¹(";
            case ACOSH: return "cosh⁻¹(";
            case ATANH: return "tanh⁻¹(";
            case LN: return "ln(";
            case LOG: return "log(";
            case POL: return "Pol(";
            case REC: return "Rec(";
            case RANINT: return "RanInt#(";
            case ARG: return "arg(";
            case CONJ: return "Conjg(";
            case DET: return "det(";
            case TRN: return "Trn(";
            case NOT: return "Not(";
            case NEG: return "Neg(";
            case DIST_P: return "P(";
            case DIST_Q: return "Q(";
            case DIST_R: return "R(";
            case ABS_F: return "Abs(";
            case SQRT_F: return "√(";
            case CBRT: return "∛(";
            case ANS: return "Ans";
            case RAN: return "Ran#";
            case IMAG: return "i";
            case ANGLE: return "∠";
            case TO_POLAR: return "▶︎r∠θ";
            case TO_RECT: return "▶︎a+bi";
            case MAT_A: return "MatA";
            case MAT_B: return "MatB";
            case MAT_C: return "MatC";
            case MAT_ANS: return "MatAns";
            case VCT_A: return "VctA";
            case VCT_B: return "VctB";
            case VCT_C: return "VctC";
            case VCT_ANS: return "VctAns";
            case DOT: return "•";
            case AND: return " and ";
            case OR: return " or ";
            case XOR: return " xor ";
            case XNOR: return " xnor ";
            case PRE_D: return "d";
            case PRE_H: return "h";
            case PRE_B: return "b";
            case PRE_O: return "o";
            case DEG_U: return "°";
            case RAD_U: return "ʳ";
            case GRA_U: return "ᵍ";
            case TO_T: return "▶︎t";
            case XHAT: return "x̂";
            case YHAT: return "ŷ";
            case XHAT1: return "x̂₁";
            case XHAT2: return "x̂₂";
            case INV: return "⁻¹";
            case EXP10: return "×₁₀";
            case NCR: return "C";
            case NPR: return "P";
            case DMS: return "°";
            default:
                if (isStat(c)) return STAT_NAMES[c - STAT0];
                if (isConst(c)) return CalcData.CONSTS[c - CONST0].symbol;
                if (isConv(c)) return CalcData.CONVS[c - CONV0].symbol;
                return String.valueOf(c);
        }
    }

    // ---------- Structure ----------

    /** Index of the END that closes the template opened at {@code open}. */
    static int closeOf(CharSequence s, int open) {
        int depth = 0;
        for (int k = open; k < s.length(); k++) {
            char c = s.charAt(k);
            if (isOpen(c)) depth++;
            else if (c == END && --depth == 0) return k;
        }
        return s.length();
    }

    /** Index of the template opening that encloses position {@code pos}, or −1 at the top level. */
    static int enclosingOpen(CharSequence s, int pos) {
        int depth = 0;
        for (int k = pos - 1; k >= 0; k--) {
            char c = s.charAt(k);
            if (c == END) depth++;
            else if (isOpen(c)) {
                if (depth == 0) return k;
                depth--;
            }
        }
        return -1;
    }

    /** The slot boundaries of the template at {@code open}: start index of each slot plus the END index. */
    static int[] slotBounds(CharSequence s, int open) {
        int n = slots(s.charAt(open));
        int[] b = new int[n + 1];
        b[0] = open + 1;
        int depth = 0, slot = 1;
        for (int k = open + 1; k < s.length(); k++) {
            char c = s.charAt(k);
            if (isOpen(c)) depth++;
            else if (c == END) {
                if (depth == 0) {
                    b[n] = k;
                    break;
                }
                depth--;
            } else if (c == SEP && depth == 0 && slot < n) {
                b[slot++] = k + 1;
            }
        }
        return b;
    }

    /** True if every slot of the template at {@code open} is empty. */
    static boolean isEmptyTemplate(CharSequence s, int open) {
        return closeOf(s, open) == open + slots(s.charAt(open));
    }

    // ---------- To the engine ----------

    /** Rewrites templates as one-line function calls the engine reads, e.g. FRAC 1 SEP 2 END → ((1)÷(2)). */
    static String linear(CharSequence s) {
        StringBuilder out = new StringBuilder();
        linear(s, 0, s.length(), out);
        return out.toString();
    }

    private static void linear(CharSequence s, int from, int to, StringBuilder out) {
        int k = from;
        while (k < to) {
            char c = s.charAt(k);
            if (!isOpen(c)) {
                out.append(c);
                k++;
                continue;
            }
            int[] b = slotBounds(s, k);
            String[] a = new String[b.length - 1];
            for (int j = 0; j < a.length; j++) {
                StringBuilder sb = new StringBuilder();
                int end = j + 1 < a.length ? b[j + 1] - 1 : b[a.length];
                linear(s, b[j], end, sb);
                if (sb.length() == 0) throw new IllegalArgumentException("Syntax ERROR");
                a[j] = sb.toString();
            }
            switch (c) {
                case FRAC:
                    out.append("((").append(a[0]).append(")÷(").append(a[1]).append("))");
                    break;
                case MIXED:
                    out.append(MIX_F).append(a[0]).append(',').append(a[1]).append(',').append(a[2]).append(')');
                    break;
                case POW:
                    out.append("^(").append(a[0]).append(')');
                    break;
                case SQRT:
                    out.append(SQRT_F).append(a[0]).append(')');
                    break;
                case ROOT:
                    out.append('(').append(a[0]).append(')').append(ROOT_OP).append(a[1]).append(')');
                    break;
                case LOGB:
                    out.append(LOGB_F).append(a[0]).append(',').append(a[1]).append(')');
                    break;
                case INTEG:
                    out.append(INTEG_F).append(a[0]).append(',').append(a[1]).append(',').append(a[2]).append(')');
                    break;
                case DIFF:
                    out.append(DIFF_F).append(a[0]).append(',').append(a[1]).append(')');
                    break;
                case SUM:
                    out.append(SUM_F).append(a[0]).append(',').append(a[1]).append(',').append(a[2]).append(')');
                    break;
                case ABS:
                    out.append(ABS_F).append(a[0]).append(')');
                    break;
                default:
                    throw new IllegalArgumentException("Syntax ERROR");
            }
            k = b[b.length - 1] + 1;
        }
    }

    // ---------- Building result text ----------

    static String frac(String num, String den) {
        return FRAC + num + SEP + den + END;
    }

    static String pow(String exp) {
        return POW + exp + END;
    }

    static String sqrt(String x) {
        return SQRT + x + END;
    }

    static String mixed(String w, String n, String d) {
        return MIXED + w + SEP + n + SEP + d + END;
    }

    static String matrix(String[][] cells) {
        StringBuilder sb = new StringBuilder().append(MAT).append((char) cells.length).append((char) cells[0].length);
        for (int r = 0; r < cells.length; r++) {
            for (int c = 0; c < cells[0].length; c++) {
                if (r + c > 0) sb.append(SEP);
                sb.append(cells[r][c]);
            }
        }
        return sb.append(END).toString();
    }
}
