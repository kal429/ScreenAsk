package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import static com.darkachli.screenask.MathText.*;

/**
 * Draws calculator text the way the fx-991ES PLUS Math display does: fractions stacked over a bar,
 * powers raised and smaller, roots under a radical sign, ∫ and Σ with their limits, |x|, matrices,
 * and empty slots as dotted boxes. With a caret index it also draws the cursor.
 */
final class MathView extends View {

    private String text = "";
    private int caret = -1;
    private final boolean alignEnd;
    private final float baseSize;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotted = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean caretOn = true;
    private boolean insertCaret; // after INS: ▶ instead of the line

    // Found while drawing.
    private float caretX, caretTop, caretBottom;
    private boolean caretFound;

    // The last drawn layout, for finding where a tap lands.
    private Row lastRow;
    private float lastX, lastY;
    private boolean hitting;
    private float hitX, hitY, hitBest;
    private int hitIndex;

    /** sizePx: the height of the text when there is room for it. */
    MathView(Context c, float sizePx, boolean alignEnd) {
        super(c);
        this.alignEnd = alignEnd;
        this.baseSize = sizePx;
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        line.setStyle(Paint.Style.STROKE);
        dotted.setStyle(Paint.Style.STROKE);
        setColor(0xFF1A1C19);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    void setColor(int color) {
        paint.setColor(color);
        line.setColor(color);
        dotted.setColor(color);
        invalidate();
    }

    void setInsertCaret(boolean on) {
        insertCaret = on;
        invalidate();
    }

    void set(String text, int caret) {
        this.text = text == null ? "" : text;
        this.caret = caret;
        caretOn = true;
        invalidate();
        removeCallbacks(blink);
        if (caret >= 0) postDelayed(blink, 530);
    }

    String text() {
        return text;
    }

    private final Runnable blink = new Runnable() {
        @Override
        public void run() {
            caretOn = !caretOn;
            invalidate();
            if (caret >= 0) postDelayed(this, 530);
        }
    };

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(blink);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        float size = baseSize;
        Row row = null;
        // Shrink until it fits the height (and, for answers, the width).
        for (int k = 0; k < 8; k++) {
            row = parse(text, 0, text.length(), size);
            row.top = true;
            row.measure(0);
            boolean fitsH = row.asc + row.desc <= h;
            boolean fitsW = !alignEnd || row.w <= w;
            if (fitsH && fitsW) break;
            size *= 0.88f;
        }
        float y = getPaddingTop() + (h - row.asc - row.desc) / 2 + row.asc;
        float x;
        if (alignEnd) {
            x = getPaddingLeft() + w - row.w;
        } else {
            x = getPaddingLeft();
            // Keep the cursor in view on long lines.
            caretFound = false;
            row.locate(0, y);
            if (caretFound && caretX > w - size * 0.5f) x -= caretX - (w - size * 0.5f);
        }
        caretFound = false;
        row.draw(c, x, y);
        lastRow = row;
        lastX = x;
        lastY = y;
        if (caret >= 0 && caretFound && caretOn) {
            line.setStrokeWidth(Math.max(2f, baseSize * 0.08f));
            if (insertCaret) {
                float mid = (caretTop + caretBottom) / 2, r = (caretBottom - caretTop) * 0.22f;
                Path p = new Path();
                p.moveTo(caretX, mid - r);
                p.lineTo(caretX + r * 1.4f, mid);
                p.lineTo(caretX, mid + r);
                p.close();
                c.drawPath(p, paint);
            } else {
                c.drawLine(caretX, caretTop, caretX, caretBottom, line);
            }
        }
    }

    // ---------- Building the boxes ----------

