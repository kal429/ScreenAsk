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
 * - Tap: opens the full ScreenAsk screen (box selection).
 * - Double tap: tucks it away as a thin line (tap the line to bring it back), e.g. to watch a video.
 * - Drag out of it: Claude / Gemini / ChatGPT appear; release on one to send the whole screen to it at once.
 * - Long-press: move it along its edge, or drag it to the X in the middle of the screen to take it off the
 *   screen altogether (the switch in the settings brings it back).
 * It fades while an app is full screen (a video, a game) but stays, so that a screenshot is always at hand. It
 * steps aside only while the keyboard is open, on the lock screen and over ScreenAsk's own screen.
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
    private static final int LINE_LONG_DP = 64, LINE_SHORT_DP = 18; // the touch area of the tucked-away line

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
    private boolean moving, overHide; // long-pressed: following the finger along the edge
    private boolean hidden; // tucked away by the user
    private DropView drop;
    private boolean dropAdded;
    private int lastW, lastH; // the screen size the handle was placed for
    private int selected = -1;
    private final List<Item> targets = new ArrayList<>();

    private final Runnable longPress;
    private static final long DOUBLE_TAP_MS = 280;
    private boolean tapPending; // one tap seen: a second one soon after hides the tab instead
    private final Runnable singleTap;

    QuickHandle(Context c, Callbacks cb) {
        this.ctx = c;
        this.cb = cb;
        this.wm = c.getSystemService(WindowManager.class);
        this.dp = c.getResources().getDisplayMetrics().density;
        this.singleTap = () -> {
            tapPending = false;
            cb.openFull();
        };
        this.longPress = () -> {
            if (moved) return;
            longPressed = true;
            moving = true;
            handle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showDrop();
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
        hidden = Store.handleHidden(ctx);
        // A tab you can see and hit easily. On the side edges it also switches off the system's
        // back swipe where it sits, so touching it never goes back.
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        place(lp);
        handle.setOnTouchListener(this::onTouch);
        // The layer with the X goes in first, so it lies under the tab while the tab is being moved.
        drop = new DropView(ctx);
        drop.setVisibility(View.GONE);
        wm.addView(drop, new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT));
        dropAdded = true;
        wm.addView(handle, lp);
        handleAdded = true;
    }

    /**
     * The whole screen, system bars included (the handle is laid out in screen coordinates). Read from the
     * display itself: a service's own window metrics can keep the old size after the screen turns.
     */
    @SuppressWarnings("deprecation")
    private int[] screen() {
        android.hardware.display.DisplayManager dm = ctx.getSystemService(android.hardware.display.DisplayManager.class);
        android.view.Display d = dm == null ? null : dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
        if (d != null) {
            android.graphics.Point p = new android.graphics.Point();
            d.getRealSize(p);
            return new int[]{p.x, p.y};
        }
        android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
        return new int[]{m.widthPixels, m.heightPixels};
    }

    /** Size and place the handle: on its edge, at the saved spot along it; a thin line when tucked away. */
    private void place(WindowManager.LayoutParams lp) {
        boolean bottom = pos == POS_BOTTOM;
        int along = px(hidden ? LINE_LONG_DP : LONG_DP), depth = px(hidden ? LINE_SHORT_DP : SHORT_DP);
        int fullAlong = px(LONG_DP), fullDepth = px(SHORT_DP);
        int[] s = screen();
        lastW = s[0];
        lastH = s[1];
        float off = Store.handleOffset(ctx, pos);
        lp.width = bottom ? along : depth;
        lp.height = bottom ? depth : along;
        if (bottom) {
            lp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            lp.x = Math.round(off * (s[0] - fullAlong)) + (fullAlong - along) / 2;
            lp.y = px(22) + (fullDepth - depth) / 2; // above the system's swipe-home area
        } else {
            lp.gravity = Gravity.TOP | (pos == POS_RIGHT ? Gravity.RIGHT : Gravity.LEFT);
            lp.x = 0;
            lp.y = Math.round(off * (s[1] - fullAlong)) + (fullAlong - along) / 2;
        }
    }

    private void relayout() {
        if (!handleAdded) return;
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) handle.getLayoutParams();
        place(lp);
        wm.updateViewLayout(handle, lp);
        handle.invalidate();
    }

    /**
     * Called often by the service: hides the handle while the keyboard is open or where it has no place, fades it
     * while an app is full screen (a video, a game), and keeps it in place when the screen turns.
     */
    void tick(boolean keyboard, boolean noPlace, boolean fullScreen) {
        if (!handleAdded || moving) return;
        faded = fullScreen;
        if (!touched) handle.setAlpha(restAlpha());
        int[] s = screen();
        if (s[0] != lastW || s[1] != lastH) relayout();
        setVisible(!keyboard && !noPlace);
    }

    private boolean faded, touched;

    private float restAlpha() {
        return faded ? 0.4f : 1f;
    }

    /** The screen size, for the service to judge window sizes against. */
    int[] screenSize() {
        return screen();
    }

    /** Dropped on the X: no tab and no line any more, until it is switched on again in the settings. */
    private void takeOff() {
        handle.setVisibility(View.GONE);
        Store.setHandleEnabled(ctx, false);
        android.widget.Toast.makeText(ctx, R.string.handle_gone, android.widget.Toast.LENGTH_LONG).show();
        main.post(this::update); // not from inside the tab's own touch
    }

    private void setHidden(boolean h) {
        hidden = h;
        Store.setHandleHidden(ctx, h);
        relayout();
    }

    void remove() {
        main.removeCallbacks(singleTap);
        tapPending = false;
        if (dropAdded && drop != null) wm.removeViewImmediate(drop);
        dropAdded = false;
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
                touched = true;
                handle.setAlpha(1f);
                startX = e.getRawX();
                startY = e.getRawY();
                moved = false;
                longPressed = false;
                moving = false;
                selected = -1;
                if (!hidden) main.postDelayed(longPress, LONG_PRESS_MS);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (hidden) return true;
                if (moving) {
                    follow(e.getRawX(), e.getRawY());
                    return true;
                }
                if (longPressed) return true;
                float dx = e.getRawX() - startX, dy = e.getRawY() - startY;
                if (!moved && Math.hypot(dx, dy) > px(16)) {
                    moved = true;
                    main.removeCallbacks(longPress);
                    showPicker();
                }
                if (moved) {
                    float[] o = fanOrigin();
                    int s = sectorFor(e.getRawX() - o[0], e.getRawY() - o[1]);
                    if (s != selected) {
                        selected = s;
                        if (s >= 0) handle.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (picker != null) picker.invalidate();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                touched = false; // fades again at the next tick
                main.removeCallbacks(longPress);
                if (hidden) {
                    // A tap on the thin line brings the tab back.
                    handle.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    setHidden(false);
                    return true;
                }
                if (moving) {
                    endMove(true);
                    return true;
                }
                if (longPressed) return true;
                if (!moved) {
                    // One tap opens the full screen; two quick taps tuck the tab away.
                    if (tapPending) {
                        main.removeCallbacks(singleTap);
                        tapPending = false;
                        handle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        setHidden(true);
                    } else {
                        tapPending = true;
                        main.postDelayed(singleTap, DOUBLE_TAP_MS);
                    }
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
                touched = false;
                main.removeCallbacks(longPress);
                if (moving) endMove(false);
                hidePicker();
                return true;
            default:
                return true;
        }
    }

    // ---------- Moving and hiding ----------

    /**
     * While moving: the tab slides along its edge under the finger, and comes off the edge when the finger goes
     * well into the screen. The X lights up when reached.
     */
    private void follow(float rx, float ry) {
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) handle.getLayoutParams();
        int[] s = screen();
        if (pos == POS_BOTTOM) {
            lp.x = Math.max(0, Math.min(s[0] - lp.width, Math.round(rx - lp.width / 2f)));
            lp.y = px(22) + offEdge(s[1] - ry - px(22) - lp.height / 2f);
        } else {
            lp.y = Math.max(0, Math.min(s[1] - lp.height, Math.round(ry - lp.height / 2f)));
            lp.x = offEdge((pos == POS_RIGHT ? s[0] - rx : rx) - lp.width / 2f);
        }
        wm.updateViewLayout(handle, lp);
        boolean over = drop != null && drop.isOver(rx, ry);
        if (over != overHide) {
            overHide = over;
            handle.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            handle.setAlpha(over ? 0.4f : 1f);
            if (drop != null) drop.invalidate();
        }
    }

    /** Sticks to the edge for the first 40 dp, so sliding along it stays easy, then catches up with the finger. */
    private int offEdge(float finger) {
        return Math.round(Math.max(0, Math.min(finger, (finger - px(40)) * 1.5f)));
    }

    private void endMove(boolean keep) {
        moving = false;
        hideDrop();
        handle.setAlpha(1f);
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) handle.getLayoutParams();
        int[] s = screen();
        if (keep && !overHide) {
            float off = pos == POS_BOTTOM ? lp.x / (float) Math.max(1, s[0] - lp.width)
                    : lp.y / (float) Math.max(1, s[1] - lp.height);
            Store.setHandleOffset(ctx, pos, off);
        }
        boolean hide = keep && overHide;
        overHide = false;
        if (hide) takeOff();
        else relayout();
    }

    private void showDrop() {
        if (drop != null) {
            drop.loadText();
            drop.setVisibility(View.VISIBLE);
            drop.invalidate();
        }
    }

    private void hideDrop() {
        if (drop != null) drop.setVisibility(View.GONE);
    }

    /**
     * Shown while the tab is being moved: a dim layer, a hint at the top and an X in the middle of the screen
     * to drop the tab on.
     */
    private final class DropView extends View {
        private final Paint dim = new Paint();
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.drawable.Drawable close;
        private String hide, hint;

        DropView(Context c) {
            super(c);
            dim.setColor(0x66000000);
            disc.setColor(0xF2202124);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(px(2));
            ring.setColor(Color.WHITE);
            chip.setColor(0xF2202124);
            text.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(px(14));
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            close = symbol(R.drawable.ic_close);
            loadText();
        }

        /** Read the words again each time, so they follow a change of the app's language. */
        void loadText() {
            hide = getContext().getString(R.string.handle_hide);
            hint = getContext().getString(R.string.handle_move_hint);
        }

        /** The circle's centre, in screen coordinates (this view covers the whole screen). */
        private float[] target() {
            int[] s = screen();
            return new float[]{s[0] / 2f, s[1] * 0.42f};
        }

        boolean isOver(float x, float y) {
            float[] t = target();
            return Math.hypot(x - t[0], y - t[1]) < px(64);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            float[] t = target();
            float cx = t[0] - loc[0], cy = t[1] - loc[1];
            float r = overHide ? px(40) : px(32);
            c.drawCircle(cx, cy, r, disc);
            if (overHide) c.drawCircle(cx, cy, r, ring);
            if (close != null) {
                int h = px(12);
                close.setBounds(Math.round(cx) - h, Math.round(cy) - h, Math.round(cx) + h, Math.round(cy) + h);
                close.draw(c);
            }
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(hide, cx, cy + r + px(10) - fm.ascent, text);

            // The hint, on a dark chip near the top.
            float tw = text.measureText(hint), pad = px(14), hy = Math.max(px(96), getHeight() * 0.16f);
            RectF b = new RectF(getWidth() / 2f - tw / 2 - pad, hy - px(18), getWidth() / 2f + tw / 2 + pad, hy + px(18));
            c.drawRoundRect(b, px(18), px(18), chip);
            c.drawText(hint, getWidth() / 2f, hy - (fm.ascent + fm.descent) / 2, text);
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

    /** How far the choices sit from the fan's centre: less on a narrow screen, so they all fit. */
    private float fanRadius() {
        float r = targets.size() > 3 ? px(184) : px(156);
        float sin = maxSin();
        int[] s = screen();
        float across = (pos == POS_BOTTOM ? s[0] : s[1]) / 2f - px(44);
        if (sin > 0.01f) r = Math.min(r, across / sin);
        return Math.max(r, px(110));
    }

    private float maxSin() {
        float m = 0;
        for (float a : angles()) m = Math.max(m, Math.abs(a));
        return (float) Math.sin(Math.toRadians(m));
    }

    /** The fan's centre: where the drag started, moved in from the screen's ends so no choice is cut off. */
    private float[] fanOrigin() {
        int[] s = screen();
        float half = fanRadius() * maxSin() + px(44);
        if (pos == POS_BOTTOM) {
            float x = half * 2 >= s[0] ? s[0] / 2f : Math.max(half, Math.min(s[0] - half, startX));
            return new float[]{x, startY};
        }
        float y = half * 2 >= s[1] ? s[1] / 2f : Math.max(half, Math.min(s[1] - half, startY));
        return new float[]{startX, y};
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
        if (Store.calculator(ctx)) {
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
            if (hidden) {
                // Tucked away: a thin line in the AI colours, against the edge.
                int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
                float t = px(5), len = px(44);
                RectF l;
                if (bottom) l = new RectF((w - len) / 2, (h - t) / 2, (w + len) / 2, (h + t) / 2);
                else if (pos == POS_LEFT) l = new RectF(0, (h - len) / 2, t, (h + len) / 2);
                else l = new RectF(w - t, (h - len) / 2, w, (h + len) / 2);
                stripe.setShader(bottom ? new LinearGradient(l.left, 0, l.right, 0, cols, null, Shader.TileMode.CLAMP)
                        : new LinearGradient(0, l.top, 0, l.bottom, cols, null, Shader.TileMode.CLAMP));
                stripe.setAlpha(210);
                c.drawRoundRect(l, t / 2, t / 2, stripe);
                stripe.setAlpha(255);
                return;
            }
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
            float[] o = fanOrigin();
            float ax = o[0] - loc[0], ay = o[1] - loc[1];
            float[] in = inward();
            float[] perp = {-in[1], in[0]};
            float[] ang = angles();
            float radius = fanRadius();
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
