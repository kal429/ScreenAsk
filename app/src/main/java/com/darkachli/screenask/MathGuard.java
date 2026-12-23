package com.darkachli.screenask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps equations, symbols, units and web addresses out of the translator, which spoils them
 * ("10 µs" came out as "10 United States"). A line with nothing but those is not translated at all;
 * in a line with words too, only the words are, and the rest is put back as it was.
 */
final class MathGuard {

    /** A piece of a text: kept as it is, or to be translated with numbers standing in for what it holds. */
    static final class Part {
        final boolean keep;
        final String text;
        final List<String> held = new ArrayList<>(); // what the stand-in numbers replace
        final List<String> marks = new ArrayList<>();
        final String plain; // the text without stand-ins

        Part(boolean keep, String text, String plain) {
            this.keep = keep;
            this.text = text;
            this.plain = plain;
        }
    }

    private static final int WORD = 0, NUMBER = 1, SYMBOL = 2, UNIT = 3, OP = 4, WEAK_OP = 5;

    private static final String OPS = "=+×÷*<>≤≥≈≠±√∑∫∞^→←⇒⇔∝·";
    // For use inside [ ]: Android's regular expressions read \\Q...\\E in there differently from Java's.
    private static final String SIGNS = OPS.replace("^", "\\^").replace("*", "\\*").replace("+", "\\+");
    private static final Pattern OP_ONLY = Pattern.compile("[" + SIGNS + "]+");
    private static final Pattern STRONG_INSIDE = Pattern.compile("[=×÷≤≥≈≠±√∑∫^∝]|\\w\\+\\w");
    private static final Pattern NUM = Pattern.compile("[-+−–]?[$€£]?[\\d.,:]*\\d[\\d.,:]*[%$€£]?");
    private static final Pattern ORDINAL = Pattern.compile("(?i)\\d+(st|nd|rd|th|s|er|e|ère|ème)");
    private static final Pattern LETTERS = Pattern.compile("[\\p{L}’']+");
    private static final Pattern GREEK = Pattern.compile("[Α-Ωα-ω]\\w{0,2}");
    private static final String U = "(?:[kKMGTmunpµμ]?(?:s|Hz|m|g|N|J|W|V|A|Ω|F|H|Pa|L|l|mol|eV|bps|b|B|rad)|[kMG]bit|cm|dB|dBm|K|°C|°F|°|rpm|ohm|ft|lb|atm|baud)";
    private static final Pattern UNIT_ONLY = Pattern.compile(U + "[²³]?");
    private static final Pattern UNIT_RATE = Pattern.compile("(?:" + U + ")/(?:" + U + ")[²³23]?");
    private static final Pattern ADDRESS = Pattern.compile("(?i)(?:https?://\\S+|\\S+@\\S+\\.\\S+|(?:[\\w-]+\\.)+(?:com|org|net|edu|gov|io|ai|app|dev|co|me|info|sa|uk|fr|de)(?:/\\S*)?)");

    /** Short words that may stand next to a sign without being a symbol. */
    private static final Set<String> SHORT_WORDS = new HashSet<>(Arrays.asList((
            "an as at be by do go he if in is it me my no of ok on or so to up us we am pm hi tv mr dr vs id "
            + "le la un de et du en il ce se si es el lo al da di do au ou je tu ne").split(" ")));
    private static final Set<String> FUNCTIONS = new HashSet<>(Arrays.asList("sin cos tan sec csc cot ln".split(" ")));

    private MathGuard() {
    }

    private static String strip(String t) {
        return t.replaceAll("^[(\\[{\"“”'‘|]+|[)\\]}\"“”'’.,;:!?|]+$", "");
    }

    /** The words of a text, with the signs in them set apart: the reader joins "= 71.43" into "=71.43". */
    private static String[] tokens(String text) {
        StringBuilder sb = new StringBuilder();
        for (String w : text.trim().split("\\s+")) {
            if (!ADDRESS.matcher(strip(w)).matches()) w = w.replaceAll("([=÷≈≤≥→⇒])", " $1 ").replaceAll("(?<=\\w)\\+$", " +");
            // "equation:[2]": a word with a footnote is still a word.
            w = w.replaceAll("(\\p{L}{4,}|\\p{L}{3,}[.,;:])(\\[?\\d{1,3}\\])", "$1 $2");
            sb.append(w).append(' ');
        }
        return sb.toString().trim().split("\\s+");
    }