    private Row parse(String s, int from, int to, float size) {
        Row row = new Row(from, to, size);
        int k = from;
        while (k < to) {
            char ch = s.charAt(k);
            if (ch == MAT) {
                int close = Math.min(closeOf(s, k), to);
                int rows = s.charAt(k + 1), cols = s.charAt(k + 2);
                List<Row> cells = new ArrayList<>();
                int start = k + 3, depth = 0;
                for (int j = start; j <= close; j++) {
                    char cj = j < s.length() ? s.charAt(j) : END;
                    if (isOpen(cj)) depth++;
                    else if (cj == END && depth > 0) depth--;
                    else if ((cj == SEP && depth == 0) || j == close) {
                        cells.add(parse(s, start, j, size * 0.85f));
                        start = j + 1;
                    }
                }
                row.add(new Matrix(k, rows, cols, cells, size));
                k = close + 1;
            } else if (isOpen(ch)) {
                int[] b = slotBounds(s, k);
                int n = b.length - 1;
                if (b[n] <= k) b[n] = to;
                float sub = ch == FRAC || ch == MIXED ? size * 0.9f : size * 0.68f;
                Row[] slot = new Row[n];
                for (int j = 0; j < n; j++) {
                    int end = j + 1 < n ? b[j + 1] - 1 : b[n];
                    float sz = size;
                    if (ch == FRAC) sz = sub;
                    else if (ch == MIXED) sz = j == 0 ? size : sub;
                    else if (ch == POW || (ch == POWB && j == 1) || (ch == ROOT && j == 0) || (ch == LOGB && j == 0)) sz = sub;
                    else if ((ch == INTEG || ch == SUM) && j > 0) sz = sub;
                    else if (ch == DIFF && j == 1) sz = sub;
                    slot[j] = parse(s, b[j], end, Math.max(sz, baseSize * 0.4f));
                }
                row.add(new Template(ch, k, slot, size));
                k = b[n] + 1;
            } else if (ch == EXP10 || ch == TIMES && s.startsWith("×10" + POW, k)) {
                row.add(new TimesTen(k, size));
                k += ch == EXP10 ? 1 : 3;
            } else {
                row.add(new Glyph(k, display(ch), size));
                k++;
            }
        }
        return row;
    }

    /**
     * The cursor position nearest a tap at (x, y), in the text given to {@link #set}: anywhere in the line,
     * also inside a fraction, a power or a root. -1 when nothing is drawn yet.
     */
    int caretAt(float x, float y) {
        if (lastRow == null) return -1;
        int keep = caret;
        hitting = true;
        hitX = x;
        hitY = y;
        hitBest = Float.MAX_VALUE;
        hitIndex = -1;
        for (int i = 0; i <= text.length(); i++) {
            caret = i;
            lastRow.locate(lastX, lastY);
        }
        hitting = false;
        caret = keep;
        return hitIndex;
    }

    private void recordCaret(float x, float y, float size) {
        if (hitting) {
            float top = y - size * 0.82f, bottom = y + size * 0.18f;
            float dy = hitY < top ? top - hitY : hitY > bottom ? hitY - bottom : 0;
            float d = Math.abs(hitX - x) + 2 * dy;
            if (d < hitBest) {
                hitBest = d;
                hitIndex = caret;
            }
            return;
        }
        caretFound = true;
        caretX = x;
        caretTop = y - size * 0.82f;
        caretBottom = y + size * 0.18f;
    }

    // ---------- Boxes ----------

    private abstract class Box {
        final int at;
        final float size;
        float w, asc, desc;

        Box(int at, float size) {
            this.at = at;
            this.size = size;
        }

        /** prevAsc: height of what stands before, so a power can sit above it. */
        abstract void measure(float prevAsc);

        abstract void draw(Canvas c, float x, float y);

        /** Like draw, but only finds the caret. */
        void locate(float x, float y) {
        }
    }

    private final class Row extends Box {
        final int end;
        boolean top; // the whole line: empty, it shows only the cursor, not a dotted box
        final List<Box> items = new ArrayList<>();
        float[] xs;

        Row(int start, int end, float size) {
            super(start, size);
            this.end = end;
        }

        void add(Box b) {
            items.add(b);
        }

        @Override
        void measure(float prevAsc) {
            xs = new float[items.size()];
            float x = 0, a = 0, d = 0, before = size * 0.72f;
            for (int k = 0; k < items.size(); k++) {
                Box b = items.get(k);
                b.measure(before);
                xs[k] = x;
                x += b.w;
                a = Math.max(a, b.asc);
                d = Math.max(d, b.desc);
                before = b.asc;
            }
            if (items.isEmpty()) { // an empty slot: a dotted box
                x = size * 0.55f;
                a = size * 0.72f;
                d = size * 0.06f;
            }
            w = x;
            asc = Math.max(a, size * 0.72f);
            desc = Math.max(d, size * 0.2f);
        }

