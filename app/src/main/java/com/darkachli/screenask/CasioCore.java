package com.darkachli.screenask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.darkachli.screenask.MathText.*;

/**
 * How the fx-991ES PLUS 2nd edition reacts to its keys: every menu, table and message is on the
 * calculator's own display and is worked with its own keys, as on the real one. This class has no
 * Android in it: {@link CalculatorActivity} passes the keys in and draws what the screen methods return.
 */
final class CasioCore {

    static final int COMP = 1, CMPLX = 2, STAT = 3, BASEN = 4, EQN = 5, MATRIX = 6, TABLE = 7, VECTOR = 8;

    /** What the display shows: a calculation, a menu or message, a table of values, or a SOLVE answer. */
    static final int CALC = 0, TEXT = 1, GRID = 2, SOLVED = 3;

    // ---------- Keys ----------

    /** A key: what is printed on it, its gold / red / blue labels, and what it does plain, after SHIFT and after ALPHA. */
    static final class Key {
        final String face, gold, red, blue, act, shiftAct, alphaAct;

        Key(String face, String gold, String red, String blue, String act, String shiftAct, String alphaAct) {
            this.face = face;
            this.gold = gold;
            this.red = red;
            this.blue = blue;
            this.act = act;
            this.shiftAct = shiftAct;
            this.alphaAct = alphaAct;
        }
    }

    private static final Map<String, Key> KEYS = new HashMap<>();

    private static void key(String id, String face, String gold, String red, String blue, String act, String shiftAct, String alphaAct) {
        KEYS.put(id, new Key(face, gold, red, blue, act, shiftAct, alphaAct));
    }

    static Key key(String id) {
        Key k = KEYS.get(id);
        if (k == null) throw new IllegalArgumentException(id);
        return k;
    }

    static {
        key("SHIFT", "SHIFT", "", "", "", "#shift", "", "");
        key("ALPHA", "ALPHA", "", "", "", "#alpha", "", "");
        key("MODE", "MODE", "", "", "", "#mode", "#setup", "");
        key("ON", "ON", "", "", "", "#on", "", "");
        key("UP", "", "", "", "", "#up", "", "");
        key("DOWN", "", "", "", "", "#down", "", "");
        key("LEFT", "", "", "", "", "#left", "", "");
        key("RIGHT", "", "", "", "", "#right", "", "");
        key("CALC", "CALC", "SOLVE", "=", "", "#calc", "#solve", "=");
        key("INT", "∫⫶■", "d/dx■", ":", "", template(INTEG), template(DIFF), ":");
        key("INV", "x⁻¹", "x!", "", "", s(INV), "!", "");
        key("LOGB", "log▿□", "Σ⫶■", "", "", template(LOGB), template(SUM), "");
        key("FRAC", "⅟", "■⅟", "", "", template(FRAC), template(MIXED), "");
        key("SQRT", "√■", "∛■", "", "", template(SQRT), ROOT + "3" + SEP + END, "");
        key("SQ", "x²", "x³", "", "DEC", "²", "³", "");
        key("POW", "x▴", "▴√□", "", "HEX", template(POW), template(ROOT), "");
        key("LOG", "log", "10▴", "", "BIN", s(MathText.LOG), "10" + template(POW), "");
        key("LN", "ln", "e▴", "", "OCT", s(LN), "e" + template(POW), "");
        key("NEG", "(−)", "∠", "A", "", "#neg", s(ANGLE), "A");
        key("DMS", "°′″", "←", "B", "", "#dms", "#dmsback", "B");
        key("HYP", "hyp", "Abs", "C", "", "#hyp", template(ABS), "C");
        key("SIN", "sin", "sin⁻¹", "D", "", s(SIN), s(ASIN), "D");
        key("COS", "cos", "cos⁻¹", "E", "", s(COS), s(ACOS), "E");
        key("TAN", "tan", "tan⁻¹", "F", "", s(TAN), s(ATAN), "F");
        key("RCL", "RCL", "STO", "", "", "#rcl", "#sto", "");
        key("ENG", "ENG", "←", "i", "", "#eng", "#engback", s(IMAG));
        key("(", "(", "%", "", "", "(", "%", "");
        key(")", ")", ",", "X", "", ")", ",", "X");
        key("SD", "S⇔D", "a b/c⇔d/c", "Y", "", "#sd", "#mixed", "Y");
        key("M+", "M+", "M−", "M", "", "#mplus", "#mminus", "M");
        key("7", "7", "CONST", "", "", "7", "#const", "");
        key("8", "8", "CONV", "", "", "8", "#conv", "");
        key("9", "9", "CLR", "", "", "9", "#clr", "");
        key("DEL", "DEL", "INS", "", "", "#del", "#ins", "");
        key("AC", "AC", "OFF", "", "", "#ac", "#off", "");
        key("4", "4", "MATRIX", "", "", "4", "#matrix", "");
        key("5", "5", "VECTOR", "", "", "5", "#vector", "");
        key("6", "6", "", "", "", "6", "", "");
        key("*", "×", "nPr", "", "", "×", s(NPR), "");
        key("/", "÷", "nCr", "", "", "÷", s(NCR), "");
        key("1", "1", "STAT", "", "", "1", "#stat", "");
        key("2", "2", "CMPLX", "", "", "2", "#cmplx", "");
        key("3", "3", "BASE", "", "", "3", "#base", "");
        key("+", "+", "Pol", "", "", "+", s(POL), "");
        key("-", "−", "Rec", "", "", "−", s(REC), "");
        key("0", "0", "Rnd", "", "", "0", s(RND), "");
        key(".", "•", "Ran#", "RanInt", "", ".", s(RAN), s(RANINT));
        key("EXP", "×10ˣ", "π", "e", "", s(EXP10), s(PI), s(EULER));
        key("ANS", "Ans", "DRG►", "", "", s(ANS), "#drg", "");
        key("=", "=", "", "", "", "#eq", "", "");
    }

    private static String s(char c) {
        return String.valueOf(c);
    }

    // ---------- State ----------

    final Calc.Env env = new Calc.Env();
    int mode = COMP;
    boolean mathIO = true, mathO = true, mixedFrac, polar, statFreq, comma;
    int fmt = Calc.NORM1, fmtDigits, contrast = 1;
    int base = BaseN.DEC;
    long baseAns;
    boolean shift, alpha, off;

    /** Text being typed, with its cursor. */
    static final class Line {
        final StringBuilder s = new StringBuilder();
        int cur;

        void set(String t, int at) {
            s.setLength(0);
            s.append(t);
            cur = Math.max(0, Math.min(at, s.length()));
        }

        void clear() {
            set("", 0);
        }

        boolean isEmpty() {
            return s.length() == 0;
        }
    }

    private final Line line = new Line();   // the calculation
    private final Line entry = new Line();  // a value typed at a prompt or into a table
    private boolean stoArmed, rclArmed, ins, overwrite;

    /** A finished calculation, kept for ▲ ▼. */
    private static final class Past {
        final String expr;
        final Calc.Result result;
        final long baseValue;

        Past(String expr, Calc.Result result, long baseValue) {
            this.expr = expr;
            this.result = result;
            this.baseValue = baseValue;
        }
    }

    private final List<Past> history = new ArrayList<>();
    private int shown = -1;        // which past calculation is on the display, −1 for none
    private boolean done;          // an answer is on the display
    private Calc.Result last;
    private String lastInput = "";
    private long lastBase;
    private boolean showExact, showMixed, showDms;
    private Integer engExp;
    private List<String> rest;     // statements after ":" still to run
    private Runnable again;        // = after a CALC or SOLVE answer asks for the values again

    private interface Pick {
        void at(int page, int n);
    }

    /** A menu, or a message when it has no items to pick. */
    private static final class Menu {
        final String title;
        final String[][] pages;
        final int columns;
        final Pick pick;
        boolean boxed;
        int page;

        Menu(String title, int columns, String[][] pages, Pick pick) {
            this.title = title;
            this.columns = columns;
            this.pages = pages;
            this.pick = pick;
        }
    }

    /** "Fix 0~9?", "CONSTANT Number 01~40?": digits typed at a question. */
    private static final class Ask {
        final String[] lines;
        final int digits, min, max;
        final Pick pick;
        String typed = "";

        Ask(String[] lines, int digits, int min, int max, Pick pick) {
            this.lines = lines;
            this.digits = digits;
            this.min = min;
            this.max = max;
            this.pick = pick;
        }
    }

    private static final class Message {
        final String[] lines;
        final Runnable yes; // null: only [AC] leaves it

        Message(String[] lines, Runnable yes) {
            this.lines = lines;
            this.yes = yes;
        }
    }

    private interface Give {
        void value(double v);
    }

    /** "X?", "Start?", "Solve for X": a value on the display that can be typed over. */
    private static final class Prompt {
        final String label;
        final double value;
        final Give give;