    private static boolean sign(String t) {
        String s = strip(t);
        return !s.isEmpty() && OP_ONLY.matcher(s).matches() && !"→←⇒·*".contains(s);
    }

    /** Whether a token next to a sign looks like the name of a quantity: B, Tp, Vcc. */
    private static boolean likeSymbol(String s) {
        if (!LETTERS.matcher(s).matches()) return false;
        if (s.length() == 1) return true;
        if (SHORT_WORDS.contains(s.toLowerCase(Locale.ROOT))) return false;
        boolean vowel = s.toLowerCase(Locale.ROOT).matches(".*[aeiouy].*");
        if (s.length() == 2) return !vowel || !s.equals(s.toLowerCase(Locale.ROOT));
        return s.length() == 3 && !vowel;
    }

    /** The names of quantities on this page: whatever stands next to a sign in any of its lines. */
    static Set<String> symbols(List<String> lines) {
        Set<String> out = new HashSet<>(), labels = new HashSet<>();
        for (String line : lines) {
            String[] t = tokens(line);
            // A letter by itself is a label, as on the axes of a drawing.
            if (t.length == 1 && t[0].matches("[A-Z]")) labels.add(t[0]);
            for (int k = 0; k < t.length; k++) {
                String s = strip(t[k]);
                if (likeSymbol(s) && (k > 0 && sign(t[k - 1]) || k + 1 < t.length && sign(t[k + 1]))) out.add(s);
            }
        }
        // These are words as well: only next to a sign are they symbols.
        out.removeAll(Arrays.asList("a", "A", "I", "i", "e", "E", "o", "O", "y", "Y", "u", "U", "à", "é"));
        labels.removeAll(Arrays.asList("A", "I"));
        out.addAll(labels);
        return out;
    }

    private static int[] kinds(String[] t, Set<String> symbols) {
        int[] kind = new int[t.length];
        for (int k = 0; k < t.length; k++) {
            String s = strip(t[k]);
            boolean bySign = k > 0 && sign(t[k - 1]) || k + 1 < t.length && sign(t[k + 1]);
            boolean afterNumber = k > 0 && strip(t[k - 1]).matches(".*\\d");
            if (s.isEmpty()) kind[k] = WEAK_OP;
            else if (OP_ONLY.matcher(s).matches()) kind[k] = "→←⇒·*".contains(s) ? WEAK_OP : OP;
            else if (s.matches("[-−–—/•|]+")) kind[k] = WEAK_OP;
            else if (ADDRESS.matcher(s).matches()) kind[k] = SYMBOL;
            else if (NUM.matcher(s).matches()) kind[k] = NUMBER;
            else if (s.equals("x") && afterNumber && k + 1 < t.length && strip(t[k + 1]).matches("\\d.*")) kind[k] = OP;
            else if (s.equals("I") && t[k].equals("I") && k + 1 < t.length && t[k + 1].matches("\\(\\p{Lu}.*")) kind[k] = SYMBOL; // "I (Current)"
            else if (UNIT_RATE.matcher(s).matches() || afterNumber && !s.equals("pm") && UNIT_ONLY.matcher(s).matches()) kind[k] = UNIT;
            else if (afterNumber && s.length() == 2 && likeSymbol(s)) kind[k] = UNIT; // a unit read wrongly
            else if (ORDINAL.matcher(s).matches()) kind[k] = WORD;
            else if (STRONG_INSIDE.matcher(s).find() || s.matches(".*\\d.*")) kind[k] = SYMBOL;
            else if (bySign && likeSymbol(s) || symbols.contains(s) || FUNCTIONS.contains(s)
                    || k > 0 && s.length() == 1 && FUNCTIONS.contains(strip(t[k - 1]))
                    || s.matches("[a-zA-Z]/[a-zA-Z]") && !s.matches("(?i)w/o|n/a|i/o|a/c|c/o")
                    || s.matches("[B-DF-HJ-NP-TV-XZ]") || GREEK.matcher(s).matches()) kind[k] = SYMBOL;
            else kind[k] = LETTERS.matcher(s.replaceAll("[^\\p{L}]", "")).matches() ? WORD : WEAK_OP;
        }
        return kind;
    }