        @Override
        void draw(Canvas c, float x, float y) {
            if (items.isEmpty() && top) {
                if (caret == at) recordCaret(x, y, size);
                return;
            }
            if (items.isEmpty()) {
                dotted.setStrokeWidth(Math.max(1.5f, size * 0.06f));
                dotted.setPathEffect(new DashPathEffect(new float[]{size * 0.07f, size * 0.07f}, 0));
                float inset = size * 0.06f;
                c.drawRect(x + inset, y - size * 0.68f, x + w - inset, y + size * 0.02f, dotted);
                if (caret == at) recordCaret(x, y, size);
                return;
            }
            for (int k = 0; k < items.size(); k++) {
                Box b = items.get(k);
                if (caret == b.at) recordCaret(x + xs[k], y, size);
                b.draw(c, x + xs[k], y);
            }
            if (caret == end) recordCaret(x + w, y, size);
        }

        @Override
        void locate(float x, float y) {
            if (items.isEmpty()) {
                if (caret == at) recordCaret(x, y, size);
                return;
            }
            for (int k = 0; k < items.size(); k++) {
                Box b = items.get(k);
                if (caret == b.at) recordCaret(x + xs[k], y, size);
                b.locate(x + xs[k], y);
            }
            if (caret == end) recordCaret(x + w, y, size);
        }
    }

    private final class Glyph extends Box {
        final String s;

        Glyph(int at, String s, float size) {
            super(at, size);
            this.s = s;
        }

        @Override
        void measure(float prevAsc) {
            paint.setTextSize(size);
            w = paint.measureText(s);
            asc = size * 0.72f;
            desc = size * 0.2f;
        }

        @Override
        void draw(Canvas c, float x, float y) {
            paint.setTextSize(size);
            c.drawText(s, x, y, paint);
        }
    }

    /** ×10 as the real display writes it for the ×10ˣ key: a narrow, smaller 10. */
    private final class TimesTen extends Box {
        private float cross;

        TimesTen(int at, float size) {
            super(at, size);
        }

        @Override
        void measure(float prevAsc) {
            paint.setTextSize(size * 0.8f);
            cross = paint.measureText("×");
            paint.setTextSize(size * 0.72f);
            paint.setTextScaleX(0.78f);
            w = cross + paint.measureText("10") + size * 0.06f;
            paint.setTextScaleX(1);
            asc = size * 0.72f;
            desc = size * 0.2f;
        }

        @Override
        void draw(Canvas c, float x, float y) {
            paint.setTextSize(size * 0.8f);
            c.drawText("×", x, y, paint);
            paint.setTextSize(size * 0.72f);
            paint.setTextScaleX(0.78f);
            c.drawText("10", x + cross, y, paint);
            paint.setTextScaleX(1);
        }
    }

    private final class Template extends Box {
        final char kind;
        final Row[] slot;
        private float raise, axis, gap, a1, a2; // layout helpers

        Template(char kind, int at, Row[] slot, float size) {
            super(at, size);
            this.kind = kind;
            this.slot = slot;
        }

        private float text(String t, float sz) {
            paint.setTextSize(sz);
            return paint.measureText(t);
        }

