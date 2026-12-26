package com.darkachli.screenask;

/**
 * Sizes and places of the "Ask AI" tab and of the choices that fan out from it, worked out from the screen: smaller
 * on a phone than on a tablet, and always whole, even with the tab in a corner, on a phone lying on its side or
 * beside a camera hole. Everything is in pixels; dp is the number of pixels in one dp.
 */
final class FanLayout {

    // ---------- The tab ----------

    /** How large things are drawn: 1 on a tablet, down to 0.8 on a small phone. */
    static float scale(int w, int h, float dp) {
        float shortSide = Math.min(w, h) / dp;
        return Math.max(0.8f, Math.min(1, 0.8f + (shortSide - 320) / 280 * 0.2f));
    }

    /** The tab's length along its edge: never more than about a quarter of that edge. */
    static int tabLength(int w, int h, float dp, boolean bottom) {
        float edge = bottom ? w : h;
        return Math.round(Math.max(72 * dp, Math.min(104 * dp * scale(w, h, dp), 0.24f * edge)));
    }

    /** How far the tab reaches into the screen. */
    static int tabDepth(int w, int h, float dp) {
        return Math.round(34 * dp * scale(w, h, dp));
    }

    // ---------- The choices ----------

    /** The part of the screen where nothing is hidden: without camera holes and round corners. */
    static final class Area {
        final float left, top, right, bottom;

        Area(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    final int count;
    /** Centres of the choices' icons. */
    final float[] x, y;
    /** The icon's radius, and that of the one under the finger, with its ring around it. */
    float icon, iconOn, ring;
    /** The name's text size, its label's padding, and the space between the icon and the label. */
    float textSize, padX, padY, gap;

    private final Area area;
    private final float w, h, dp, startX, startY;
    private final int pos;
    private final float[] names; // each name's width at text size 1
    private final float textHeight; // the height of a line at text size 1
    private final double[] angle;
    private float quiet; // how far the finger has to go before something is chosen

    /**
     * @param pos    the tab's edge, one of QuickHandle.POS_...
     * @param startX where the finger went down on the tab
     */
    FanLayout(int w, int h, Area area, float dp, int pos, float startX, float startY, float[] names, float textHeight) {
        this.w = w;
        this.h = h;
        this.area = area;
        this.dp = dp;
        this.pos = pos;
        this.startX = startX;
        this.startY = startY;
        this.names = names;
        this.textHeight = textHeight;
        count = names.length;
        x = new float[count];
        y = new float[count];
        angle = angles(count);
        // As large as the screen allows: smaller only when the choices would be cut off or lie on each other.
        for (float size = 1; size > 0.58f; size -= 0.06f) {
            float comfortable = resize(size);
            for (float r = comfortable; r >= comfortable * 0.6f; r -= 4 * dp) if (place(r, true)) return;
            for (float r = comfortable; r <= comfortable * 1.3f; r += 4 * dp) if (place(r, true)) return;
        }
        // A window too small for all of them: at least inside it.
        float comfortable = resize(0.6f);
        for (float r = comfortable; r > 8 * dp; r -= 4 * dp) if (place(r, false)) return;
    }

    /** Degrees from the direction that points into the screen. */
    private static double[] angles(int n) {
        if (n <= 1) return new double[]{0};
        if (n == 2) return new double[]{-40, 40};
        if (n == 3) return new double[]{-55, 0, 55};
        if (n == 4) return new double[]{-72, -24, 24, 72};
        double[] a = new double[n];
        for (int i = 0; i < n; i++) a[i] = -82 + 164.0 * i / (n - 1);
        return a;
    }

    /** Sets the sizes; returns how far the choices sit from the fan's centre when there is room. */
    private float resize(float size) {
        float s = scale(Math.round(w), Math.round(h), dp) * size;
        icon = 30 * dp * s;
        iconOn = 36 * dp * s;
        ring = 6 * dp * s;
        textSize = Math.max((size < 0.8f ? 11 : 12) * dp, 14 * dp * s);
        padX = 11 * dp * s;
        padY = 5 * dp * s;
        gap = 6 * dp * s;
        quiet = 54 * dp * s;
        return (count > 3 ? 184 : 156) * dp * s;
    }

    float labelWidth(int i) {
        return names[i] * textSize + 2 * padX;
    }

    float labelHeight() {
        return textHeight * textSize + 2 * padY;
    }

    /** From an icon's centre down to its label. */
    float labelTop(boolean on) {
        return (on ? iconOn + ring : icon) + gap * (on ? 0.5f : 1);
    }

    /** How far a choice reaches from its icon's centre: to the sides, up, and down. */
    private float side(int i) {
        return Math.max(iconOn + ring, labelWidth(i) / 2);
    }

    private float up() {
        return iconOn + ring;
    }

    private float down() {
        return Math.max(labelTop(true), labelTop(false)) + labelHeight();
    }

    /**
     * Puts the choices on an arc of this radius around the finger. The arc's centre moves away from the screen's
     * ends as far as needed. False if they do not fit, or (tidy) lie on each other or under the finger.
     */
    private boolean place(float radius, boolean tidy) {
        boolean bottom = pos == QuickHandle.POS_BOTTOM;
        // Along the edge, and from the edge into the screen.
        float alongMin = Float.NEGATIVE_INFINITY, alongMax = Float.POSITIVE_INFINITY;
        float deepMin = Float.NEGATIVE_INFINITY, deepMax = Float.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            float along = radius * (float) Math.sin(Math.toRadians(angle[i])) * (pos == QuickHandle.POS_RIGHT ? -1 : 1);
            float deep = radius * (float) Math.cos(Math.toRadians(angle[i]));
            if (bottom) {
                alongMin = Math.max(alongMin, area.left + side(i) - along);
                alongMax = Math.min(alongMax, area.right - side(i) - along);
                deepMin = Math.max(deepMin, h - area.bottom + down() - deep);
                deepMax = Math.min(deepMax, h - area.top - up() - deep);
            } else {
                boolean right = pos == QuickHandle.POS_RIGHT;
                alongMin = Math.max(alongMin, area.top + up() - along);
                alongMax = Math.min(alongMax, area.bottom - down() - along);
                deepMin = Math.max(deepMin, (right ? w - area.right : area.left) + side(i) - deep);
                deepMax = Math.min(deepMax, (right ? w - area.left : area.right) - side(i) - deep);
            }
        }
        if (alongMin > alongMax || deepMin > deepMax) return false;
        float along = Math.max(alongMin, Math.min(alongMax, bottom ? startX : startY));
        float deep = Math.max(deepMin, Math.min(deepMax, bottom ? h - startY : pos == QuickHandle.POS_RIGHT ? w - startX : startX));
        put(radius, along, deep);
        // In a corner the outermost choice comes close to the finger: a little further into the screen then.
        for (float more = 4 * dp; tidy && nearest(startX, startY) < iconOn + 8 * dp && deep + more <= deepMax && more < iconOn * 2;
             more += 4 * dp) {
            put(radius, along, deep + more);
        }
        return !tidy || nearest(startX, startY) >= iconOn + 8 * dp && !overlapping();
    }