        Prompt(String label, double value, Give give) {
            this.label = label;
            this.value = value;
            this.give = give;
        }
    }

    private static final class Failure {
        final String message;
        final int pos;
        final Line at;

        Failure(String message, int pos, Line at) {
            this.message = message;
            this.pos = pos;
            this.at = at;
        }
    }

    private Menu menu;
    private Ask ask;
    private Message message;
    private Prompt prompt;
    private Failure failure;
    private boolean contrastOpen;

    // SOLVE answer
    private String solvedExpr;
    private char solvedVar;
    private double solvedX, solvedLr;

    // EQN answers
    private List<String> rootNames;
    private List<double[]> roots;
    private int rootAt;

    // ---------- Tables on the display ----------

    static final int G_EQN = 0, G_MAT = 1, G_VCT = 2, G_STAT = 3, G_TABLE = 4, G_ANS = 5;

    private int grid = -1;
    private int eqnType;               // 1..4 as in the EQN menu
    private double[][] cells;          // EQN, MATRIX, VECTOR, answers and TABLE
    private int gridSlot;              // which of MatA..C / VctA..C
    private int row, col;
    private String tableF = "";
    private double start = 1, end = 5, step = 1;

    // ==================== What the display shows ====================

    int screen() {
        if (menu != null || ask != null || message != null || failure != null || contrastOpen) return TEXT;
        if (prompt != null) return CALC;
        if (roots != null) return CALC;
        if (grid >= 0) return GRID;
        if (solvedExpr != null) return SOLVED;
        return CALC;
    }

    boolean math() {
        return mathIO && (mode == COMP || mode == CMPLX || mode == EQN || mode == TABLE);
    }

    boolean waitingInsert() {
        return ins;
    }

    /** The small marks along the top of the display. */
    List<String> marks() {
        List<String> m = new ArrayList<>();
        if (shift) m.add("S");
        if (alpha) m.add("A");
        Val mem = env.vars.get('M');
        if (mem != null && mem.isNum() && (mem.re != 0 || mem.im != 0)) m.add("M");
        if (stoArmed) m.add("STO");
        if (rclArmed) m.add("RCL");
        if (mode == STAT) m.add("STAT");
        if (mode == CMPLX) m.add("CMPLX");
        if (mode == MATRIX) m.add("MAT");
        if (mode == VECTOR) m.add("VCT");
        if (mode != BASEN) m.add(env.angle == Calc.DEG ? "D" : env.angle == Calc.RAD ? "R" : "G");
        if (mode != BASEN && fmt == Calc.FIX) m.add("FIX");
        if (mode != BASEN && fmt == Calc.SCI) m.add("SCI");
        if (math()) m.add("Math");
        if (canGo(1)) m.add("▼");
        if (canGo(-1)) m.add("▲");
        if (rest != null && !rest.isEmpty()) m.add("Disp");
        return m;
    }

    private boolean canGo(int dir) {
        if (menu != null) return dir > 0 ? menu.page < menu.pages.length - 1 : menu.page > 0;
        if (screen() == TEXT || prompt != null) return false;
        if (roots != null) return dir > 0 ? rootAt < roots.size() - 1 : rootAt > 0;
        if (grid >= 0 || solvedExpr != null) return false;
        if (dir > 0) return shown >= 0 && shown < history.size() - 1;
        return shown < 0 ? !history.isEmpty() : shown > 0 || (done && shown == history.size() - 1 && !browsing);
    }

    private boolean browsing; // the answer on the display was fetched with ▲ ▼

    /** Up to four lines for a menu or message; a tab separates the two columns. */
    String[] textLines() {
        if (failure != null) return new String[]{failure.message, "", "[AC]  :Cancel", "[◄][►]:Goto"};
        if (message != null) return message.lines;
        if (contrastOpen) return new String[]{"CONTRAST", "", "LIGHT\tDARK", " [◄]\t [►]"};
        if (ask != null) {
            if (ask.digits == 1) return ask.lines;
            String t = ask.typed;
            String[] out = Arrays.copyOf(ask.lines, 4);
            out[2] = "";
            out[3] = "\t[" + (t.isEmpty() ? "_" : t) + "_]";
            return out;
        }
        List<String> out = new ArrayList<>();
        if (menu.title != null) out.add(menu.title);
        String[] items = menu.pages[menu.page];
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < items.length; k++) {
            b.append(k % menu.columns == 0 ? "" : "\t").append(k + 1).append(':').append(items[k]);
            if (k % menu.columns == menu.columns - 1 || k == items.length - 1) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        return out.toArray(new String[0]);
    }

    /** MODE shows its numbers in dark boxes. */
    boolean boxedNumbers() {
        return failure == null && message == null && menu != null && menu.boxed;
    }

    String input() {
        if (prompt != null) return entry.isEmpty() ? prompt.label : commas(entry.s.toString());
        if (roots != null) return rootNames.get(rootAt) + "=";
        String t = done && shown >= 0 ? history.get(shown).expr : line.s.toString();
        if (rest != null && done) t = lastInput;
        return commas(mode == TABLE ? "f(X)=" + t : t);
    }

    int caret() {
        if (prompt != null) return entry.isEmpty() ? -1 : entry.cur;
        if (done || roots != null) return -1;
        return line.cur + (mode == TABLE ? 5 : 0);
    }

    String result() {
        if (prompt != null) return commas(Calc.format(prompt.value, fmt, fmtDigits, false));
        if (roots != null) return commas(rootText(roots.get(rootAt)));
        if (mode == BASEN) return BaseN.format(done ? lastBase : 0, base);
        if (!done) return math() ? "" : "0";
        return commas(answer());
    }

    /** "Dec", "Hex", "Bin" or "Oct" above the BASE-N answer. */
    String baseName() {
        if (mode != BASEN) return "";
        return base == BaseN.HEX ? "Hex" : base == BaseN.BIN ? "Bin" : base == BaseN.OCT ? "Oct" : "Dec";
    }

    String[] solvedLines() {
        return new String[]{commas(solvedExpr), solvedVar + "=", commas(Calc.format(solvedX, fmt, fmtDigits, false)),
                "L−R=", commas(Calc.format(solvedLr, fmt, fmtDigits, false))};
    }

    // ----- Table view -----

    /** The name in the corner: A, B, C or Ans for matrices and vectors. */
    String gridName() {
        if (grid == G_ANS) return "Ans";
        if (grid == G_MAT || grid == G_VCT) return String.valueOf((char) ('A' + gridSlot));
        return "";
    }

    /** Whether the table is drawn between square brackets (EQN, MATRIX, VECTOR) or lines (STAT, TABLE). */
    boolean gridBrackets() {
        return grid != G_STAT && grid != G_TABLE;
    }

    boolean gridRowNumbers() {
        return !gridBrackets() || (grid == G_EQN && gridRows() > 1);
    }

    String[] gridHeads() {
        switch (grid) {
            case G_EQN: return Arrays.copyOf(new String[]{"a", "b", "c", "d"}, gridCols());
            case G_TABLE: return new String[]{"X", "F(X)"};
            case G_STAT: {
                List<String> h = new ArrayList<>();
                h.add("X");
                if (env.stat.paired()) h.add("Y");
                if (statFreq) h.add("FREQ");
                return h.toArray(new String[0]);
            }
            default: return new String[0];
        }
    }

    int gridRows() {
        return grid == G_STAT ? env.stat.rows.size() + 1 : cells.length;
    }

    int gridCols() {
        return grid == G_STAT ? 1 + (env.stat.paired() ? 1 : 0) + (statFreq ? 1 : 0) : cells[0].length;
    }

    int gridRow() {
        return row;
    }

    int gridCol() {
        return col;
    }

    private int statIndex(int c) {
        return c == 0 ? 0 : c == 1 && env.stat.paired() ? 1 : 2;
    }

    private Double cell(int r, int c) {
        if (grid != G_STAT) return cells[r][c];
        return r < env.stat.rows.size() ? env.stat.rows.get(r)[statIndex(c)] : null;
    }

    /** A cell as the narrow columns show it. */
    String gridCell(int r, int c) {
        Double v = cell(r, c);
        if (v == null) return "";
        if (Double.isNaN(v)) return "ERROR";
        String t = Calc.format(v, Calc.NORM2, 0, false);
        if (display(t).length() > 7) {
            double a = Math.abs(v);
            t = a >= 1e-3 && a < 1e6 ? trim(v) : Calc.format(new java.math.BigDecimal(v)
                    .round(new java.math.MathContext(3)).doubleValue(), Calc.NORM2, 0, false);
        }
        return commas(t);
    }

    private static String trim(double v) {
        int whole = (int) Math.max(1, Math.floor(Math.log10(Math.abs(v))) + 1);
        java.math.BigDecimal b = new java.math.BigDecimal(v).setScale(Math.max(0, 5 - whole), java.math.RoundingMode.HALF_UP);
        return Calc.minus(b.signum() == 0 ? "0" : b.stripTrailingZeros().toPlainString());
    }