        @Override
        void measure(float prevAsc) {
            for (Row r : slot) r.measure(0);
            gap = size * 0.12f;
            axis = size * 0.3f;
            float pad = size * 0.12f;
            switch (kind) {
                case FRAC: {
                    Row n = slot[0], d = slot[1];
                    w = Math.max(n.w, d.w) + pad * 2;
                    asc = axis + gap + n.desc + n.asc;
                    desc = Math.max(0, -axis + gap + d.asc + d.desc);
                    break;
                }
                case MIXED: {
                    Row whole = slot[0], n = slot[1], d = slot[2];
                    a1 = whole.w + size * 0.08f;
                    w = a1 + Math.max(n.w, d.w) + pad * 2;
                    asc = Math.max(whole.asc, axis + gap + n.desc + n.asc);
                    desc = Math.max(whole.desc, -axis + gap + d.asc + d.desc);
                    break;
                }
                case POW: {
                    Row e = slot[0];
                    raise = Math.max(size * 0.45f, prevAsc - e.asc * 0.45f);
                    w = e.w + size * 0.04f;
                    asc = raise + e.asc;
                    desc = Math.max(0, e.desc - raise);
                    break;
                }
                case POWB: {
                    Row b = slot[0], e = slot[1];
                    raise = Math.max(size * 0.45f, b.asc - e.asc * 0.45f);
                    w = b.w + e.w + size * 0.06f;
                    asc = Math.max(b.asc, raise + e.asc);
                    desc = Math.max(b.desc, e.desc - raise);
                    break;
                }
                case SQRT: {
                    Row r = slot[0];
                    a1 = size * 0.55f; // radical sign width
                    w = a1 + r.w + pad;
                    asc = r.asc + gap * 1.5f;
                    desc = r.desc;
                    break;
                }
                case ROOT: {
                    Row idx = slot[0], r = slot[1];
                    a1 = size * 0.55f;
                    a2 = Math.max(0, idx.w - a1 * 0.45f); // room for the index
                    w = a2 + a1 + r.w + pad;
                    asc = Math.max(r.asc + gap * 1.5f, size * 0.35f + idx.asc + idx.desc);
                    desc = r.desc;
                    break;
                }
                case LOGB: {
                    Row base = slot[0], r = slot[1];
                    a1 = text("log", size);
                    a2 = text("(", size);
                    w = a1 + base.w + a2 + r.w + a2;
                    asc = Math.max(size * 0.72f, r.asc);
                    desc = Math.max(r.desc, size * 0.25f + base.asc * 0.4f + base.desc);
                    break;
                }
                case INTEG: {
                    Row f = slot[0], lo = slot[1], hi = slot[2];
                    a1 = text("∫", size * 1.4f);
                    a2 = Math.max(lo.w, hi.w);
                    w = a1 + a2 + size * 0.1f + f.w + text("dx", size) + size * 0.1f;
                    asc = Math.max(f.asc, size * 0.75f + hi.asc + hi.desc);
                    desc = Math.max(f.desc, size * 0.25f + lo.asc + lo.desc);
                    break;
                }
                case DIFF: {
                    Row f = slot[0], at = slot[1];
                    float small = size * 0.68f;
                    a1 = text("dx", small) + pad;
                    a2 = text("(", size);
                    float bar = text("|", size);
                    w = a1 + a2 + f.w + a2 + bar + text("x=", small) + at.w;
                    asc = Math.max(f.asc, axis + gap + small * 0.9f);
                    desc = Math.max(Math.max(f.desc, -axis + gap + small * 0.9f), size * 0.2f + at.asc * 0.5f + at.desc);
                    break;
                }
                case SUM: {
                    Row f = slot[0], lo = slot[1], hi = slot[2];
                    float small = size * 0.68f;
                    float sigma = text("Σ", size * 1.3f);
                    a1 = Math.max(sigma, Math.max(hi.w, text("x=", small) + lo.w));
                    a2 = text("(", size);
                    w = a1 + size * 0.06f + a2 + f.w + a2;
                    asc = Math.max(f.asc, size * 0.95f + hi.asc + hi.desc);
                    desc = Math.max(f.desc, size * 0.35f + lo.asc + lo.desc);
                    break;
                }
                case ABS: {
                    Row r = slot[0];
                    a1 = size * 0.18f;
                    w = a1 * 2 + r.w + size * 0.08f;
                    asc = r.asc + size * 0.06f;
                    desc = r.desc + size * 0.04f;
                    break;
                }
                default:
                    w = 0;
                    asc = size * 0.72f;
                    desc = size * 0.2f;
            }
        }

        @Override
        void draw(Canvas c, float x, float y) {
            layout(c, x, y);
        }

        @Override
        void locate(float x, float y) {
            layout(null, x, y);
        }