    /** True when there are no words in it: an equation, a number, a label such as "X". */
    static boolean nothingToTranslate(String text, Set<String> symbols) {
        String[] t = tokens(text);
        int[] kind = kinds(t, symbols);
        for (int k = 0; k < t.length; k++) if (kind[k] == WORD && (t.length > 1 || strip(t[k]).length() > 1)) return false;
        return true;
    }

    /** A line that is an equation: a sign in it, and no words. */
    static boolean equation(String line, Set<String> symbols) {
        if (!nothingToTranslate(line, symbols)) return false;
        for (String w : tokens(line)) if (sign(w) || STRONG_INSIDE.matcher(w).find()) return true;
        return false;
    }

    /** Cuts a text into what is kept and what is translated. */
    static List<Part> parts(String text, Set<String> symbols) {
        String[] t = tokens(text);
        int[] kind = kinds(t, symbols);
        List<Part> out = new ArrayList<>();
        List<String[]> open = new ArrayList<>(); // the segment being built: {text, "held" or null}
        int k = 0;
        while (k < t.length) {
            int end = k;
            boolean strong = false;
            while (end < t.length && kind[end] != WORD) {
                strong |= kind[end] == SYMBOL || kind[end] == UNIT || kind[end] == OP;
                end++;
            }
            if (!strong) { // words, and plain numbers, which the translator handles well
                int stop = Math.max(end, k + 1);
                for (; k < stop; k++) open.add(new String[]{t[k], null});
                continue;
            }
            StringBuilder run = new StringBuilder();
            for (int j = k; j < end; j++) {
                String w = t[j];
                // The reader takes µ for u.
                if (kind[j] == UNIT && strip(w).equals("us")) w = w.replace("us", "µs");
                run.append(j > k ? " " : "").append(w);
            }
            // "B = bits in one block": the words after the sign are a text of their own.
            if (kind[k] == OP || kind[end - 1] == OP) {
                close(open, out);
                out.add(new Part(true, run.toString(), run.toString()));
            } else {
                open.add(new String[]{run.toString(), "held"});
            }
            k = end;
        }
        close(open, out);
        return out;
    }

    private static void close(List<String[]> open, List<Part> out) {
        // What is kept at either end needs no stand-in.
        while (!open.isEmpty() && open.get(0)[1] != null) {
            String s = open.remove(0)[0];
            out.add(new Part(true, s, s));
        }
        List<Part> tail = new ArrayList<>();
        while (!open.isEmpty() && open.get(open.size() - 1)[1] != null) {
            String s = open.remove(open.size() - 1)[0];
            tail.add(0, new Part(true, s, s));
        }
        if (!open.isEmpty()) {
            StringBuilder sb = new StringBuilder(), plain = new StringBuilder();
            for (String[] o : open) plain.append(plain.length() > 0 ? " " : "").append(o[0]);
            List<String> held = new ArrayList<>(), marks = new ArrayList<>();
            int next = 701;
            for (String[] o : open) {
                if (sb.length() > 0) sb.append(' ');
                if (o[1] == null) {
                    sb.append(o[0]);
                    continue;
                }
                while (plain.indexOf(String.valueOf(next)) >= 0) next++;
                Matcher end = Pattern.compile("[.,;:!?]+$").matcher(o[0]);
                String after = end.find() ? end.group() : "";
                held.add(o[0].substring(0, o[0].length() - after.length()));
                marks.add(String.valueOf(next));
                sb.append(next++).append(after);
            }
            Part p = new Part(false, sb.toString(), plain.toString());
            p.held.addAll(held);
            p.marks.addAll(marks);
            out.add(p);
        }
        out.addAll(tail);
        open.clear();
    }