    private static String display(String t) {
        return t.replaceAll("[\\uE000-\\uE01F]", "");
    }

    /** The line under the table: the chosen cell in full, or what is being typed. */
    String gridValue() {
        if (!entry.isEmpty()) return commas(entry.s.toString());
        Double v = cell(row, col);
        if (v == null) return "";
        if (Double.isNaN(v)) return "ERROR";
        return commas(Calc.format(v, fmt, fmtDigits, false));
    }

    int gridCaret() {
        return entry.isEmpty() ? -1 : entry.cur;
    }

    // ==================== Keys ====================

    void press(String id) {
        press(key(id));
    }

    void press(Key k) {
        String a = shift && !k.shiftAct.isEmpty() ? k.shiftAct : alpha && !k.alphaAct.isEmpty() ? k.alphaAct : k.act;
        if (a.equals("#shift")) {
            shift = !shift;
            alpha = false;
            return;
        }
        if (a.equals("#alpha")) {
            alpha = !alpha;
            shift = false;
            return;
        }
        boolean plain = !shift && !alpha;
        shift = alpha = false;
        env.fmt = fmt;
        env.digits = fmtDigits;
        env.startClock();

        if (a.equals("#off")) {
            off = true;
            return;
        }
        if (a.equals("#on")) {
            closeAll();
            history.clear();
            clearLine();
            return;
        }
        if (failure != null) {
            failureKey(a);
            return;
        }
        if (message != null) {
            Message m = message;
            if (a.equals("#ac")) {
                message = null;
                if (m.yes == null) clearLine();
            } else if (a.equals("#eq") && m.yes != null) {
                message = null;
                m.yes.run();
            }
            return;
        }
        if (contrastOpen) {
            if (a.equals("#left")) contrast = Math.max(0, contrast - 1);
            else if (a.equals("#right")) contrast = Math.min(2, contrast + 1);
            else if (a.equals("#ac")) contrastOpen = false;
            return;
        }
        if (ask != null) {
            askKey(a);
            return;
        }
        if (menu != null) {
            menuKey(a);
            return;
        }
        if (stoArmed || rclArmed) {
            boolean sto = stoArmed;
            stoArmed = rclArmed = false;
            if (k.red.length() == 1 && Calc.VAR_NAMES.contains(k.red)) {
                if (sto) finishWith(STORE + k.red);
                else recall(k.red.charAt(0));
            } else if (a.equals("#ac")) {
                clearLine();
            }
            return;
        }
        if (a.equals("#mode")) {
            modeMenu();
            return;
        }
        if (a.equals("#setup")) {
            setupMenu();
            return;
        }
        if (mode == BASEN && plain && prompt == null) a = baseKey(k, a);
        if (prompt != null) promptKey(a);
        else if (roots != null) rootKey(a);
        else if (solvedExpr != null) solvedKey(a);
        else if (grid >= 0) gridKey(a);
        else calcScreenKey(a);
    }

    /** A tap in the calculation puts the cursor there. */
    void tapInput(int at) {
        if (screen() != CALC || roots != null || (prompt != null && entry.isEmpty())) return;
        Line l = prompt != null ? entry : line;
        if (prompt == null) {
            if (mode == TABLE) at -= 5;
            if (done) edit(0);
        }
        l.cur = Math.max(0, Math.min(at, l.s.length()));
        shift = alpha = false;
    }

    private void closeAll() {
        menu = null;
        ask = null;
        message = null;
        prompt = null;
        failure = null;
        contrastOpen = false;
        solvedExpr = null;
        roots = null;
        grid = -1;
        rest = null;
        again = null;
        stoArmed = rclArmed = false;
        entry.clear();
    }

    /** In BASE-N the blue keys pick the base and A–F type hexadecimal digits. */
    private String baseKey(Key k, String a) {
        switch (k.blue) {
            case "DEC": return "#dec";
            case "HEX": return "#hex";
            case "BIN": return "#bin";
            case "OCT": return "#oct";
            default: break;
        }
        if (k.red.length() == 1 && "ABCDEF".contains(k.red) && !k.face.equals("(−)")) return k.red;
        if (k.face.equals("(−)") && base == BaseN.HEX) return "A";
        if (a.equals(".") || a.equals(s(EXP10)) || isOpen(a.charAt(0))) return "";
        return a;
    }

    // ---------- The calculation line ----------

    private void calcScreenKey(String a) {
        switch (a) {
            case "":
                return;
            case "#ac":
                clearLine();
                return;
            case "#eq":
                equals();
                return;
            case "#del":
                if (!done) delete(line);
                return;
            case "#ins":
                if (done) return;
                if (math()) ins = !ins;
                else overwrite = !overwrite;
                return;
            case "#left":
            case "#right":
                if (done) edit(a.equals("#left") ? line.s.length() : 0);
                else move(line, a.equals("#left") ? -1 : 1);
                return;
            case "#up":
            case "#down":
                upDown(a.equals("#up") ? -1 : 1);
                return;
            case "#sd":
                if (done && last != null) {
                    showExact = !showExact || engExp != null || showDms;
                    engExp = null;
                    showDms = false;
                }
                return;
            case "#mixed":
                if (done && last != null) {
                    if (showExact) showMixed = !showMixed;
                    showExact = true;
                    engExp = null;
                    showDms = false;
                }
                return;
            case "#eng":
            case "#engback":
                eng(a.equals("#eng"));
                return;
            case "#dms":
                if (done && last != null && last.value.isReal()) {
                    showDms = !showDms;
                    engExp = null;
                    if (!showDms) showExact = false;
                } else insert(line, s(DMS), false);
                return;
            case "#dmsback":
                if (done && last != null) {
                    showDms = false;
                    showExact = false;
                }
                return;
            case "#rcl":
                rclArmed = true;
                return;
            case "#sto":
                if (mode != BASEN && mode != TABLE) stoArmed = true;
                return;
            case "#mplus":
            case "#mminus":
                if (mode != TABLE) finishWith(s(a.equals("#mplus") ? M_PLUS : M_MINUS));
                return;
            case "#calc":
                calcKey();
                return;
            case "#solve":
                solveKey();
                return;
            case "#dec":
            case "#hex":
            case "#bin":
            case "#oct":
                setBase(a);
                return;
            default:
                commonKey(a, line);
        }
    }

    /** Keys that work the same in the calculation and in a value being typed. */
    private void commonKey(String a, Line l) {
        switch (a) {
            case "#neg":
                insert(l, s(MINUS), false);
                break;
            case "#dms":
                insert(l, s(DMS), false);
                break;
            case "#hyp":
                if (mode != BASEN) choose(null, 2, new String[]{"sinh", "cosh", "tanh", "sinh⁻¹", "cosh⁻¹", "tanh⁻¹"},
                        SINH, COSH, TANH, ASINH, ACOSH, ATANH);
                break;
            case "#drg":
                if (mode != BASEN) choose(null, 2, new String[]{"°", "ʳ", "ᵍ"}, DEG_U, RAD_U, GRA_U);
                break;
            case "#const":
                if (mode != BASEN) ask = new Ask(new String[]{"CONSTANT", "Number 01~40?"}, 2, 1, 40,
                        (p, n) -> type(s((char) (CONST0 + n - 1))));
                break;
            case "#conv":
                if (mode != BASEN) ask = new Ask(new String[]{"CONVERSION", "Number 01~40?"}, 2, 1, 40,
                        (p, n) -> type(s((char) (CONV0 + n - 1))));
                break;
            case "#clr":
                clrMenu();
                break;
            case "#stat":
                if (mode == STAT) statMenu();
                break;
            case "#cmplx":
                if (mode == CMPLX) choose(null, 2, new String[]{"arg", "Conjg", "►r∠θ", "►a+bi"}, ARG, CONJ, TO_POLAR, TO_RECT);
                break;
            case "#base":
                if (mode == BASEN) menu = new Menu(null, 2, new String[][]{{"and", "or", "xor", "xnor", "Not", "Neg"}, {"d", "h", "b", "o"}},
                        (p, n) -> type(s(new char[][]{{AND, OR, XOR, XNOR, NOT, NEG}, {PRE_D, PRE_H, PRE_B, PRE_O}}[p][n - 1])));
                break;
            case "#matrix":
                if (mode == MATRIX) matrixMenu();
                break;
            case "#vector":
                if (mode == VECTOR) vectorMenu();
                break;
            default:
                if (!a.startsWith("#") && !a.isEmpty()) insert(l, a, true);
                break;
        }
    }

    /** Puts a menu's choice where the user is typing. */
    private void type(String t) {
        if (prompt != null) insert(entry, t, true);
        else if (grid >= 0 && grid != G_ANS && grid != G_TABLE && !(menuFromGrid(t))) insert(entry, t, true);
        else {
            if (grid >= 0) leaveGrid();
            insert(line, t, true);
        }
    }