        /** Draws when c is set; with c null it only finds where the slots are, for the caret. */
        private void layout(Canvas c, float x, float y) {
            float pad = size * 0.12f;
            line.setStrokeWidth(Math.max(1.5f, size * 0.065f));
            switch (kind) {
                case FRAC: {
                    Row n = slot[0], d = slot[1];
                    float barY = y - axis;
                    if (c != null) c.drawLine(x + size * 0.04f, barY, x + w - size * 0.04f, barY, line);
                    put(c, n, x + (w - n.w) / 2, barY - gap - n.desc);
                    put(c, d, x + (w - d.w) / 2, barY + gap + d.asc);
                    break;
                }
                case MIXED: {
                    Row whole = slot[0], n = slot[1], d = slot[2];
                    put(c, whole, x, y);
                    float fx = x + a1, fw = w - a1, barY = y - axis;
                    if (c != null) c.drawLine(fx + size * 0.04f, barY, fx + fw - size * 0.04f, barY, line);
                    put(c, n, fx + (fw - n.w) / 2, barY - gap - n.desc);
                    put(c, d, fx + (fw - d.w) / 2, barY + gap + d.asc);
                    break;
                }
                case POW:
                    put(c, slot[0], x + size * 0.02f, y - raise);
                    break;
                case POWB:
                    put(c, slot[0], x, y);
                    put(c, slot[1], x + slot[0].w + size * 0.04f, y - raise);
                    break;
                case SQRT:
                    radical(c, x, y, slot[0]);
                    break;
                case ROOT: {
                    Row idx = slot[0];
                    put(c, idx, x, y - size * 0.35f - idx.desc);
                    radical(c, x + a2, y, slot[1]);
                    break;
                }
                case LOGB: {
                    Row base = slot[0], r = slot[1];
                    label(c, "log", x, y, size);
                    put(c, base, x + a1, y + size * 0.25f + base.asc * 0.4f);
                    float bx = x + a1 + base.w;
                    label(c, "(", bx, y, size);
                    put(c, r, bx + a2, y);
                    label(c, ")", bx + a2 + r.w, y, size);
                    break;
                }
                case INTEG: {
                    Row f = slot[0], lo = slot[1], hi = slot[2];
                    label(c, "∫", x, y + size * 0.15f, size * 1.4f);
                    float lx = x + a1;
                    put(c, hi, lx, y - size * 0.75f - hi.desc);
                    put(c, lo, lx, y + size * 0.25f + lo.asc);
                    float fx = lx + a2 + size * 0.1f;
                    put(c, f, fx, y);
                    label(c, "dx", fx + f.w + size * 0.1f, y, size);
                    break;
                }
                case DIFF: {
                    Row f = slot[0], at = slot[1];
                    float small = size * 0.68f, barY = y - axis;
                    if (c != null) {
                        paint.setTextSize(small);
                        float dw = paint.measureText("d"), xw = paint.measureText("dx");
                        c.drawText("d", x + (a1 - dw) / 2, barY - gap, paint);
                        c.drawLine(x + size * 0.04f, barY, x + a1 - size * 0.04f, barY, line);
                        c.drawText("dx", x + (a1 - xw) / 2, barY + gap + small * 0.72f, paint);
                    }
                    float fx = x + a1;
                    label(c, "(", fx, y, size);
                    put(c, f, fx + a2, y);
                    float bx = fx + a2 + f.w;
                    label(c, ")", bx, y, size);
                    float barX = bx + a2;
                    label(c, "|", barX, y, size);
                    paint.setTextSize(small);
                    float sx = barX + paint.measureText("|") + size * 0.02f;
                    float subY = y + size * 0.2f + at.asc * 0.5f;
                    label(c, "x=", sx, subY, small);
                    paint.setTextSize(small);
                    put(c, at, sx + paint.measureText("x="), subY);
                    break;
                }
                case SUM: {
                    Row f = slot[0], lo = slot[1], hi = slot[2];
                    float small = size * 0.68f;
                    paint.setTextSize(size * 1.3f);
                    float sigma = paint.measureText("Σ");
                    label(c, "Σ", x + (a1 - sigma) / 2, y + size * 0.2f, size * 1.3f);
                    put(c, hi, x + (a1 - hi.w) / 2, y - size * 0.95f - hi.desc);
                    paint.setTextSize(small);
                    float xw = paint.measureText("x=");
                    float lx = x + (a1 - xw - lo.w) / 2, ly = y + size * 0.35f + lo.asc;
                    label(c, "x=", lx, ly, small);
                    put(c, lo, lx + xw, ly);
                    float fx = x + a1 + size * 0.06f;
                    label(c, "(", fx, y, size);
                    put(c, f, fx + a2, y);
                    label(c, ")", fx + a2 + f.w, y, size);
                    break;
                }
                case ABS: {
                    Row r = slot[0];
                    if (c != null) {
                        float top = y - asc, bottom = y + desc;
                        c.drawLine(x + a1 / 2, top, x + a1 / 2, bottom, line);
                        c.drawLine(x + w - a1 / 2, top, x + w - a1 / 2, bottom, line);
                    }
                    put(c, r, x + a1 + size * 0.04f, y);
                    break;
                }
                default:
                    break;
            }
        }

