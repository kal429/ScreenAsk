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
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.RoundedCorner;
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
 * Its size and the places of the choices follow the size of the screen, see FanLayout.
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
    private static final int LINE_LONG_DP = 64, LINE_SHORT_DP = 18; // the touch area of the tucked-away line
    private static final int ABOVE_BOTTOM_DP = 22; // a tab at the bottom stays above the system's swipe-home area

    private final Context ctx;
    private final WindowManager wm;
    private final Callbacks cb;
    private final Handler main = new Handler(Looper.getMainLooper());
    private float dp; // changes when the user changes the display size

    private HandleView handle;
    private PickerView picker;
    private boolean handleAdded, pickerAdded;
    private int pos = POS_BOTTOM;

    // Gesture state
    private float startX, startY;
    private boolean moved, longPressed;
    private boolean moving, overHide; // long-pressed: following the finger along the edge
    private int underTab; // what lies between the tab's edge and the screen's: a navigation bar, or nothing
    private boolean hidden; // tucked away by the user
    private DropView drop;
    private boolean dropAdded;
    private int lastW, lastH; // the screen size the handle was placed for
    private int selected = -1;
    private FanLayout fan; // where the choices are, while they show
    private final List<Item> targets = new ArrayList<>();

    private final Runnable longPress;
    private static final long DOUBLE_TAP_MS = 280;
    private boolean tapPending; // one tap seen: a second one soon after hides the tab instead
    private boolean secondTap; // this touch began soon after a tap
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
            measureUnderTab();
            showDrop();
        };
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** Pixels for things that are drawn smaller on a phone than on a tablet. */
    private float sized(float v) {
        int[] s = screen();
        return v * dp * FanLayout.scale(s[0], s[1], dp);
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
        wm.addView(drop, wholeScreen());
        dropAdded = true;
        wm.addView(handle, lp);
        handleAdded = true;
    }

    /** A layer over the whole screen, system bars and the strip beside a camera hole included, that lets touches through. */
    private static WindowManager.LayoutParams wholeScreen() {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.setFitInsetsTypes(0);
        } else {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return lp;
    }

    private Display display() {
        android.hardware.display.DisplayManager dm = ctx.getSystemService(android.hardware.display.DisplayManager.class);
        return dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
    }

    /**
     * The whole screen, system bars included (the handle is laid out in screen coordinates). Read from the
     * display itself: a service's own window metrics can keep the old size after the screen turns.
     */
    @SuppressWarnings("deprecation")
    private int[] screen() {
        Display d = display();
        if (d != null) {
            android.graphics.Point p = new android.graphics.Point();
            d.getRealSize(p);
            return new int[]{p.x, p.y};
        }
        android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
        return new int[]{m.widthPixels, m.heightPixels};
    }

    /** The part of the screen where the choices are seen whole: without camera holes and round corners. */
    private FanLayout.Area area() {
        int[] s = screen();
        float margin = px(8);
        int left = 0, top = 0, right = 0, bottom = 0;
        Display d = display();
        DisplayCutout hole = d == null ? null : d.getCutout();
        if (hole != null) {
            left = hole.getSafeInsetLeft();
            top = hole.getSafeInsetTop();
            right = hole.getSafeInsetRight();
            bottom = hole.getSafeInsetBottom();
        }
        if (d != null && Build.VERSION.SDK_INT >= 31) {
            for (int i = RoundedCorner.POSITION_TOP_LEFT; i <= RoundedCorner.POSITION_BOTTOM_LEFT; i++) {
                RoundedCorner c = d.getRoundedCorner(i);
                if (c != null) margin = Math.max(margin, c.getRadius() * 0.3f); // this far in, a corner is whole
            }
        }
        return new FanLayout.Area(left + margin, top + margin, s[0] - right - margin, s[1] - bottom - margin);
    }

    /** Size and place the handle: on its edge, at the saved spot along it; a thin line when tucked away. */
    private void place(WindowManager.LayoutParams lp) {
        boolean bottom = pos == POS_BOTTOM;
        int[] s = screen();
        int fullAlong = FanLayout.tabLength(s[0], s[1], dp, bottom), fullDepth = FanLayout.tabDepth(s[0], s[1], dp);
        int along = hidden ? px(LINE_LONG_DP) : fullAlong, depth = hidden ? px(LINE_SHORT_DP) : fullDepth;
        lastW = s[0];
        lastH = s[1];
        float off = Store.handleOffset(ctx, pos);
        lp.width = bottom ? along : depth;
        lp.height = bottom ? depth : along;
        if (bottom) {
            lp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            lp.x = Math.round(off * (s[0] - fullAlong)) + (fullAlong - along) / 2;
            lp.y = px(ABOVE_BOTTOM_DP) + (fullDepth - depth) / 2;
        } else {
            lp.gravity = Gravity.TOP | (pos == POS_RIGHT ? Gravity.RIGHT : Gravity.LEFT);
            lp.x = 0;
            lp.y = Math.round(off * (s[1] - fullAlong)) + (fullAlong - along) / 2;
        }
        avoidHole(lp, s);
    }

    /** On a phone lying on its side the camera can be where the tab is: the tab moves along its edge to stay whole. */
    private void avoidHole(WindowManager.LayoutParams lp, int[] s) {
        Display d = display();
        DisplayCutout cutout = d == null ? null : d.getCutout();
        if (cutout == null) return;
        boolean bottom = pos == POS_BOTTOM;
        int x = pos == POS_RIGHT ? s[0] - lp.width : lp.x, y = bottom ? s[1] - lp.y - lp.height : lp.y;
        Rect tab = new Rect(x, y, x + lp.width, y + lp.height);
        for (Rect hole : cutout.getBoundingRects()) {
            if (!Rect.intersects(tab, hole)) continue;
            int length = bottom ? lp.width : lp.height, edge = bottom ? s[0] : s[1], now = bottom ? lp.x : lp.y;
            int before = (bottom ? hole.left : hole.top) - length, after = bottom ? hole.right : hole.bottom;
            boolean first = before >= 0 && (after + length > edge || now - before < after - now);
            if (!first && after + length > edge) return; // no room on either side
            if (bottom) lp.x = first ? before : after;
            else lp.y = first ? before : after;
            return;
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
        float density = ctx.getResources().getDisplayMetrics().density;
        if (density != dp && !touched) { // the display size was changed in the settings
            dp = density;
            remove();
            add();
        }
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
        main.removeCallbacks(longPress);
        tapPending = moving = touched = overHide = false; // a touch that was under way ends here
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
                // The first tap waits no longer: this touch says whether it was a double tap.
                secondTap = tapPending;
                tapPending = false;
                main.removeCallbacks(singleTap);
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
                if (moved && fan != null) {
                    int s = fan.pick(e.getRawX(), e.getRawY());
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
                    if (secondTap) {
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
            lp.y = px(ABOVE_BOTTOM_DP) + offEdge(s[1] - underTab - ry - px(ABOVE_BOTTOM_DP) - lp.height / 2f);
        } else {
            lp.y = Math.max(0, Math.min(s[1] - lp.height, Math.round(ry - lp.height / 2f)));
            lp.x = offEdge((pos == POS_RIGHT ? s[0] - rx : rx) - underTab - lp.width / 2f);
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

    /** The tab sits on the navigation bar if there is one along its edge, but the finger's place counts from the screen's. */
    private void measureUnderTab() {
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) handle.getLayoutParams();
        int[] at = new int[2], s = screen();
        handle.getLocationOnScreen(at);
        underTab = Math.max(0, pos == POS_BOTTOM ? s[1] - at[1] - handle.getHeight() - lp.y
                : pos == POS_RIGHT ? s[0] - at[0] - handle.getWidth() - lp.x : at[0] - lp.x);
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
            return Math.hypot(x - t[0], y - t[1]) < sized(64);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            float[] t = target();
            float cx = t[0] - loc[0], cy = t[1] - loc[1];
            float r = sized(overHide ? 40 : 32);
            text.setTextSize(px(14));
            c.drawCircle(cx, cy, r, disc);
            if (overHide) c.drawCircle(cx, cy, r, ring);
            if (close != null) {
                int h = Math.round(sized(12));
                close.setBounds(Math.round(cx) - h, Math.round(cy) - h, Math.round(cx) + h, Math.round(cy) + h);
                close.draw(c);
            }
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(hide, cx, cy + r + px(10) - fm.ascent, text);

            // The hint, on a dark chip near the top; in smaller letters where it would not fit.
            float pad = px(14), room = getWidth() - 2 * pad - px(16), hintW = text.measureText(hint);
            if (hintW > room) text.setTextSize(px(14) * room / hintW);
            fm = text.getFontMetrics();
            float tw = Math.min(hintW, room), hy = Math.max(area().top - loc[1] + px(28), getHeight() * 0.16f);
            RectF b = new RectF(getWidth() / 2f - tw / 2 - pad, hy - px(18), getWidth() / 2f + tw / 2 + pad, hy + px(18));
            c.drawRoundRect(b, px(18), px(18), chip);
            c.drawText(hint, getWidth() / 2f, hy - (fm.ascent + fm.descent) / 2, text);
        }
    }

    /** The type of the choices' names. */
    private static final Typeface NAMES = Typeface.create("sans-serif-medium", Typeface.NORMAL);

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
        Paint p = new Paint();
        p.setTypeface(NAMES);
        p.setTextSize(100);
        float[] names = new float[targets.size()];
        for (int i = 0; i < names.length; i++) names[i] = p.measureText(targets.get(i).label) / 100;
        Paint.FontMetrics fm = p.getFontMetrics();
        int[] s = screen();
        fan = new FanLayout(s[0], s[1], area(), dp, pos, startX, startY, names, (fm.descent - fm.ascent) / 100);
        if (picker == null) picker = new PickerView(ctx);
        if (pickerAdded) return;
        wm.addView(picker, wholeScreen());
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
        fan = null;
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
            float end = (bottom ? w : h) * 0.1f; // the stripe stops short of the tab's ends
            tabPath(r, sized(12));
            c.drawPath(shape, body);
            c.drawPath(shape, rim);

            // Claude orange, Gemini blue, ChatGPT green, along the inner side.
            int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
            float st = px(3);
            RectF s;
            if (pos == POS_LEFT) s = new RectF(w - st, end, w, h - end);
            else if (pos == POS_RIGHT) s = new RectF(0, end, st, h - end);
            else s = new RectF(end * 1.3f, 0, w - end * 1.3f, st);
            stripe.setShader(bottom ? new LinearGradient(s.left, 0, s.right, 0, cols, null, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, s.top, 0, s.bottom, cols, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(s, st / 2, st / 2, stripe);

            ink.setTextSize(Math.max(px(11), sized(12)));
            Paint.FontMetrics fm = ink.getFontMetrics();
            float textW = ink.measureText(label), gap = sized(5), spark = sized(5.5f);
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
            text.setTypeface(NAMES);
            text.setColor(Color.WHITE);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            FanLayout f = fan;
            if (f == null) return;
            text.setTextSize(f.textSize);
            Paint.FontMetrics fm = text.getFontMetrics();
            for (int i = 0; i < targets.size() && i < f.count; i++) {
                Item it = targets.get(i);
                float x = f.x[i] - loc[0], y = f.y[i] - loc[1];
                boolean on = i == selected;
                boolean faded = selected >= 0 && !on;
                float r = on ? f.iconOn : f.icon;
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
                    ring.setStrokeWidth(f.ring / 2);
                    ring.setColor(Color.WHITE);
                    c.drawCircle(x, y, r + f.ring * 0.75f, ring);
                }

                // The name on a dark label under the icon.
                text.setAlpha(alpha);
                float top = y + f.labelTop(on);
                box.set(x - f.labelWidth(i) / 2, top, x + f.labelWidth(i) / 2, top + f.labelHeight());
                chip.setAlpha(faded ? 170 : 242);
                c.drawRoundRect(box, box.height() / 2, box.height() / 2, chip);
                c.drawText(it.label, x, top + f.padY - fm.ascent, text);
                text.setAlpha(255);
            }
        }
    }
}