    /** MatA, det(, VctA, Σx…: chosen while a table is open, they go to the calculation. */
    private boolean menuFromGrid(String t) {
        char c = t.charAt(0);
        return (c >= MAT_A && c <= DOT) || c == DET || c == TRN || isStat(c) || c == XHAT || c == YHAT || c == XHAT1
                || c == XHAT2 || c == TO_T || c == DIST_P || c == DIST_Q || c == DIST_R;
    }

    private void choose(String title, int columns, String[] items, char... keys) {
        menu = new Menu(title, columns, new String[][]{items}, (p, n) -> type(s(keys[n - 1])));
    }

    private void clearLine() {
        line.clear();
        done = false;
        browsing = false;
        shown = -1;
        ins = overwrite = false;
        rest = null;
        again = null;
        last = null;
        solvedExpr = null;
    }

    /** Back from an answer to its calculation, for changing it. */
    private void edit(int at) {
        String t = shown >= 0 && rest == null ? history.get(shown).expr : line.s.toString();
        line.set(t, at);
        done = false;
        browsing = false;
        shown = -1;
        rest = null;
        again = null;
    }

    /** Keys that carry on from the last answer: pressed after =, they start the line with Ans. */
    private static boolean continuesAns(String t) {
        char c = t.charAt(0);
        return c == '+' || c == MINUS || c == TIMES || c == DIVIDE || c == SQUARE || c == CUBE || c == INV
                || c == FACTORIAL || c == POW || c == PERCENT || c == NCR || c == NPR || c == ANGLE || c == DOT
                || c == AND || c == OR || c == XOR || c == XNOR || c == XHAT || c == YHAT || c == XHAT1 || c == XHAT2
                || c == TO_T || c == TO_POLAR || c == TO_RECT || c == DEG_U || c == RAD_U || c == GRA_U || isConv(c)
                || c == STORE || c == M_PLUS || c == M_MINUS;
    }

    private void insert(Line l, String t, boolean carryAns) {
        if (l == line && done) {
            line.clear();
            done = false;
            browsing = false;
            shown = -1;
            rest = null;
            again = null;
            if (carryAns && continuesAns(t) && mode != TABLE) {
                boolean m = last != null && last.value.m != null, v = last != null && last.value.v != null;
                line.set(s(m ? MAT_ANS : v ? VCT_ANS : ANS), 1);
            }
        }
        boolean math = math() && (l == line || prompt != null);
        boolean wrap = ins;
        ins = false;
        if (!math) t = lineForm(t);
        char open = t.charAt(0);

        if (math && open == FRAC && !wrap || math && open == MIXED && !wrap) {
            // The fraction takes the value just typed as its numerator: (25+60×30) goes on top.
            int from = termStart(l.s, l.cur);
            if (from < l.cur) {
                String top = l.s.substring(from, l.cur);
                l.s.delete(from, l.cur);
                String f = open + top + (open == MIXED ? s(SEP) : "") + SEP + END;
                l.s.insert(from, f);
                l.cur = from + 1 + top.length() + 1;
                return;
            }
        }
        if (math && (open == POW || open == SQUARE || open == CUBE || open == INV) && termStart(l.s, l.cur) == l.cur) {
            // A power with nothing before it opens an empty box for the base.
            String exp = open == POW ? "" : open == SQUARE ? "2" : open == CUBE ? "3" : MINUS + "1";
            l.s.insert(l.cur, POWB + s(SEP) + exp + END);
            l.cur++;
            return;
        }
        if (wrap && t.length() > 1) {
            // INS, then a function: it takes the value to the right of the cursor.
            int k = t.length() - 1;
            for (int p = 0; p < t.length() - 1; p++) {
                if ((isOpen(t.charAt(p)) || t.charAt(p) == SEP) && (t.charAt(p + 1) == SEP || t.charAt(p + 1) == END)) {
                    k = p + 1;
                    break;
                }
            }
            int to = termEnd(l.s, l.cur);
            String inside = l.s.substring(l.cur, to);
            l.s.replace(l.cur, to, t.substring(0, k) + inside + t.substring(k));
            l.cur += k;
            return;
        }
        if (overwrite && !math && l.cur < l.s.length()) l.s.deleteCharAt(l.cur);
        l.s.insert(l.cur, t);
        int at = l.cur;
        l.cur += t.length();
        for (int p = at; p < at + t.length() - 1; p++) { // into the first empty box
            char c = l.s.charAt(p);
            if ((isOpen(c) || c == SEP) && (l.s.charAt(p + 1) == SEP || l.s.charAt(p + 1) == END)) {
                l.cur = p + 1;
                break;
            }
        }
    }

