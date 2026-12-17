package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ScreenAsk's own handle on the screen edge (drawn by the accessibility service).
 * - Tap or long-press: opens the full ScreenAsk screen (box selection and message box).
 * - Drag out of it: Claude / Gemini / ChatGPT appear; release on one to send the whole screen to it at once.
 */
final class QuickHandle {

    interface Callbacks {
        void openFull();

        void quickSend(AiTarget t);

        void translate();

        void calculator();
    }

    /** One choice in the drag picker: an AI app, Translate or the calculator. */
    private static final class Item {
        static final int AI = 0, TRANSLATE = 1, CALC = 2;
        final int kind;
        final String label;
        final int color;
        final AiTarget ai;

        Item(int kind, String label, int color, AiTarget ai) {
            this.kind = kind;
            this.label = label;
            this.color = color;
            this.ai = ai;
        }
    }

    static final int POS_BOTTOM = 0, POS_RIGHT = 1, POS_LEFT = 2;

    private static final long LONG_PRESS_MS = 400;
    private static final int SIZE_DP = 44;

    private final Context ctx;
    private final WindowManager wm;
    private final Callbacks cb;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    private HandleView handle;
    private PickerView picker;
    private boolean handleAdded, pickerAdded;
    private int pos = POS_BOTTOM;

    // Gesture state
    private float startX, startY;
    private boolean moved, longPressed;
    private int selected = -1;
    private final List<Item> targets = new ArrayList<>();

    private final Runnable longPress;

    QuickHandle(Context c, Callbacks cb) {
        this.ctx = c;
        this.cb = cb;
        this.wm = c.getSystemService(WindowManager.class);
        this.dp = c.getResources().getDisplayMetrics().density;
        this.longPress = () -> {
            if (moved) return;
            longPressed = true;
            handle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            cb.openFull();
        };
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** Shows or hides the handle according to the settings. */
    void update() {
        boolean want = Store.handleEnabled(ctx);
        int p = Store.handlePos(ctx);
        if (handleAdded && (p != pos || !want)) remove();
        pos = p;
        if (want && !handleAdded) add();
    }

    private void add() {
        handle = new HandleView(ctx);
        boolean bottom = pos == POS_BOTTOM;
        // A square you can see and hit easily. On the side edges it also switches off the system's
        // back swipe where it sits, so touching it never goes back.
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                px(SIZE_DP), px(SIZE_DP),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = bottom ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                : (pos == POS_RIGHT ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL;
        lp.y = bottom ? px(22) : 0; // above the system's swipe-home area
        handle.setOnTouchListener(this::onTouch);
        wm.addView(handle, lp);
        handleAdded = true;
    }

    void remove() {
        hidePicker();
        if (handleAdded) wm.removeViewImmediate(handle);
        handleAdded = false;
    }

    /** Hides the handle for a moment, e.g. while taking the screenshot or while the keyboard is open. */
    void setVisible(boolean v) {
        if (handleAdded) handle.setVisibility(v ? View.VISIBLE : View.INVISIBLE);
    }

    boolean isBottom() {
        return pos == POS_BOTTOM;
    }

    // ---------- Gesture ----------

    private boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = e.getRawX();
                startY = e.getRawY();
                moved = false;
                longPressed = false;
                selected = -1;
                main.postDelayed(longPress, LONG_PRESS_MS);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (longPressed) return true;
                float dx = e.getRawX() - startX, dy = e.getRawY() - startY;
                if (!moved && Math.hypot(dx, dy) > px(16)) {
                    moved = true;
                    main.removeCallbacks(longPress);
                    showPicker();
                }
                if (moved) {
                    int s = sectorFor(dx, dy);
                    if (s != selected) {
                        selected = s;
                        if (s >= 0) handle.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (picker != null) picker.invalidate();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                main.removeCallbacks(longPress);
                if (longPressed) return true;
                if (!moved) {
                    cb.openFull(); // a tap also opens the full screen
                    return true;
                }
                int s = selected;
                hidePicker();
                if (s >= 0 && s < targets.size()) {
                    Item it = targets.get(s);
                    if (it.kind == Item.TRANSLATE) cb.translate();
                    else if (it.kind == Item.CALC) cb.calculator();
                    else cb.quickSend(it.ai);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                main.removeCallbacks(longPress);
                hidePicker();
                return true;
            default:
                return true;
        }
    }

    /** Unit vector pointing from the handle into the screen. */
    private float[] inward() {
        if (pos == POS_RIGHT) return new float[]{-1, 0};
        if (pos == POS_LEFT) return new float[]{1, 0};
        return new float[]{0, -1};
    }

    /** Angles (degrees, from the inward direction) at which the targets sit. */
    private float[] angles() {
        int n = targets.size();
        if (n == 1) return new float[]{0};
        if (n == 2) return new float[]{-40, 40};
        if (n == 3) return new float[]{-55, 0, 55};
        if (n == 4) return new float[]{-72, -24, 24, 72};
        return new float[]{-82, -41, 0, 41, 82};
    }

    private int sectorFor(float dx, float dy) {
        if (Math.hypot(dx, dy) < px(56) || targets.isEmpty()) return -1;
        float[] in = inward();
        double dot = in[0] * dx + in[1] * dy;
        double cross = in[0] * dy - in[1] * dx;
        double a = Math.toDegrees(Math.atan2(cross, dot));
        if (Math.abs(a) > 105) return -1; // dragged back toward the edge: cancel
        float[] ang = angles();
        int best = 0;
        for (int i = 1; i < ang.length; i++) if (Math.abs(a - ang[i]) < Math.abs(a - ang[best])) best = i;
        return best;
    }

    private void showPicker() {
        targets.clear();
        // Left to right: Translate, Claude, Gemini, ChatGPT, Calculator.
        targets.add(new Item(Item.TRANSLATE, ctx.getString(R.string.pick_translate), 0xFF8E44AD, null));
        for (AiTarget t : Store.activeAis(ctx)) targets.add(new Item(Item.AI, t.label, t.color, t));
        if (BuildConfig.HAS_CALCULATOR) {
            targets.add(new Item(Item.CALC, ctx.getString(R.string.pick_calc), 0xFF546E7A, null));
        }
        if (picker == null) picker = new PickerView(ctx);
        if (pickerAdded) return;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        wm.addView(picker, lp);
        pickerAdded = true;
    }

    private void hidePicker() {
        if (pickerAdded && picker != null) wm.removeViewImmediate(picker);
        pickerAdded = false;
        selected = -1;
    }

    // ---------- Views ----------

    /** A white square with a dark edge, visible on light and dark screens. */
    private final class HandleView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);

        HandleView(Context c) {
            super(c);
            fill.setColor(0xEEFFFFFF);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(px(1.5f));
            edge.setColor(0xB3000000);
            setContentDescription(c.getString(R.string.app_name));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            // The whole square is ours: the system back swipe does not start here.
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, r - l, b - t)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float inset = px(4);
            RectF r = new RectF(inset, inset, getWidth() - inset, getHeight() - inset);
            c.drawRoundRect(r, px(7), px(7), fill);
            c.drawRoundRect(r, px(7), px(7), edge);
        }
    }

