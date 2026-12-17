package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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
        final android.graphics.drawable.Drawable icon; // the app's own icon, or a Material symbol
        final boolean symbol; // true: a symbol drawn on the color, false: a full app icon

        Item(int kind, String label, int color, AiTarget ai, android.graphics.drawable.Drawable icon, boolean symbol) {
            this.kind = kind;
            this.label = label;
            this.color = color;
            this.ai = ai;
            this.icon = icon;
            this.symbol = symbol;
        }
    }

    static final int POS_BOTTOM = 0, POS_RIGHT = 1, POS_LEFT = 2;

    private static final long LONG_PRESS_MS = 400;
    private static final int LONG_DP = 104, SHORT_DP = 34; // the tab's length along the edge, and its depth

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
        // A tab you can see and hit easily. On the side edges it also switches off the system's
        // back swipe where it sits, so touching it never goes back.
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                bottom ? px(LONG_DP) : px(SHORT_DP), bottom ? px(SHORT_DP) : px(LONG_DP),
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
        targets.add(new Item(Item.TRANSLATE, ctx.getString(R.string.pick_translate), 0xFF3B6BD6, null,
                symbol(R.drawable.ic_translate), true));
        for (AiTarget t : Store.activeAis(ctx)) {
            android.graphics.drawable.Drawable d = Ui.appIcon(ctx, t);
            targets.add(new Item(Item.AI, t.label, t.color, t, d, d == null));
        }
        if (BuildConfig.HAS_CALCULATOR) {
            targets.add(new Item(Item.CALC, ctx.getString(R.string.pick_calc), 0xFF4A5560, null,
                    symbol(R.drawable.ic_calculate), true));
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

    private android.graphics.drawable.Drawable symbol(int res) {
        android.graphics.drawable.Drawable d = ctx.getDrawable(res);
        if (d != null) {
            d = d.mutate();
            d.setTint(Color.WHITE);
        }
        return d;
    }

    private void hidePicker() {
        if (pickerAdded && picker != null) wm.removeViewImmediate(picker);
        pickerAdded = false;
        selected = -1;
    }

    // ---------- Views ----------

    /**
     * The "Ask AI" tab: dark, stuck to the edge, with a stripe in the three AI colours along its inner side,
     * a sparkle and the words "Ask AI". On a side edge the words run along the edge.
     */
    private final class HandleView extends View {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final Path star = new Path();
        private final String label;

        HandleView(Context c) {
            super(c);
            label = c.getString(R.string.handle_label);
            body.setColor(0xF2202124);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(px(1));
            rim.setColor(0x40FFFFFF);
            ink.setColor(Color.WHITE);
            ink.setTextSize(px(12));
            ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            ink.setTextAlign(Paint.Align.CENTER);
            setContentDescription(c.getString(R.string.app_name));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            // The whole tab is ours: the system back swipe does not start here.
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, r - l, b - t)));
        }

        /** A rectangle with round corners on the side facing into the screen, square on the edge side. */
        private void tabPath(RectF r, float rad) {
            float[] radii;
            if (pos == POS_LEFT) radii = new float[]{0, 0, rad, rad, rad, rad, 0, 0};
            else if (pos == POS_RIGHT) radii = new float[]{rad, rad, 0, 0, 0, 0, rad, rad};
            else radii = new float[]{rad, rad, rad, rad, rad, rad, rad, rad};
            shape.reset();
            shape.addRoundRect(r, radii, Path.Direction.CW);
        }

        /** A four-pointed sparkle centred on (cx, cy). */
        private void sparkle(Canvas c, float cx, float cy, float r) {
            float k = r * 0.28f;
            star.reset();
            star.moveTo(cx, cy - r);
            star.quadTo(cx + k, cy - k, cx + r, cy);
            star.quadTo(cx + k, cy + k, cx, cy + r);
            star.quadTo(cx - k, cy + k, cx - r, cy);
            star.quadTo(cx - k, cy - k, cx, cy - r);
            star.close();
            c.drawPath(star, ink);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            boolean bottom = pos == POS_BOTTOM;
            RectF r = new RectF(0, 0, w, h);
            tabPath(r, px(12));
            c.drawPath(shape, body);
            c.drawPath(shape, rim);

            // Claude orange, Gemini blue, ChatGPT green, along the inner side.
            int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
            float st = px(3);
            RectF s;
            if (pos == POS_LEFT) s = new RectF(w - st, px(10), w, h - px(10));
            else if (pos == POS_RIGHT) s = new RectF(0, px(10), st, h - px(10));
            else s = new RectF(px(14), 0, w - px(14), st);
            stripe.setShader(bottom ? new LinearGradient(s.left, 0, s.right, 0, cols, null, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, s.top, 0, s.bottom, cols, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(s, st / 2, st / 2, stripe);

            Paint.FontMetrics fm = ink.getFontMetrics();
            float textW = ink.measureText(label), gap = px(5), spark = px(5.5f);
            float total = spark * 2 + gap + textW;
            if (bottom) {
                float x0 = (w - total) / 2, cy = h / 2 + st / 2;
                sparkle(c, x0 + spark, cy, spark);
                c.drawText(label, x0 + spark * 2 + gap + textW / 2, cy - (fm.ascent + fm.descent) / 2, ink);
            } else {
                // Words run along the edge: bottom to top on the left, top to bottom on the right.
                float cx = pos == POS_LEFT ? (w - st) / 2 : (w + st) / 2;
                c.save();
                c.rotate(pos == POS_LEFT ? -90 : 90, cx, h / 2);
                float x0 = cx - total / 2;
                sparkle(c, x0 + spark, h / 2, spark);
                c.drawText(label, x0 + spark * 2 + gap + textW / 2, h / 2 - (fm.ascent + fm.descent) / 2, ink);
                c.restore();
            }
        }
    }

    /** Shows the AI choices around the finger while dragging. */
    /**
     * The drag picker: the choices fan out from the tab. Each one is its app's icon (or a symbol on a colored
     * disc) with its name on a small label below; the one under the finger grows and gets a ring.
     */
    private final class PickerView extends View {
        private final Paint dim = new Paint();
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF box = new RectF();

        PickerView(Context c) {
            super(c);
            dim.setColor(0x80000000);
            ring.setStyle(Paint.Style.STROKE);
            chip.setColor(0xF2202124);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(px(14));
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            text.setColor(Color.WHITE);
            setLayerType(LAYER_TYPE_HARDWARE, null);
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
            float radius = targets.size() > 3 ? px(184) : px(156);
            Paint.FontMetrics fm = text.getFontMetrics();
            for (int i = 0; i < targets.size() && i < ang.length; i++) {
                Item it = targets.get(i);
                double a = Math.toRadians(ang[i]);
                float vx = (float) (in[0] * Math.cos(a) + perp[0] * Math.sin(a));
                float vy = (float) (in[1] * Math.cos(a) + perp[1] * Math.sin(a));
                float x = ax + vx * radius, y = ay + vy * radius;
                boolean on = i == selected;
                boolean faded = selected >= 0 && !on;
                float r = on ? px(36) : px(30);
                int alpha = faded ? 150 : 255;

                // The icon: a full app icon clipped to a circle, or a white symbol on the item's color.
                if (it.symbol || it.icon == null) {
                    disc.setColor(it.color);
                    disc.setAlpha(alpha);
                    c.drawCircle(x, y, r, disc);
                    if (it.icon != null) {
                        int s2 = Math.round(r * 0.55f);
                        it.icon.setBounds(Math.round(x - s2), Math.round(y - s2), Math.round(x + s2), Math.round(y + s2));
                        it.icon.setAlpha(alpha);
                        it.icon.draw(c);
                    } else {
                        text.setAlpha(alpha);
                        c.drawText(it.label.substring(0, 1), x, y - (fm.ascent + fm.descent) / 2, text);
                    }
                } else {
                    c.save();
                    clip.reset();
                    clip.addCircle(x, y, r, Path.Direction.CW);
                    c.clipPath(clip);
                    // Adaptive icons keep a margin around the artwork: draw a little larger to fill the circle.
                    float big = r * 1.18f;
                    it.icon.setBounds(Math.round(x - big), Math.round(y - big), Math.round(x + big), Math.round(y + big));
                    it.icon.setAlpha(alpha);
                    it.icon.draw(c);
                    c.restore();
                }
                if (on) {
                    ring.setStrokeWidth(px(3));
                    ring.setColor(Color.WHITE);
                    c.drawCircle(x, y, r + px(5), ring);
                }

                // The name on a dark label under the icon.
                text.setAlpha(alpha);
                float tw = text.measureText(it.label);
                float ly = y + r + px(on ? 22 : 18);
                float ph = px(12), pv = px(5);
                box.set(x - tw / 2 - ph, ly + fm.ascent - pv, x + tw / 2 + ph, ly + fm.descent + pv);
                chip.setAlpha(faded ? 170 : 242);
                c.drawRoundRect(box, box.height() / 2, box.height() / 2, chip);
                c.drawText(it.label, x, ly, text);
                text.setAlpha(255);
            }
        }
    }
}