    /** What a key types in line input, where there are no boxes: ⌟ for a fraction, ^( for a power. */
    private static String lineForm(String t) {
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) {
            switch (c) {
                case FRAC:
                case MIXED: b.append(FRAC_OP); break;
                case POW: b.append(POW_F); break;
                case SQRT: b.append(SQRT_F); break;
                case ROOT:
                    if (t.length() > 1 && t.charAt(1) == '3') return s(CBRT);
                    b.append(ROOT_OP);
                    break;
                case LOGB: b.append(MathText.LOG); break;
                case INTEG: b.append(INTEG_F); break;
                case DIFF: b.append(DIFF_F); break;
                case SUM: b.append(SUM_F); break;
                case ABS: b.append(ABS_F); break;
                case SEP:
                case END: break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    /** Where the value that ends at {@code at} begins: a number, a bracket, a function, 2π, 2√3 … */
    static int termStart(CharSequence t, int at) {
        int p = at;
        while (p > 0) {
            char c = t.charAt(p - 1);
            if (c == END) {
                p = openOf(t, p - 1);
            } else if (c == ')') {
                int depth = 0, k = p - 1;
                for (; k >= 0; k--) {
                    char d = t.charAt(k);
                    if (d == END) k = openOf(t, k);
                    else if (d == ')') depth++;
                    else if ((d == '(' || Calc.isFn(d)) && --depth == 0) break;
                    else if (isOpen(d) || d == SEP) return p;
                }
                if (k < 0) return p;
                p = k;
            } else if (c == MINUS && p > 1 && t.charAt(p - 2) == EXP10) {
                p--;
            } else if (isOpen(c) || c == SEP || c == '(' || Calc.isFn(c) || c == '+' || c == MINUS || c == TIMES || c == DIVIDE
                    || c == NCR || c == NPR || c == ANGLE || c == DOT || c == ',' || c == COLON || c == EQUALS
                    || c == AND || c == OR || c == XOR || c == XNOR || c == STORE) {
                return p;
            } else {
                p--;
            }
        }
        return p;
    }

    private static int openOf(CharSequence t, int close) {
        int open = enclosingOpen(t, close);
        return open < 0 ? 0 : open;
    }

    /** Where the value that begins at {@code at} ends, for INS. */
    static int termEnd(CharSequence t, int at) {
        if (at >= t.length()) return at;
        char c = t.charAt(at);
        if (c == SEP || c == END) return at;
        if (isOpen(c)) return Math.min(t.length(), closeOf(t, at) + 1);
        if (c == '(' || Calc.isFn(c)) {
            int depth = 0;
            for (int k = at; k < t.length(); k++) {
                char d = t.charAt(k);
                if (isOpen(d)) k = closeOf(t, k);
                else if (d == '(' || Calc.isFn(d)) depth++;
                else if (d == ')' && --depth == 0) return k + 1;
                else if (d == SEP || d == END) return k;
            }
            return t.length();
        }
        int k = at;
        while (k < t.length() && (Character.isDigit(t.charAt(k)) || t.charAt(k) == '.')) k++;
        return k == at ? at + 1 : k;
    }

    private void delete(Line l) {
        if (l.cur == 0) return;
        int p = l.cur - 1;
        char c = l.s.charAt(p);
        if (c == END || c == SEP) {
            l.cur--; // into the box, as on the real one
        } else if (isOpen(c)) {
            // At the start of a fraction, root …: it goes, and what was typed in it stays.
            int[] b = slotBounds(l.s, p);
            int n = b.length - 1;
            StringBuilder keep = new StringBuilder();
            for (int j = 0; j < n; j++) keep.append(l.s, b[j], j + 1 < n ? b[j + 1] - 1 : b[n]);
            boolean emptyBase = c == POWB && b[1] - 1 == b[0];
            l.s.replace(p, Math.min(l.s.length(), b[n] + 1), emptyBase ? "" : keep.toString());
            l.cur = p;
        } else {
            l.s.deleteCharAt(p);
            l.cur--;
        }
    }

    private static void move(Line l, int dir) {
        int n = l.s.length();
        l.cur = dir < 0 ? (l.cur == 0 ? n : l.cur - 1) : (l.cur == n ? 0 : l.cur + 1);
    }

    /** ▲ ▼ between the boxes of a fraction, integral …; otherwise the earlier calculations. */
    private boolean betweenBoxes(Line l, int dir) {
        int open = enclosingOpen(l.s, l.cur);
        while (open >= 0) {
            int[] b = slotBounds(l.s, open);
            int n = b.length - 1, slot = 0;
            for (int j = 0; j < n; j++) if (l.cur >= b[j]) slot = j;
            int to = -1;
            switch (l.s.charAt(open)) {
                case FRAC:
                case DIFF: to = dir > 0 && slot == 0 ? 1 : dir < 0 && slot == 1 ? 0 : -1; break;
                case ROOT:
                case LOGB: to = dir > 0 && slot == (l.s.charAt(open) == ROOT ? 0 : 1) ? 1 - slot
                        : dir < 0 && slot == (l.s.charAt(open) == ROOT ? 1 : 0) ? 1 - slot : -1; break;
                case POWB: to = dir < 0 && slot == 0 ? 1 : dir > 0 && slot == 1 ? 0 : -1; break;
                case MIXED: to = slot == 0 ? (dir < 0 ? 1 : 2) : dir > 0 && slot == 1 ? 2 : dir < 0 && slot == 2 ? 1 : -1; break;
                case INTEG:
                case SUM: to = slot == 0 ? (dir < 0 ? 2 : 1) : dir > 0 && slot == 2 ? 1 : dir < 0 && slot == 1 ? 2 : -1; break;
                default: break;
            }
            if (to >= 0) {
                l.cur = to + 1 < n ? b[to + 1] - 1 : b[n];
                return true;
            }
            open = enclosingOpen(l.s, open);
        }
        return false;
    }

    private void upDown(int dir) {
        if (!done && betweenBoxes(line, dir)) return;
        if (mode == TABLE || history.isEmpty()) return;
        int to = shown < 0 ? (dir < 0 ? history.size() - 1 : -1) : shown + dir;
        if (to < 0 || to >= history.size()) return;
        shown = to;
        Past p = history.get(to);
        rest = null;
        again = null;
        done = true;
        browsing = true;
        ins = false;
        line.set(p.expr, p.expr.length());
        lastBase = p.baseValue;
        if (p.result != null) show(p.result, p.expr);
    }

    // ---------- = ----------

    private void equals() {
        if (mode == TABLE) {
            if (!line.isEmpty()) tableStart();
            return;
        }
        if (rest != null && !rest.isEmpty()) {
            runStatement(rest.remove(0));
            return;
        }
        if (again != null) {
            Runnable r = again;
            again = null;
            r.run();
            return;
        }
        if (done && shown >= 0) line.set(history.get(shown).expr, 0);
        if (line.isEmpty()) return;
        if (mode == BASEN) {
            try {
                lastBase = baseAns = BaseN.evaluate(line.s.toString(), base, baseAns);
                remember(new Past(line.s.toString(), null, lastBase));
                done = true;
            } catch (RuntimeException e) {
                fail(e, line);
            }
            return;
        }
        List<String> parts = Calc.splitTop(line.s.toString(), COLON);
        if (parts.size() > 1) {
            rest = new ArrayList<>(parts);
            runStatement(rest.remove(0));
            return;
        }
        run(line.s.toString());
    }

    private void runStatement(String t) {
        List<String> left = rest;
        String all = line.s.toString();
        line.set(t, t.length());
        run(t);
        if (failure == null) {
            rest = left;
            if (left != null && left.isEmpty()) rest = null;
        } else {
            rest = null;
            line.set(all, all.length());
        }
    }

    /** Works out a calculation and shows its answer. */
    private boolean run(String t) {
        String value = t;
        char ending = 0, to = 0;
        int n = t.length();
        if (n > 1 && t.charAt(n - 2) == STORE) {
            ending = STORE;
            to = t.charAt(n - 1);
            value = t.substring(0, n - 2);
        } else if (n > 0 && (t.charAt(n - 1) == M_PLUS || t.charAt(n - 1) == M_MINUS)) {
            ending = t.charAt(n - 1);
            value = t.substring(0, n - 1);
        }
        try {
            Calc.Result r = Calc.evaluate(value, env);
            if (ending != 0) {
                if (!r.value.isNum()) throw Val.math();
                Val m = env.vars.get('M');
                if (ending == STORE) env.vars.put(to, r.value);
                else env.vars.put('M', (m == null ? Val.num(0) : m).add(ending == M_PLUS ? r.value : r.value.neg()));
            }
            accept(r, t);
            return true;
        } catch (RuntimeException e) {
            fail(e, line);
            return false;
        }
    }

    private void accept(Calc.Result r, String t) {
        Val v = r.value;
        if (v.m != null) env.mats[3] = v;
        else if (v.v != null) env.vcts[3] = v;
        else env.ans = v;
        remember(new Past(t, r, 0));
        done = true;
        show(r, t);
        if (v.m != null || v.v != null) {
            grid = G_ANS;
            cells = v.m != null ? v.m : new double[][]{v.v};
            row = col = 0;
            entry.clear();
        }
    }

    private void remember(Past p) {
        history.add(p);
        if (history.size() > 40) history.remove(0);
        shown = history.size() - 1;
        browsing = false;
    }

    private void show(Calc.Result r, String t) {
        last = r;
        lastInput = t;
        engExp = null;
        showDms = r.value.isReal() && t.indexOf(DMS) >= 0 && t.indexOf(TIMES) < 0 && t.indexOf(DIVIDE) < 0;
        showMixed = mixedFrac;
        // Math input shows fractions and roots; line input shows a fraction only for a calculation in fractions.
        showExact = math() ? mathO : t.indexOf(FRAC_OP) >= 0;
    }

    private void fail(RuntimeException e, Line at) {
        int pos = e instanceof ErrorAt ? ((ErrorAt) e).pos : at.s.length();
        failure = new Failure(Calc.message(e), pos, at);
    }

    private void failureKey(String a) {
        Failure f = failure;
        if (a.equals("#ac")) {
            failure = null;
            if (f.at == line) clearLine();
            else if (f.at != null) f.at.clear();
        } else if (a.equals("#left") || a.equals("#right")) {
            failure = null;
            if (f.at != null) {
                if (f.at == line) {
                    done = false;
                    shown = -1;
                    browsing = false;
                }
                f.at.cur = Math.max(0, Math.min(f.pos, f.at.s.length()));
            }
        }
    }

    // ---------- The answer ----------

    private String answer() {
        if (last == null) return "";
        Val v = last.value;
        if (last.note != null) return last.note;
        if (v.m != null || v.v != null) return "";
        if (env.complex && (v.im != 0 || last.form != 0 && v.re < 0)) return complexText(v);
        return realText(v.re);
    }

    private boolean uses(String chars) {
        for (char c : lastInput.toCharArray()) if (chars.indexOf(c) >= 0) return true;
        return false;
    }

    private String realText(double x) {
        if (showDms && Math.abs(x) < 1e7) return Calc.formatDms(x);
        if (engExp != null) return Calc.formatEngAt(x, engExp);
        if (showExact) {
            boolean math = math();
            boolean surds = math && (uses("" + SQRT + SQRT_F + SIN + COS + TAN + POW + POWB + ROOT + ANS + ANGLE + ABS + "ABCDEFXYM")
                    || mode == CMPLX);
            boolean pi = math && (uses(s(PI)) || env.angle == Calc.RAD && uses("" + ASIN + ACOS + ATAN + ANS));
            String e = Calc.exact(x, showMixed, surds, pi);
            if (e != null) return math ? e : flat(e);
        }
        return Calc.format(x, fmt, fmtDigits, false);
    }

    /** A fraction for line input: 14⌟3, 4⌟2⌟3. */
    private static String flat(String e) {
        StringBuilder b = new StringBuilder();
        for (char c : e.toCharArray()) {
            if (c == SEP) b.append(FRAC_OP);
            else if (!isMarker(c)) b.append(c);
        }
        return b.toString();
    }

    private String complexText(Val v) {
        boolean toPolar = last.form == 1 || last.form == 0 && polar;
        double size = Math.hypot(v.re, v.im), re = neat(v.re, size), im = neat(v.im, size);
        if (toPolar) {
            double th = Math.atan2(im, re);
            th = env.angle == Calc.DEG ? Math.toDegrees(th) : env.angle == Calc.GRA ? th * 200 / Math.PI : th;
            return realText(size) + "∠" + realText(th);
        }
        return rectangular(realText(re), re, realText(Math.abs(im)), im);
    }

    /** One part of a complex number of this size: 0.9999999999999999 left by the arithmetic is 1, and next to nothing is 0. */
    private static double neat(double v, double size) {
        double whole = Math.rint(v);
        return Math.abs(v) < 1e-12 * size ? 0 : whole != 0 && Math.abs(v - whole) < 1e-12 ? whole : v;
    }

    private static String rectangular(String reText, double re, String imText, double im) {
        if (im == 0) return reText;
        String i = (Math.abs(im) == 1 ? "" : imText) + "i";
        if (re == 0) return (im < 0 ? "−" : "") + i;
        return reText + (im < 0 ? "−" : "+") + i;
    }

    private String commas(String t) {
        return comma ? t.replace(',', ';').replace('.', ',') : t;
    }

    /** ENG steps the exponent down by 3, ← up by 3; both start from the number as it stands. */
    private void eng(boolean forward) {
        if (!done || last == null || !last.value.isReal() || last.note != null) return;
        double x = last.value.re;
        if (x == 0) return;
        int own = Math.floorDiv((int) Math.floor(Math.log10(Math.abs(x)) + 1e-12), 3) * 3;
        double a = Math.abs(x);
        boolean plain = a < 1e10 && a >= (fmt == Calc.NORM2 ? 1e-9 : 1e-2);
        if (engExp == null) engExp = forward ? own : (plain ? 0 : own) + 3;
        else engExp += forward ? -3 : 3;
        showDms = false;
        if (Math.abs(engExp) > 99 || a / Math.pow(10, engExp) >= 1e10 || a / Math.pow(10, engExp) < 1e-9) engExp += forward ? 3 : -3;
    }

    // ---------- Variables and memory ----------

    /** STO, M+ and M−: the ending goes on the line and it is worked out. */
    private void finishWith(String ending) {
        if (mode == BASEN) return;
        if (done || line.isEmpty()) {
            line.clear();
            line.set(ANS + ending, 1 + ending.length());
        } else {
            line.set(line.s + ending, line.s.length() + ending.length());
        }
        done = false;
        shown = -1;
        rest = null;
        again = null;
        run(line.s.toString());
    }

    private void recall(char v) {
        if (!done && !line.isEmpty()) {
            insert(line, s(v), false);
            return;
        }
        line.set(s(v), 1);
        done = false;
        rest = null;
        again = null;
        run(s(v));
    }

    // ---------- CALC and SOLVE ----------

    /** The variables the line uses, in order, without the X of "X=…". */
    private static List<Character> varsIn(String t, boolean skipTarget) {
        List<Character> out = new ArrayList<>();
        int from = skipTarget && t.length() > 1 && t.charAt(1) == EQUALS && Calc.VAR_NAMES.indexOf(t.charAt(0)) >= 0 ? 2 : 0;
        for (int k = from; k < t.length(); k++) {
            char c = t.charAt(k);
            if (Calc.VAR_NAMES.indexOf(c) >= 0 && !out.contains(c)) out.add(c);
        }
        return out;
    }

    private void askVars(List<Character> vars, Runnable then) {
        if (vars.isEmpty()) {
            then.run();
            return;
        }
        char v = vars.get(0);
        prompt = new Prompt(v + "?", env.var(v), x -> {
            env.vars.put(v, Val.num(x));
            askVars(vars.subList(1, vars.size()), then);
        });
    }

    private void calcKey() {
        if (mode != COMP && mode != CMPLX) return;
        if (done) edit(line.s.length());
        if (line.isEmpty()) return;
        String t = line.s.toString();
        askVars(varsIn(t, true), () -> {
            line.set(t, t.length());
            if (Calc.splitTop(t, COLON).size() > 1) equals();
            else if (run(t)) again = () -> {
                done = false;
                shown = -1;
                line.set(t, t.length());
                calcKey();
            };
        });
    }

    private void solveKey() {
        if (mode != COMP) return;
        if (done) edit(line.s.length());
        if (line.isEmpty()) return;
        String whole = line.s.toString(), t = whole;
        char target = 'X';
        int n = t.length();
        if (n > 2 && t.charAt(n - 2) == ',' && Calc.VAR_NAMES.indexOf(t.charAt(n - 1)) >= 0) { // "…=…,Y" solves for Y
            target = t.charAt(n - 1);
            t = t.substring(0, n - 2);
        }
        List<Character> vars = varsIn(t, false);
        if (!vars.contains(target)) {
            failure = new Failure("Variable ERROR", whole.length(), line);
            return;
        }
        vars.remove((Character) target);
        String f = t;
        char v = target;
        askVars(vars, () -> solveFor(whole, f, v));
    }

    private void solveFor(String whole, String f, char v) {
        prompt = new Prompt("Solve for " + v, env.var(v), guess -> {
            try {
                double[] r = Calc.solve(f, env, v, guess);
                env.vars.put(v, Val.num(r[0]));
                env.ans = Val.num(r[0]);
                solvedExpr = whole;
                solvedVar = v;
                solvedX = r[0];
                solvedLr = r[1];
                line.set(whole, whole.length());
            } catch (RuntimeException e) {
                fail(e, line);
            }
        });
    }

    private void solvedKey(String a) {
        String whole = solvedExpr;
        solvedExpr = null;
        switch (a) {
            case "#eq": {
                int n = whole.length();
                boolean named = n > 2 && whole.charAt(n - 2) == ',';
                solveFor(whole, named ? whole.substring(0, n - 2) : whole, solvedVar);
                break;
            }
            case "#ac":
                clearLine();
                break;
            case "#left":
            case "#right":
                line.set(whole, a.equals("#left") ? whole.length() : 0);
                break;
            case "":
            case "#up":
            case "#down":
            case "#del":
            case "#sd":
                solvedExpr = whole;
                break;
            default: // carries on from the answer, which is in Ans
                last = new Calc.Result(env.ans, null, 0);
                lastInput = whole;
                done = true;
                shown = -1;
                line.set(whole, whole.length());
                calcScreenKey(a);
                break;
        }
    }

    private void promptKey(String a) {
        Prompt p = prompt;
        switch (a) {
            case "":
                break;
            case "#eq": {
                double v = p.value;
                if (!entry.isEmpty()) {
                    try {
                        v = Calc.evaluate(entry.s.toString(), env).value.real();
                    } catch (RuntimeException e) {
                        fail(e, entry);
                        return;
                    }
                }
                prompt = null;
                entry.clear();
                p.give.value(v);
                break;
            }
            case "#ac":
                if (!entry.isEmpty()) {
                    entry.clear();
                } else {
                    prompt = null;
                    if (mode == TABLE) line.cur = 0;
                    else clearLine();
                }
                break;
            default:
                entryKey(a);
                break;
        }
    }

    private void entryKey(String a) {
        switch (a) {
            case "#del":
                delete(entry);
                break;
            case "#left":
                if (!entry.isEmpty()) move(entry, -1);
                break;
            case "#right":
                if (!entry.isEmpty()) move(entry, 1);
                break;
            case "#up":
            case "#down":
                betweenBoxes(entry, a.equals("#up") ? -1 : 1);
                break;
            default:
                commonKey(a, entry);
                break;
        }
    }

    // ---------- Menus ----------

    private void menuKey(String a) {
        Menu m = menu;
        if (a.equals("#ac")) {
            menu = null;
        } else if (a.equals("#down")) {
            m.page = Math.min(m.pages.length - 1, m.page + 1);
        } else if (a.equals("#up")) {
            m.page = Math.max(0, m.page - 1);
        } else if (a.length() == 1 && Character.isDigit(a.charAt(0))) {
            int n = a.charAt(0) - '0';
            if (n < 1 || n > m.pages[m.page].length) return;
            menu = null;
            m.pick.at(m.page, n);
        }
    }

    /** Picks an item of the menu on the display by touch. */
    void tapMenu(int n) {
        if (screen() == TEXT && menu != null && failure == null) menuKey(String.valueOf(n));
    }

    private void askKey(String a) {
        Ask q = ask;
        if (a.equals("#ac")) {
            ask = null;
        } else if (a.equals("#del")) {
            if (!q.typed.isEmpty()) q.typed = q.typed.substring(0, q.typed.length() - 1);
        } else if (a.length() == 1 && Character.isDigit(a.charAt(0))) {
            String t = q.typed + a;
            if (t.length() < q.digits) {
                q.typed = t;
                return;
            }
            int n = Integer.parseInt(t);
            if (n < q.min || n > q.max) {
                q.typed = "";
                return;
            }
            ask = null;
            q.pick.at(0, n);
        }
    }

    private void modeMenu() {
        menu = new Menu(null, 2, new String[][]{{"COMP", "CMPLX", "STAT", "BASE-N", "EQN", "MATRIX", "TABLE", "VECTOR"}},
                (p, n) -> setMode(n));
        menu.boxed = true;
    }

    void setMode(int m) {
        closeAll();
        mode = m;
        env.complex = m == CMPLX;
        history.clear();
        clearLine();
        switch (m) {
            case BASEN:
                base = BaseN.DEC;
                baseAns = 0;
                break;
            case STAT:
                if (env.stat == null) env.stat = new CalcStat();
                statType();
                break;
            case EQN:
                menu = new Menu(null, 1, new String[][]{{"anX+bnY=cn", "anX+bnY+cnZ=dn", "aX²+bX+c=0", "aX³+bX²+cX+d=0"}}, (p, n) -> {
                    eqnType = n;
                    cells = new double[n < 3 ? n + 1 : 1][n == 1 || n == 3 ? 3 : 4];
                    openGrid(G_EQN);
                });
                break;
            case MATRIX:
                pickMatrix(true);
                break;
            case VECTOR:
                pickVector(true);
                break;
            default:
                break;
        }
    }

    private void setupMenu() {
        menu = new Menu(null, 2, new String[][]{
                {"MthIO", "LineIO", "Deg", "Rad", "Gra", "Fix", "Sci", "Norm"},
                {"ab/c", "d/c", "CMPLX", "STAT", "Disp", "◄CONT►"}}, (p, n) -> {
            if (p == 0) {
                switch (n) {
                    case 1:
                        menu = new Menu("Result Format?", 2, new String[][]{{"MathO", "LineO"}}, (p2, k) -> {
                            boolean was = math();
                            mathIO = true;
                            mathO = k == 1;
                            if (!was && math()) dropCalculation();
                            refresh();
                        });
                        break;
                    case 2:
                        if (math()) dropCalculation();
                        mathIO = false;
                        refresh();
                        break;
                    case 3:
                    case 4:
                    case 5:
                        env.angle = n - 3;
                        break;
                    case 6:
                    case 7:
                        ask = new Ask(new String[]{n == 6 ? "Fix 0~9?" : "Sci 0~9?"}, 1, 0, 9, (p2, k) -> {
                            fmt = n == 6 ? Calc.FIX : Calc.SCI;
                            fmtDigits = k;
                        });
                        break;
                    default:
                        ask = new Ask(new String[]{"Norm 1~2?"}, 1, 1, 2, (p2, k) -> fmt = k == 1 ? Calc.NORM1 : Calc.NORM2);
                        break;
                }
                return;
            }
            switch (n) {
                case 1:
                case 2:
                    mixedFrac = n == 1;
                    showMixed = mixedFrac;
                    break;
                case 3:
                    menu = new Menu("Complex Result?", 2, new String[][]{{"a+bi", "r∠θ"}}, (p2, k) -> polar = k == 2);
                    break;
                case 4:
                    menu = new Menu("Frequency?", 2, new String[][]{{"ON", "OFF"}}, (p2, k) -> {
                        if (statFreq != (k == 1) && env.stat != null) env.stat.rows.clear();
                        statFreq = k == 1;
                        if (grid == G_STAT) openGrid(G_STAT);
                    });
                    break;
                case 5:
                    menu = new Menu("Decimal Point?", 2, new String[][]{{"Dot", "Comma"}}, (p2, k) -> comma = k == 2);
                    break;
                default:
                    contrastOpen = true;
                    break;
            }
        });
    }

    /** Math and line input write calculations differently, so what was typed cannot stay. */
    private void dropCalculation() {
        history.clear();
        clearLine();
    }

    private void refresh() {
        if (done && last != null) show(last, lastInput);
    }

    private void clrMenu() {
        menu = new Menu("Clear?", 2, new String[][]{{"Setup", "Memory", "All"}}, (p, n) ->
                message = new Message(new String[]{n == 1 ? "Clear Setup?" : n == 2 ? "Clear Memory?" : "Reset All?", "",
                        "[=]   :Yes", "[AC]  :Cancel"}, () -> {
                    if (n != 2) {
                        mathIO = mathO = true;
                        env.angle = Calc.DEG;
                        fmt = Calc.NORM1;
                        fmtDigits = 0;
                        mixedFrac = polar = statFreq = comma = false;
                        contrast = 1;
                    }
                    if (n != 1) {
                        env.vars.clear();
                        env.ans = Val.num(0);
                        baseAns = 0;
                    }
                    if (n == 3) {
                        Arrays.fill(env.mats, null);
                        Arrays.fill(env.vcts, null);
                        env.stat = null;
                        setMode(COMP);
                    } else if (n == 1) {
                        setMode(COMP);
                    }
                    history.clear();
                    message = new Message(new String[]{"", "   Complete!", "", " Press [AC] key"}, null);
                }));
    }

    private void setBase(String a) {
        int old = base;
        base = a.equals("#hex") ? BaseN.HEX : a.equals("#bin") ? BaseN.BIN : a.equals("#oct") ? BaseN.OCT : BaseN.DEC;
        if (done) {
            try {
                lastBase = baseAns = BaseN.check(lastBase, base);
            } catch (RuntimeException e) {
                base = old;
                fail(e, line);
            }
        }
    }

    // ---------- Tables: moving, typing ----------

    private void openGrid(int kind) {
        grid = kind;
        row = col = 0;
        entry.clear();
        roots = null;
    }

    private void leaveGrid() {
        boolean answer = grid == G_ANS;
        grid = -1;
        entry.clear();
        if (!answer) clearLine();
    }

    /** Moves to a cell by touch. */
    void tapCell(int r, int c) {
        if (screen() != GRID || r < 0 || c < 0 || r >= gridRows() || c >= gridCols()) return;
        row = r;
        col = c;
        entry.clear();
    }

    private void gridKey(String a) {
        boolean typed = !entry.isEmpty();
        if (typed && (a.equals("#left") || a.equals("#right") || a.equals("#del"))) {
            entryKey(a);
            return;
        }
        switch (a) {
            case "":
                return;
            case "#left":
                if (col > 0) col--;
                else if (row > 0) {
                    row--;
                    col = gridCols() - 1;
                }
                return;
            case "#right":
                if (col < gridCols() - 1) col++;
                else if (row < gridRows() - 1) {
                    row++;
                    col = 0;
                }
                return;
            case "#up":
                entry.clear();
                if (row > 0) row--;
                return;
            case "#down":
                entry.clear();
                if (row < gridRows() - 1) row++;
                return;
            default:
                break;
        }
        if (grid == G_TABLE) {
            if (a.equals("#ac")) {
                grid = -1;
                line.set(tableF, 0);
                done = false;
            }
            return;
        }
        if (grid == G_ANS) {
            if (a.equals("#eq") || a.equals("#del")) return;
            if (a.equals("#matrix") || a.equals("#vector") || a.equals("#const") || a.equals("#conv") || a.equals("#hyp")
                    || a.equals("#drg") || a.equals("#clr")) {
                commonKey(a, line);
                return;
            }
            grid = -1;
            calcScreenKey(a);
            return;
        }
        switch (a) {
            case "#ac":
                if (typed) entry.clear();
                else if (grid == G_EQN) {
                    for (double[] r : cells) Arrays.fill(r, 0);
                    row = col = 0;
                } else leaveGrid();
                return;
            case "#del":
                if (grid == G_STAT && row < env.stat.rows.size()) env.stat.rows.remove(row);
                return;
            case "#eq":
                if (typed) store();
                else if (grid == G_EQN) solveEqn();
                return;
            case "#stat":
                if (grid == G_STAT) editorMenu();
                return;
            default:
                entryKey(a);
        }
    }

    private void store() {
        double v;
        try {
            v = Calc.evaluate(entry.s.toString(), env).value.real();
        } catch (RuntimeException e) {
            fail(e, entry);
            return;
        }
        if (grid == G_STAT) {
            int k = statIndex(col);
            if (k == 2 && v < 0) {
                fail(Val.math(), entry);
                return;
            }
            if (row == env.stat.rows.size()) {
                if (row >= (gridCols() == 1 ? 80 : gridCols() == 2 ? 40 : 26)) {
                    failure = new Failure("Insufficient MEM", 0, entry);
                    return;
                }
                env.stat.rows.add(new double[]{0, 0, 1});
            }
            env.stat.rows.get(row)[k] = v;
            entry.clear();
            row++;
            return;
        }
        cells[row][col] = v;
        entry.clear();
        keepCells();
        if (col < gridCols() - 1) col++;
        else if (row < gridRows() - 1) {
            row++;
            col = 0;
        }
    }

    private void keepCells() {
        if (grid == G_MAT) {
            double[][] copy = new double[cells.length][];
            for (int r = 0; r < copy.length; r++) copy[r] = cells[r].clone();
            env.mats[gridSlot] = Val.mat(copy);
        } else if (grid == G_VCT) {
            env.vcts[gridSlot] = Val.vec(cells[0].clone());
        }
    }

    // ---------- EQN ----------

    private void solveEqn() {
        try {
            rootNames = new ArrayList<>();
            List<double[]> out = new ArrayList<>();
            if (eqnType <= 2) {
                double[] x = Solver.linear(cells);
                if (x == null) throw Val.math();
                for (int k = 0; k < x.length; k++) {
                    rootNames.add(String.valueOf("XYZ".charAt(k)));
                    out.add(new double[]{x[k], 0});
                }
            } else {
                for (double[] z : Solver.polyRoots(cells[0])) {
                    boolean same = false;
                    for (double[] o : out) same |= o[0] == z[0] && o[1] == z[1];
                    if (!same) out.add(z);
                }
                for (int k = 0; k < out.size(); k++) rootNames.add(out.size() == 1 ? "X" : "X" + (char) ('₁' + k));
            }
            roots = out;
            rootAt = 0;
            showExact = math() && mathO;
        } catch (RuntimeException e) {
            roots = null;
            failure = new Failure(Calc.message(e), 0, null);
        }
    }

    private void rootKey(String a) {
        switch (a) {
            case "#eq":
                if (rootAt < roots.size() - 1) rootAt++;
                else closeRoots();
                break;
            case "#down":
                rootAt = Math.min(roots.size() - 1, rootAt + 1);
                break;
            case "#up":
                rootAt = Math.max(0, rootAt - 1);
                break;
            case "#ac":
                closeRoots();
                break;
            case "#sd":
                showExact = !showExact;
                break;
            default:
                break;
        }
    }

    /** Back to the coefficients, at the first one. */
    private void closeRoots() {
        roots = null;
        row = col = 0;
    }

    private String rootText(double[] z) {
        return rectangular(part(z[0]), z[0], part(Math.abs(z[1])), z[1]);
    }

    private String part(double v) {
        String e = showExact ? Calc.exact(v, mixedFrac, true, false) : null;
        return e != null ? e : Calc.format(v, fmt, fmtDigits, false);
    }

    // ---------- MATRIX and VECTOR ----------

    private void matrixMenu() {
        menu = new Menu(null, 2, new String[][]{{"Dim", "Data", "MatA", "MatB", "MatC", "MatAns", "det", "Trn"}}, (p, n) -> {
            if (n <= 2) pickMatrix(n == 1);
            else type(s(n <= 6 ? (char) (MAT_A + n - 3) : n == 7 ? DET : TRN));
        });
    }

    private void pickMatrix(boolean size) {
        menu = new Menu("Matrix?", 2, new String[][]{{"MatA", "MatB", "MatC"}}, (p, n) -> {
            Val m = env.mats[n - 1];
            if (!size && m != null) {
                openMatrix(n - 1, m.m);
                return;
            }
            int[][] sizes = {{3, 3}, {3, 2}, {3, 1}, {2, 3}, {2, 2}, {2, 1}, {1, 3}, {1, 2}, {1, 1}};
            menu = new Menu("Mat" + "ABC".charAt(n - 1) + "(m×n)  m×n?", 2,
                    new String[][]{{"3×3", "3×2", "3×1", "2×3", "2×2", "2×1"}, {"1×3", "1×2", "1×1"}}, (page, k) -> {
                int[] d = sizes[page * 6 + k - 1];
                env.mats[n - 1] = Val.mat(new double[d[0]][d[1]]);
                openMatrix(n - 1, new double[d[0]][d[1]]);
            });
        });
    }

    private void openMatrix(int which, double[][] values) {
        gridSlot = which;
        cells = new double[values.length][];
        for (int r = 0; r < values.length; r++) cells[r] = values[r].clone();
        clearLine();
        openGrid(G_MAT);
    }

    private void vectorMenu() {
        menu = new Menu(null, 2, new String[][]{{"Dim", "Data", "VctA", "VctB", "VctC", "VctAns", "Dot"}}, (p, n) -> {
            if (n <= 2) pickVector(n == 1);
            else type(s(n <= 6 ? (char) (VCT_A + n - 3) : DOT));
        });
    }

    private void pickVector(boolean size) {
        menu = new Menu("Vector?", 2, new String[][]{{"VctA", "VctB", "VctC"}}, (p, n) -> {
            Val v = env.vcts[n - 1];
            if (!size && v != null) {
                openVector(n - 1, v.v);
                return;
            }
            menu = new Menu("Vct" + "ABC".charAt(n - 1) + "(m)  m?", 2, new String[][]{{"3", "2"}}, (page, k) -> {
                double[] zero = new double[k == 1 ? 3 : 2];
                env.vcts[n - 1] = Val.vec(zero.clone());
                openVector(n - 1, zero);
            });
        });
    }

    private void openVector(int which, double[] values) {
        gridSlot = which;
        cells = new double[][]{values.clone()};
        clearLine();
        openGrid(G_VCT);
    }

    // ---------- STAT ----------

    private void statType() {
        menu = new Menu(null, 2, new String[][]{{"1-VAR", "A+BX", "_+CX²", "ln X", "e^X", "A•B^X", "A•X^B", "1/X"}}, (p, n) -> {
            boolean paired = env.stat.paired();
            env.stat.type = n - 1;
            if (paired != env.stat.paired()) env.stat.rows.clear();
            clearLine();
            openGrid(G_STAT);
        });
    }

    /** SHIFT 1 in the data table. */
    private void editorMenu() {
        menu = new Menu(null, 2, new String[][]{{"Type", "Data", "Edit"}}, (p, n) -> {
            if (n == 1) statType();
            else if (n == 3) menu = new Menu(null, 2, new String[][]{{"Ins", "Del-A"}}, (p2, k) -> {
                if (k == 1) {
                    if (row < env.stat.rows.size()) env.stat.rows.add(row, new double[]{0, 0, 1});
                } else {
                    env.stat.rows.clear();
                    row = col = 0;
                }
            });
        });
    }

    private void statMenu() {
        boolean paired = env.stat.paired(), quad = env.stat.type == CalcStat.QUAD;
        menu = new Menu(null, 2, new String[][]{{"Type", "Data", "Sum", "Var", paired ? "Reg" : "Distr", "MinMax"}}, (p, n) -> {
            switch (n) {
                case 1:
                    statType();
                    break;
                case 2:
                    clearLine();
                    openGrid(G_STAT);
                    break;
                case 3:
                    pickStat(paired ? new int[]{7, 8, 9, 10, 11, 12, 13, 14} : new int[]{7, 8});
                    break;
                case 4:
                    pickStat(paired ? new int[]{0, 1, 2, 3, 4, 5, 6} : new int[]{0, 1, 2, 3});
                    break;
                case 5:
                    if (!paired) choose(null, 2, new String[]{"P(", "Q(", "R(", "►t"}, DIST_P, DIST_Q, DIST_R, TO_T);
                    else if (quad) choose(null, 2, new String[]{"A", "B", "C", "x̂₁", "x̂₂", "ŷ"},
                            (char) (STAT0 + 19), (char) (STAT0 + 20), (char) (STAT0 + 21), XHAT1, XHAT2, YHAT);
                    else choose(null, 2, new String[]{"A", "B", "r", "x̂", "ŷ"},
                                (char) (STAT0 + 19), (char) (STAT0 + 20), (char) (STAT0 + 22), XHAT, YHAT);
                    break;
                default:
                    pickStat(paired ? new int[]{15, 16, 17, 18} : new int[]{15, 16});
                    break;
            }
        });
    }

    private void pickStat(int[] which) {
        String[] items = new String[which.length];
        char[] keys = new char[which.length];
        for (int k = 0; k < which.length; k++) {
            items[k] = STAT_NAMES[which[k]];
            keys[k] = (char) (STAT0 + which[k]);
        }
        choose(null, 2, items, keys);
    }

    // ---------- TABLE ----------

    private void tableStart() {
        tableF = line.s.toString();
        prompt = new Prompt("Start?", start, a -> {
            start = a;
            prompt = new Prompt("End?", end, b -> {
                end = b;
                prompt = new Prompt("Step?", step, c -> {
                    step = c;
                    buildTable();
                });
            });
        });
    }

    private void buildTable() {
        double count = step == 0 ? -1 : Math.floor((end - start) / step + 1e-9) + 1;
        if (count < 1 || count > 30) {
            failure = new Failure(count > 30 ? "Insufficient MEM" : "Math ERROR", 0, null);
            return;
        }
        String f;
        try {
            f = linear(tableF);
            Calc.withVar(f, env, 'X', start);
        } catch (RuntimeException e) {
            if (Calc.message(e).equals("Syntax ERROR")) {
                fail(e, line);
                return;
            }
            f = linear(tableF);
        }
        cells = new double[(int) count][2];
        for (int k = 0; k < cells.length; k++) {
            double x = new java.math.BigDecimal(start + k * step).round(new java.math.MathContext(14)).doubleValue();
            cells[k][0] = x;
            try {
                cells[k][1] = Calc.withVar(f, env, 'X', x);
            } catch (RuntimeException e) {
                cells[k][1] = Double.NaN;
            }
        }
        openGrid(G_TABLE);
    }
}