    /** Shows the AI choices around the finger while dragging. */
    private final class PickerView extends View {
        private final Paint dim = new Paint();
        private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        PickerView(Context c) {
            super(c);
            dim.setColor(0x66000000);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(px(2));
            ring.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(px(15));
            text.setFakeBoldText(true);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            float ax = startX - loc[0], ay = startY - loc[1];
            float[] in = inward();
            float[] perp = {-in[1], in[0]};
            float[] ang = angles();
            float radius = targets.size() > 3 ? px(180) : px(150);
            for (int i = 0; i < targets.size() && i < ang.length; i++) {
                double a = Math.toRadians(ang[i]);
                float vx = (float) (in[0] * Math.cos(a) + perp[0] * Math.sin(a));
                float vy = (float) (in[1] * Math.cos(a) + perp[1] * Math.sin(a));
                float x = ax + vx * radius, y = ay + vy * radius;
                boolean on = i == selected;
                float r = on ? px(48) : px(38);
                int col = targets.get(i).color;
                // Selected: full brand color with a white ring; others: slightly faded.
                circle.setColor(on ? col : (col & 0x00FFFFFF) | 0xB3000000);
                c.drawCircle(x, y, r, circle);
                ring.setStrokeWidth(on ? px(4) : px(1.5f));
                ring.setColor(on ? Color.WHITE : 0x80FFFFFF);
                c.drawCircle(x, y, r, ring);
                text.setColor(Color.WHITE);
                c.drawText(targets.get(i).label, x, y + px(5), text);
            }
        }
    }
}