    /** Puts what was held back in place of the stand-in numbers, or returns null when one was lost. */
    static String restore(String translated, Part p, boolean rtl) {
        String s = translated;
        if (p.held.isEmpty()) return s;
        StringBuilder digits = new StringBuilder(s); // ٧٠١ is 701
        for (int k = 0; k < digits.length(); k++) {
            char c = digits.charAt(k);
            if (c >= '٠' && c <= '٩') digits.setCharAt(k, (char) (c - '٠' + '0'));
            else if (c >= '۰' && c <= '۹') digits.setCharAt(k, (char) (c - '۰' + '0'));
        }
        s = digits.toString();
        for (int k = 0; k < p.marks.size(); k++) {
            Matcher m = Pattern.compile("(?<![\\d.,])" + p.marks.get(k) + "(?!\\d|[.,]\\d)").matcher(s);
            if (!m.find()) return null;
            int a = m.start(), b = m.end();
            if (m.find()) return null;
            s = s.substring(0, a) + isolate(p.held.get(k), rtl) + s.substring(b);
        }
        return s;
    }

    /** The parts of a segment whose stand-ins were lost: each stretch of words by itself. */
    static List<Part> split(Part p) {
        List<Part> out = new ArrayList<>();
        String rest = p.text;
        for (int k = 0; k < p.marks.size(); k++) {
            int at = rest.indexOf(p.marks.get(k));
            String before = rest.substring(0, at).trim();
            if (!before.isEmpty()) out.add(new Part(false, before, before));
            rest = rest.substring(at + p.marks.get(k).length());
            Matcher m = Pattern.compile("^[.,;:!?]+").matcher(rest);
            String after = m.find() ? m.group() : "";
            rest = rest.substring(after.length());
            out.add(new Part(true, p.held.get(k) + after, p.held.get(k)));
        }
        if (!rest.trim().isEmpty()) out.add(new Part(false, rest.trim(), rest.trim()));
        return out;
    }

    private static final char LRI = '\u2066', PDI = '\u2069', LRM = '\u200E', RLM = '\u200F';
    private static final Pattern ARABIC = Pattern.compile("[\\p{InArabic}\\p{InHebrew}]");

    /** Keeps an equation left-to-right inside Arabic; signs at its ends join it to the words around it. */
    static String isolate(String s, boolean rtl) {
        if (!rtl) return s;
        Matcher m = Pattern.compile("^([\\s" + SIGNS + "]*)(.*?)([\\s" + SIGNS + ".,;:!?]*)$").matcher(s);
        if (!m.matches() || m.group(2).isEmpty()) return s;
        return m.group(1) + LRI + m.group(2) + PDI + m.group(3).replace(',', '،');
    }

    /** Joins the translated parts. A text that opens with a sign goes on from the equation on its left. */
    static String join(List<String> parts, String original, boolean rtl) {
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (s.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(s);
        }
        if (!rtl) return sb.toString();
        if (!sign(tokens(original)[0])) { // arrows between words point the way the words run
            boolean inside = false;
            for (int k = 0; k < sb.length(); k++) {
                char c = sb.charAt(k);
                if (c == LRI) inside = true;
                else if (c == PDI) inside = false;
                else if (c == '→' && !inside) sb.setCharAt(k, '←');
            }
        }
        if (sign(tokens(original)[0])) return LRM + sb.toString();
        // Right-to-left even when it opens with a symbol or a name in Latin letters.
        return ARABIC.matcher(sb).find() ? RLM + sb.toString() : sb.toString();
    }

    /** Whether a translation says anything new; if not, the screen is better left as it is. */
    static boolean changed(String text, String translated, boolean rtl) {
        if (rtl) return ARABIC.matcher(translated).find();
        return !text.replaceAll("[^\\p{L}\\d]", "").equalsIgnoreCase(translated.replaceAll("[^\\p{L}\\d]", ""));
    }

    /** Without the invisible direction marks, for copying. */
    static String clean(String s) {
        return s.replaceAll("[\u2066\u2069\u200E\u200F]", "");
    }
}
