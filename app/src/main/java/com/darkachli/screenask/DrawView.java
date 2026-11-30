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
import android.view.MotionEvent;
import android.view.View;

/** Shows the screenshot and lets the user draw a circle around the part to send. */
public class DrawView extends View {

    public interface Listener {
        void onSelectionChanged(boolean hasSelection);
    }

    private Bitmap bitmap;
    private final Matrix toView = new Matrix();
    private final Matrix toBitmap = new Matrix();
    private final RectF shown = new RectF();
    private final Path path = new Path();
    private boolean hasSelection;
    private Listener listener;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint();

    public DrawView(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(4 * d);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(Color.WHITE);
        dim.setColor(0x99000000);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setBitmap(Bitmap b) {
        bitmap = b;
        clearSelection();
        updateMatrix();
        invalidate();
    }

    public void clearSelection() {
        path.reset();
        setHasSelection(false);
        invalidate();
    }

    private void setHasSelection(boolean v) {
        hasSelection = v;
        if (listener != null) listener.onSelectionChanged(v);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        updateMatrix();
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
        if (hasSelection) {
            Path outside = new Path(path);
            outside.setFillType(Path.FillType.INVERSE_WINDING);
            canvas.save();
            canvas.clipRect(shown);
            canvas.drawPath(outside, dim);
            canvas.restore();
        }
        if (!path.isEmpty()) canvas.drawPath(path, stroke);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bitmap == null) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                path.reset();
                path.moveTo(x, y);
                setHasSelection(false);
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getHistorySize(); i++) path.lineTo(e.getHistoricalX(i), e.getHistoricalY(i));
                path.lineTo(x, y);
                break;
            case MotionEvent.ACTION_UP:
                path.lineTo(x, y);
                path.close();
                setHasSelection(getCropRect() != null);
                if (!hasSelection) path.reset();
                break;
            case MotionEvent.ACTION_CANCEL:
                path.reset();
                setHasSelection(false);
                break;
            default:
                return true;
        }
        invalidate();
        return true;
    }

    /** The selected area in screenshot pixels, or null for the full screen. */
    public Rect getCropRect() {
        if (bitmap == null || path.isEmpty()) return null;
        RectF b = new RectF();
        path.computeBounds(b, true);
        toBitmap.mapRect(b);
        Rect r = new Rect((int) Math.floor(b.left), (int) Math.floor(b.top),
                (int) Math.ceil(b.right), (int) Math.ceil(b.bottom));
        int pad = Math.round(bitmap.getWidth() * 0.006f);
        r.inset(-pad, -pad);
        if (!r.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight())) return null;
        int min = Math.round(bitmap.getWidth() * 0.04f);
        if (r.width() < min || r.height() < min) return null;
        return r;
    }
}
