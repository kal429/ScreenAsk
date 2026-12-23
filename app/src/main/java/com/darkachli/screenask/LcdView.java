package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import static com.darkachli.screenask.MathText.*;

/**
 * The calculator's display when it is not a plain calculation: menus and messages, the tables of EQN,
 * MATRIX, VECTOR, STAT and TABLE, and the three-line SOLVE answer. Menu items and cells can also be tapped.
 */
final class LcdView extends View {

    interface Tapped {
        void run();
    }

    private final CasioCore core;
    private final Tapped after;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint box = new Paint();
    private int ink = 0xFF1A1C19;
    private static final int PAPER = 0xFFC9D2C1;

    // Where the cells were last drawn, for taps.
    private float gridLeft, gridTop, colWidth, rowHeight;
    private int firstRow, firstCol, rowsShown, colsShown;

    LcdView(Context c, CasioCore core, Tapped after) {
        super(c);
        this.core = core;
        this.after = after;
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    void setColor(int color) {
        ink = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        p.setColor(ink);
        box.setColor(ink);
        switch (core.screen()) {
            case CasioCore.TEXT:
                drawText(c);
                break;
            case CasioCore.GRID:
                drawGrid(c);
                break;
            case CasioCore.SOLVED:
                drawSolved(c);
                break;
            default:
                break;
        }
    }

    /** Raised digits as characters, since these screens are plain text. */
    private static String flat(String t) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char ch : t.toCharArray()) {
            if (ch == POW) up = true;
            else if (ch == END) up = false;
            else if (isMarker(ch)) continue;
            else if (up && ch >= '0' && ch <= '9') b.append("⁰¹²³⁴⁵⁶⁷⁸⁹".charAt(ch - '0'));
            else if (up && ch == MINUS) b.append('⁻');
            else b.append(display(ch));
        }
        return b.toString();
    }

    /** Draws t at x, made narrower if it is wider than {@code room}. */
    private float text(Canvas c, String t, float x, float y, float size, float room, Paint.Align align) {
        p.setTextSize(size);
        p.setTextScaleX(1);
        float w = p.measureText(t);
        if (w > room && w > 0) p.setTextScaleX(Math.max(0.45f, room / w));
        p.setTextAlign(align);
        c.drawText(t, x, y, p);
        float used = p.measureText(t);
        p.setTextScaleX(1);
        p.setTextAlign(Paint.Align.LEFT);
        return used;
    }

    // ---------- Menus and messages ----------

    private void drawText(Canvas c) {
        String[] lines = core.textLines();
        float h = getHeight() / 4f, size = h * 0.74f, half = getWidth() / 2f;
        boolean boxed = core.boxedNumbers();
        for (int k = 0; k < lines.length && k < 4; k++) {
            if (lines[k] == null) continue;
            String[] cols = lines[k].split("\t", -1);
            float y = h * k + h * 0.78f;
            for (int j = 0; j < cols.length; j++) {
                float x = half * j, room = (cols.length > 1 ? half : getWidth()) - size * 0.3f;
                String t = cols[j];
                if (boxed && t.length() > 2) {
                    p.setTextSize(size);
                    float w = p.measureText("0") * 1.15f;
                    c.drawRect(x, y - size * 0.82f, x + w, y + size * 0.14f, box);
                    p.setColor(PAPER);
                    text(c, t.substring(0, 1), x + w / 2, y, size, w, Paint.Align.CENTER);
                    p.setColor(ink);
                    text(c, t.substring(2), x + w * 1.15f, y, size, room - w * 1.15f, Paint.Align.LEFT);
                } else {
                    text(c, t, x, y, size, room, Paint.Align.LEFT);
                }
            }
        }
    }

    // ---------- SOLVE ----------

    private void drawSolved(Canvas c) {
        String[] s = core.solvedLines();
        float h = getHeight() / 3f, size = h * 0.72f, w = getWidth();
        text(c, flat(s[0]), 0, h * 0.75f, size, w, Paint.Align.LEFT);
        for (int k = 0; k < 2; k++) {
            float y = h * (k + 1) + h * 0.75f;
            float used = text(c, s[1 + 2 * k], 0, y, size, w, Paint.Align.LEFT);
            text(c, flat(s[2 + 2 * k]), w, y, size, w - used - size * 0.4f, Paint.Align.RIGHT);
        }
    }

    // ---------- Tables ----------

    private void drawGrid(Canvas c) {
        int rows = core.gridRows(), cols = core.gridCols(), row = core.gridRow(), col = core.gridCol();
        float w = getWidth(), h = getHeight();
        String[] heads = core.gridHeads();
        String name = core.gridName();
        float line = h / 5f, size = line * 0.8f;
        float left = core.gridRowNumbers() ? size * 1.5f : name.isEmpty() ? size * 0.4f : Math.max(size, name.length() * size * 0.62f);

        rowsShown = Math.min(3, rows);
        colsShown = Math.min(3, cols);
        firstRow = Math.max(0, Math.min(rows - rowsShown, row - rowsShown + 1 > firstRow ? row - rowsShown + 1 : Math.min(firstRow, row)));
        firstCol = Math.max(0, Math.min(cols - colsShown, col - colsShown + 1 > firstCol ? col - colsShown + 1 : Math.min(firstCol, col)));
        gridLeft = left + size * 0.25f;
        gridTop = line;
        rowHeight = line;
        colWidth = (w - gridLeft - size * 0.25f) / 3f;
        float right = gridLeft + colWidth * colsShown, bottom = gridTop + rowHeight * rowsShown;

        if (!name.isEmpty()) text(c, name, 0, line * 0.8f, size * 0.85f, left, Paint.Align.LEFT);
        for (int j = 0; j < colsShown; j++) {
            float x = gridLeft + colWidth * j;
            if (heads.length > 0) text(c, heads[firstCol + j], x + colWidth / 2, line * 0.8f, size * 0.85f, colWidth, Paint.Align.CENTER);
        }
        for (int i = 0; i < rowsShown; i++) {
            int r = firstRow + i;
            float y = gridTop + rowHeight * i;
            if (core.gridRowNumbers()) text(c, String.valueOf(r + 1), left - size * 0.1f, y + line * 0.8f, size * 0.85f, left, Paint.Align.RIGHT);
            for (int j = 0; j < colsShown; j++) {
                float x = gridLeft + colWidth * j;
                boolean on = r == row && firstCol + j == col;
                if (on) c.drawRect(x + size * 0.15f, y + line * 0.05f, x + colWidth - size * 0.15f, y + line * 0.95f, box);
                p.setColor(on ? PAPER : ink);
                text(c, flat(core.gridCell(r, firstCol + j)), x + colWidth - size * 0.3f, y + line * 0.8f, size * 0.95f,
                        colWidth - size * 0.6f, Paint.Align.RIGHT);
                p.setColor(ink);
            }
        }
        float t = Math.max(1.5f, h * 0.012f);
        if (core.gridBrackets()) {
            c.drawRect(gridLeft - t, gridTop, gridLeft, bottom, box);
            c.drawRect(right, gridTop, right + t, bottom, box);
            float tick = size * 0.13f;
            for (float y : new float[]{gridTop, bottom - t}) {
                c.drawRect(gridLeft, y, gridLeft + tick, y + t, box);
                c.drawRect(right - tick, y, right, y + t, box);
            }
        } else {
            for (int j = 0; j <= colsShown; j++) {
                float x = gridLeft + colWidth * j;
                c.drawRect(x - t / 2, line * 0.1f, x + t / 2, bottom, box);
            }
        }

        // Below: the chosen value in full, or what is being typed with its cursor.
        String v = core.gridValue();
        int caret = core.gridCaret();
        float y = h - line * 0.2f, big = size * 1.15f;
        if (caret < 0) {
            text(c, flat(v), w, y, big, w, Paint.Align.RIGHT);
        } else {
            String before = flat(v.substring(0, caret));
            p.setTextSize(big);
            float full = p.measureText(flat(v) + "0"), at = p.measureText(before);
            float shift = full > w ? Math.min(0, w - at - big) : 0;
            c.drawText(flat(v), shift, y, p);
            c.drawRect(shift + at, y - big * 0.8f, shift + at + t * 1.6f, y + big * 0.1f, box);
        }
    }

    // ---------- Touch ----------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (core.screen() == CasioCore.TEXT) {
            String[] lines = core.textLines();
            int k = (int) (y / (getHeight() / 4f));
            if (k < 0 || k >= lines.length || lines[k] == null) return true;
            String[] cols = lines[k].split("\t", -1);
            String t = cols[cols.length > 1 && x > getWidth() / 2f ? 1 : 0];
            if (t.length() < 3 || !Character.isDigit(t.charAt(0)) || t.charAt(1) != ':') return true;
            core.tapMenu(t.charAt(0) - '0');
        } else if (core.screen() == CasioCore.GRID && colWidth > 0) {
            int r = (int) Math.floor((y - gridTop) / rowHeight), j = (int) Math.floor((x - gridLeft) / colWidth);
            if (r < 0 || r >= rowsShown || j < 0 || j >= colsShown) return true;
            core.tapCell(firstRow + r, firstCol + j);
        } else {
            return true;
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        after.run();
        return true;
    }
}