        private void radical(Canvas c, float x, float y, Row r) {
            float top = y - r.asc - gap;
            if (c != null) {
                Path p = new Path();
                p.moveTo(x + a1 * 0.05f, y - size * 0.32f);
                p.lineTo(x + a1 * 0.28f, y - size * 0.4f);
                p.lineTo(x + a1 * 0.55f, y + r.desc * 0.7f);
                p.lineTo(x + a1 * 0.92f, top);
                p.lineTo(x + w - size * 0.02f, top);
                c.drawPath(p, line);
            }
            put(c, r, x + a1, y);
        }

        private void put(Canvas c, Row r, float x, float y) {
            if (c != null) r.draw(c, x, y);
            else r.locate(x, y);
        }

        private void label(Canvas c, String t, float x, float y, float sz) {
            if (c == null) return;
            paint.setTextSize(sz);
            c.drawText(t, x, y, paint);
        }
    }

    /** A matrix or vector answer: cells in a grid between square brackets. */
    private final class Matrix extends Box {
        final int rows, cols;
        final List<Row> cells;
        float[] colW, rowA, rowD;

        Matrix(int at, int rows, int cols, List<Row> cells, float size) {
            super(at, size);
            this.rows = rows;
            this.cols = cols;
            this.cells = cells;
        }

        @Override
        void measure(float prevAsc) {
            colW = new float[cols];
            rowA = new float[rows];
            rowD = new float[rows];
            for (int r = 0; r < rows; r++) {
                for (int k = 0; k < cols; k++) {
                    int idx = r * cols + k;
                    if (idx >= cells.size()) continue;
                    Row cell = cells.get(idx);
                    cell.measure(0);
                    colW[k] = Math.max(colW[k], cell.w);
                    rowA[r] = Math.max(rowA[r], cell.asc);
                    rowD[r] = Math.max(rowD[r], cell.desc);
                }
            }
            float gapX = size * 0.6f, h = 0;
            w = size * 0.5f;
            for (float cw : colW) w += cw + gapX;
            w += size * 0.5f - gapX;
            for (int r = 0; r < rows; r++) h += rowA[r] + rowD[r] + size * 0.15f;
            asc = h / 2 + size * 0.3f;
            desc = h - asc + size * 0.3f;
        }

        @Override
        void draw(Canvas c, float x, float y) {
            line.setStrokeWidth(Math.max(1.5f, size * 0.06f));
            float top = y - asc + size * 0.1f, bottom = y + desc - size * 0.1f, tick = size * 0.2f;
            c.drawLine(x + size * 0.15f, top, x + size * 0.15f, bottom, line);
            c.drawLine(x + size * 0.15f, top, x + size * 0.15f + tick, top, line);
            c.drawLine(x + size * 0.15f, bottom, x + size * 0.15f + tick, bottom, line);
            float rx = x + w - size * 0.15f;
            c.drawLine(rx, top, rx, bottom, line);
            c.drawLine(rx, top, rx - tick, top, line);
            c.drawLine(rx, bottom, rx - tick, bottom, line);
            float cy = top + size * 0.2f;
            for (int r = 0; r < rows; r++) {
                cy += rowA[r];
                float cx = x + size * 0.5f;
                for (int k = 0; k < cols; k++) {
                    int idx = r * cols + k;
                    if (idx < cells.size()) {
                        Row cell = cells.get(idx);
                        cell.draw(c, cx + colW[k] - cell.w, cy);
                    }
                    cx += colW[k] + size * 0.6f;
                }
                cy += rowD[r] + size * 0.15f;
            }
        }
    }
}
