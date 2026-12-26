package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Shows the screenshot and lets the user select a rectangle, like Google's Circle to Search:
 * drag to draw a box, then drag its corners or edges to resize it, or drag inside it to move it.
 * Dragging outside the box starts a new one.
 */
public class DrawView extends View {

    public interface Listener {
        void onSelectionChanged(boolean hasSelection);
    }

    private static final int NONE = 0, NEW = 1, MOVE = 2;
    // Edge flags for resizing.
    private static final int L = 4, T = 8, R = 16, B = 32;

    private Bitmap bitmap;
    private final Matrix toView = new Matrix();
    private final Matrix toBitmap = new Matrix();
    private final RectF shown = new RectF();
    private final RectF box = new RectF();
    private boolean hasBox;
    private Rect waiting; // an area to select once this view has its size
    private Listener listener;

    private int mode = NONE;
    private int edges;
    private float downX, downY;
    private final RectF startBox = new RectF();

    private final float density;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint();

    public DrawView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2 * density);
        border.setColor(Color.WHITE);
        handle.setStyle(Paint.Style.STROKE);
        handle.setStrokeWidth(5 * density);
        handle.setStrokeCap(Paint.Cap.ROUND);
        handle.setStrokeJoin(Paint.Join.ROUND);
        handle.setColor(Color.WHITE);
        dim.setColor(0x99000000);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setBitmap(Bitmap b) {
        bitmap = b;
        updateMatrix();
        clearSelection();
    }

    public void clearSelection() {
        hasBox = false;
        box.setEmpty();
        notifyListener();
        invalidate();
    }

    /** Selects an area given in screenshot pixels, as getCropRect returns it. */
    void select(Rect area) {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) {
            waiting = area;
            return;
        }
        waiting = null;
        box.set(area);
        toView.mapRect(box);
        hasBox = true;
        notifyListener();
        invalidate();
    }

    private void notifyListener() {
        if (listener != null) listener.onSelectionChanged(hasBox);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        // Keep the box on the same part of the screenshot when the view resizes (e.g. keyboard opens).
        RectF keep = null;
        if (hasBox && bitmap != null) {
            keep = new RectF(box);
            toBitmap.mapRect(keep);
        }
        updateMatrix();
        if (waiting != null) select(waiting);
        if (keep != null) {
            toView.mapRect(keep);
            box.set(keep);
            invalidate();
        }
    }

    private void updateMatrix() {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) return;
        RectF src = new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight());
        toView.setRectToRect(src, new RectF(0, 0, getWidth(), getHeight()), Matrix.ScaleToFit.CENTER);
        toView.invert(toBitmap);
        toView.mapRect(shown, src);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        canvas.drawBitmap(bitmap, toView, bitmapPaint);
        if (!hasBox && mode != NEW) return;
        if (box.isEmpty()) return;

        // Dim everything outside the box.
        Path outside = new Path();
        outside.addRect(shown, Path.Direction.CW);
        outside.addRect(box, Path.Direction.CCW);
        canvas.drawPath(outside, dim);

        canvas.drawRect(box, border);
        float len = Math.min(24 * density, Math.min(box.width(), box.height()) / 3f);
        drawCorner(canvas, box.left, box.top, len, len);
        drawCorner(canvas, box.right, box.top, -len, len);
        drawCorner(canvas, box.left, box.bottom, len, -len);
        drawCorner(canvas, box.right, box.bottom, -len, -len);
    }

    private void drawCorner(Canvas c, float x, float y, float dx, float dy) {
        Path p = new Path();
        p.moveTo(x + dx, y);
        p.lineTo(x, y);
        p.lineTo(x, y + dy);
        c.drawPath(p, handle);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bitmap == null) return false;
        float x = clamp(e.getX(), shown.left, shown.right);
        float y = clamp(e.getY(), shown.top, shown.bottom);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                startBox.set(box);
                edges = hasBox ? edgesAt(e.getX(), e.getY()) : 0;
                if (edges != 0) mode = 0; // resize
                else if (hasBox && box.contains(e.getX(), e.getY())) mode = MOVE;
                else {
                    mode = NEW;
                    box.set(x, y, x, y);
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mode == NEW) {
                    box.set(Math.min(downX, x), Math.min(downY, y), Math.max(downX, x), Math.max(downY, y));
                } else if (mode == MOVE) {
                    float dx = clamp(e.getX() - downX, shown.left - startBox.left, shown.right - startBox.right);
                    float dy = clamp(e.getY() - downY, shown.top - startBox.top, shown.bottom - startBox.bottom);
                    box.set(startBox);
                    box.offset(dx, dy);
                } else if (edges != 0) {
                    resize(x, y);
                }
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode == NEW) {
                    float min = 24 * density;
                    hasBox = box.width() >= min && box.height() >= min;
                    if (!hasBox) box.setEmpty();
                    else performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    notifyListener();
                }
                mode = NONE;
                edges = 0;
                invalidate();
                break;
            default:
                break;
        }
        return true;
    }

    private void resize(float x, float y) {
        float min = 32 * density;
        RectF r = new RectF(startBox);
        if ((edges & L) != 0) r.left = Math.min(x, r.right - min);
        if ((edges & R) != 0) r.right = Math.max(x, r.left + min);
        if ((edges & T) != 0) r.top = Math.min(y, r.bottom - min);
        if ((edges & B) != 0) r.bottom = Math.max(y, r.top + min);
        box.set(r);
    }

    /** Which edges of the box are under the finger (corners give two edges). */
    private int edgesAt(float x, float y) {
        float slop = 28 * density;
        boolean nearX = x > box.left - slop && x < box.right + slop;
        boolean nearY = y > box.top - slop && y < box.bottom + slop;
        int f = 0;
        if (nearY && Math.abs(x - box.left) < slop) f |= L;
        if (nearY && Math.abs(x - box.right) < slop) f |= R;
        if (nearX && Math.abs(y - box.top) < slop) f |= T;
        if (nearX && Math.abs(y - box.bottom) < slop) f |= B;
        if ((f & L) != 0 && (f & R) != 0) f &= ~(x - box.left < box.right - x ? R : L);
        if ((f & T) != 0 && (f & B) != 0) f &= ~(y - box.top < box.bottom - y ? B : T);
        return f;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** The selected area in screenshot pixels, or null for the full screen. */
    public Rect getCropRect() {
        if (bitmap == null || !hasBox) return null;
        RectF b = new RectF(box);
        toBitmap.mapRect(b);
        Rect r = new Rect((int) Math.floor(b.left), (int) Math.floor(b.top),
                (int) Math.ceil(b.right), (int) Math.ceil(b.bottom));
        if (!r.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight())) return null;
        if (r.width() < 16 || r.height() < 16) return null;
        return r;
    }
}