    private void put(float radius, float along, float deep) {
        for (int i = 0; i < count; i++) {
            float a = along + radius * (float) Math.sin(Math.toRadians(angle[i])) * (pos == QuickHandle.POS_RIGHT ? -1 : 1);
            float d = deep + radius * (float) Math.cos(Math.toRadians(angle[i]));
            x[i] = pos == QuickHandle.POS_BOTTOM ? a : pos == QuickHandle.POS_RIGHT ? w - d : d;
            y[i] = pos == QuickHandle.POS_BOTTOM ? h - d : a;
        }
    }

    private float nearest(float px, float py) {
        float best = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) best = Math.min(best, (float) Math.hypot(px - x[i], py - y[i]));
        return best;
    }

    /** Whether any choice lies on another one, whichever of them is under the finger (or none). */
    private boolean overlapping() {
        for (int on = -1; on < count; on++) {
            for (int i = 0; i < count; i++) {
                for (int k = i + 1; k < count; k++) if (touching(i, i == on, k, k == on)) return true;
            }
        }
        return false;
    }

    private boolean touching(int i, boolean iOn, int k, boolean kOn) {
        float space = 2 * dp, ri = iOn ? iconOn + ring : icon, rk = kOn ? iconOn + ring : icon;
        if (Math.hypot(x[i] - x[k], y[i] - y[k]) < ri + rk + space) return true;
        if (labelNear(i, iOn, x[k], y[k], rk + space) || labelNear(k, kOn, x[i], y[i], ri + space)) return true;
        return Math.abs(x[i] - x[k]) < (labelWidth(i) + labelWidth(k)) / 2 + space
                && Math.abs(y[i] + labelTop(iOn) - y[k] - labelTop(kOn)) < labelHeight() + space;
    }

    /** Whether the label of a choice comes within r of a point. */
    private boolean labelNear(int i, boolean on, float px, float py, float r) {
        float dx = Math.max(0, Math.abs(px - x[i]) - labelWidth(i) / 2);
        float top = y[i] + labelTop(on), dy = py < top ? top - py : Math.max(0, py - top - labelHeight());
        return Math.hypot(dx, dy) < r;
    }

    // ---------- Choosing ----------

    /**
     * The choice for a finger at (px, py), or -1. It need not reach the icon: a drag in its direction is enough.
     * Close to where it started, or back towards the edge, nothing is chosen.
     */
    int pick(float px, float py) {
        double far = Math.hypot(px - startX, py - startY);
        int best = -1;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) { // on an icon
            double d = Math.hypot(px - x[i], py - y[i]);
            if (d < iconOn + ring && d < least && far > quiet / 2) {
                least = d;
                best = i;
            }
        }
        if (best >= 0) return best;
        if (far < quiet) return -1;
        double heading = Math.atan2(py - startY, px - startX);
        double in = pos == QuickHandle.POS_BOTTOM ? -Math.PI / 2 : pos == QuickHandle.POS_RIGHT ? Math.PI : 0;
        if (turn(heading, in) > Math.toRadians(105)) return -1;
        for (int i = 0; i < count; i++) {
            double t = turn(heading, Math.atan2(y[i] - startY, x[i] - startX));
            if (t < least) {
                least = t;
                best = i;
            }
        }
        return best;
    }

    /** The angle between two directions, 0 to PI. */
    private static double turn(double a, double b) {
        double t = Math.abs(a - b) % (2 * Math.PI);
        return t > Math.PI ? 2 * Math.PI - t : t;
    }
}
