package com.darkachli.screenask;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * "How to use": a small device on which a finger shows every shortcut of the "Ask AI" tab, over and over:
 * tap, drag to an AI app, drag to Translate, long-press to move, double tap to hide, drag to the X to take off. Under it, the shortcut's
 * name and one line about it, and a chip for each shortcut. It goes on to the next one by itself until the
 * user picks one. With animations switched off in Android's settings it shows a still picture of each.
 */
final class GuideView extends LinearLayout {

    static final int TAP = 0, SEND = 1, TRANSLATE = 2, MOVE = 3, HIDE = 4, REMOVE = 5, COUNT = 6;
    private static final int[] CHIPS = {R.string.guide_tap, R.string.guide_send, R.string.guide_translate,
            R.string.guide_move, R.string.guide_hide, R.string.guide_remove};
    private static final int[] TITLES = {R.string.setup_how_tap_t, R.string.setup_how_send_t, R.string.setup_how_tr_t,
            R.string.guide_move_t, R.string.guide_hide_t, R.string.guide_remove_t};

    private final Stage stage;
    private final TextView title, detail;
    private final Chip[] chips = new Chip[COUNT];
    private boolean picked; // the user chose a shortcut: stay on it

    GuideView(Context c) {
        super(c);
        setOrientation(VERTICAL);
        stage = new Stage(c);
        stage.onLoop = () -> {
            if (!picked && stage.loops >= 2) show((stage.scene + 1) % COUNT);
        };
        addView(stage, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 316)));

        title = Ui.text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge, "", Ui.onSurface(c));
        title.setPadding(0, Ui.dp(c, 16), 0, Ui.dp(c, 4));
        addView(title);
        detail = Ui.text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge, "", Ui.onSurfaceVariant(c));
        detail.setMinLines(3); // the page must not jump when the text changes
        detail.setGravity(Gravity.TOP | Gravity.START);
        addView(detail);

        ChipGroup group = new ChipGroup(c);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        group.setChipSpacingHorizontal(Ui.dp(c, 8));
        for (int i = 0; i < COUNT; i++) {
            final int scene = i;
            Chip chip = new Chip(c, null, com.google.android.material.R.attr.chipStyle);
            chip.setText(CHIPS[i]);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setId(View.generateViewId());
            chip.setOnClickListener(v -> {
                picked = true;
                show(scene);
            });
            chips[i] = chip;
            group.addView(chip);
        }
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 8);
        addView(group, lp);
        show(TAP);
    }

    /** Call after the tab's place or the chosen AI apps have changed. */
    void refresh() {
        stage.load();
        show(stage.scene);
    }

    private void show(int scene) {
        Context c = getContext();
        title.setText(TITLES[scene]);
        detail.setText(scene == TAP ? R.string.setup_how_tap_d : scene == SEND ? R.string.setup_how_send_d
                : scene == TRANSLATE ? (Store.calculator(c) ? R.string.setup_how_tr_d_calc : R.string.setup_how_tr_d)
                : scene == MOVE ? R.string.guide_move_d : scene == HIDE ? R.string.guide_hide_d : R.string.guide_remove_d);
        chips[scene].setChecked(true);
        stage.play(scene);
    }

    /** The drawing. Everything is worked out from the time since the shortcut started, so any moment can be drawn. */
    static final class Stage extends View {
        /** How long each shortcut takes, and the moment that explains it best as a still picture. */
        private static final int[] LENGTH = {5900, 4900, 4900, 5000, 5000, 4400};
        private static final int[] STILL = {2650, 1650, 1650, 2300, 1500, 2000};
        private static final int FADE = 260;

        // Material's curves: things that arrive slow down, things that leave speed up.
        private static final PathInterpolator MOVE_EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);
        private static final PathInterpolator IN_EASE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
        private static final PathInterpolator OUT_EASE = new PathInterpolator(0.3f, 0f, 1f, 1f);

        private static final class Item {
            String label;
            int color;
            Drawable icon;
            boolean symbol, ai;
        }

        int scene;
        int loops;
        Runnable onLoop;
        private long startedAt;
        private int pos;
        private final List<Item> items = new ArrayList<>();
        private int firstAi, translateItem;
        private boolean toArabic;
        private final Drawable send, close;

        private final float d;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF s = new RectF(), tmp = new RectF(), tab = new RectF(), question = new RectF();
        private final Rect visible = new Rect();
        private final int cFrame, cScreen, cPage, cInk, cSoft, cAccent;
        private float m; // the short side of the drawn screen
        private float fx, fy; // where the finger is

        Stage(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            cFrame = Ui.color(c, com.google.android.material.R.attr.colorOutline);
            cScreen = Ui.color(c, com.google.android.material.R.attr.colorSurfaceContainerHighest);
            cPage = Ui.color(c, com.google.android.material.R.attr.colorSurfaceContainerLow);
            cInk = Ui.onSurface(c);
            cSoft = Ui.onSurfaceVariant(c);
            cAccent = Ui.primary(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            send = symbol(R.drawable.ic_send);
            close = symbol(R.drawable.ic_close);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the text below says it all
            load();
        }

        void load() {
            Context c = getContext();
            pos = Store.handlePos(c);
            toArabic = Store.translateLang(c).equals("ar");
            items.clear();
            Item t = new Item();
            t.label = c.getString(R.string.pick_translate);
            t.color = 0xFF3B6BD6;
            t.icon = symbol(R.drawable.ic_translate);
            t.symbol = true;
            items.add(t);
            translateItem = 0;
            List<AiTarget> ais = new ArrayList<>(Store.activeAis(c));
            if (ais.isEmpty()) ais.add(AiTarget.CLAUDE);
            firstAi = 1;
            for (AiTarget a : ais) {
                Item i = new Item();
                i.label = a.label;
                i.color = a.color;
                i.icon = Ui.appIcon(c, a);
                i.symbol = i.icon == null;
                i.ai = true;
                items.add(i);
            }
            if (Store.calculator(c)) {
                Item k = new Item();
                k.label = c.getString(R.string.pick_calc);
                k.color = 0xFF4A5560;
                k.icon = symbol(R.drawable.ic_calculate);
                k.symbol = true;
                items.add(k);
            }
            invalidate();
        }

        private Drawable symbol(int res) {
            Drawable x = getContext().getDrawable(res);
            if (x != null) {
                x = x.mutate();
                x.setTint(Color.WHITE);
            }
            return x;
        }

        void play(int which) {
            scene = which;
            loops = 0;
            startedAt = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override
        protected void onWindowVisibilityChanged(int v) {
            super.onWindowVisibilityChanged(v);
            if (v == VISIBLE) {
                startedAt = SystemClock.uptimeMillis(); // start over rather than in the middle
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                draw(c, scene, STILL[scene]);
                return;
            }
            long t = SystemClock.uptimeMillis() - startedAt;
            if (t >= LENGTH[scene]) {
                startedAt += LENGTH[scene];
                t = SystemClock.uptimeMillis() - startedAt;
                if (t >= LENGTH[scene]) { // it was paused for long
                    startedAt = SystemClock.uptimeMillis();
                    t = 0;
                }
                loops++;
                if (onLoop != null) post(onLoop);
            }
            draw(c, scene, t);
            // No work while it is scrolled out of sight.
            if (getGlobalVisibleRect(visible)) postInvalidateOnAnimation();
            else postInvalidateDelayed(400);
        }

        // ---------- Time ----------

        /** 0 before a, 1 after b, eased in between. */
        private static float ease(PathInterpolator p, float t, float a, float b) {
            return t <= a ? 0 : t >= b ? 1 : p.getInterpolation((t - a) / (b - a));
        }

        private static float mix(float a, float b, float k) {
            return a + (b - a) * k;
        }

        private static int alpha(int color, float a) {
            return (color & 0xFFFFFF) | (Math.round(Color.alpha(color) * Math.max(0, Math.min(1, a))) << 24);
        }

        // ---------- The device ----------

        void draw(Canvas c, int which, float t) {
            layOut();
            float frame = 6 * d;
            tmp.set(s.left - frame, s.top - frame, s.right + frame, s.bottom + frame);
            fill.setColor(cFrame);
            c.drawRoundRect(tmp, 19 * d, 19 * d, fill);
            fill.setColor(cScreen);
            c.drawRoundRect(s, 13 * d, 13 * d, fill);

            c.save();
            path.reset();
            path.addRoundRect(s, 13 * d, 13 * d, Path.Direction.CW);
            c.clipPath(path);
            // The scene fades to the plain page at its end, so that it starts over without a jump.
            float gone = ease(OUT_EASE, t, LENGTH[which] - FADE, LENGTH[which]);
            page(c, which == TRANSLATE ? t : 0, 1 - gone);
            if (gone > 0) c.saveLayerAlpha(s, Math.round(255 * (1 - gone)));
            if (which == TAP) tap(c, t);
            else if (which == MOVE) move(c, t);
            else if (which == HIDE) hide(c, t);
            else if (which == REMOVE) takeOff(c, t);
            else drag(c, t, which == SEND);
            if (gone > 0) {
                c.restore();
                if (which != SEND || gone > 0.5f) {
                    float back = which == SEND ? (gone - 0.5f) * 2 : gone;
                    c.saveLayerAlpha(s, Math.round(255 * back));
                    tab(c, 0, 1, 0);
                    c.restore();
                }
            }
            c.restore();
        }

        private void layOut() {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            float ratio = Math.max(dm.widthPixels, 1) / (float) Math.max(dm.heightPixels, 1);
            float frame = 6 * d;
            float h = getHeight() - 2 * frame - 2 * d, w = h * ratio, max = getWidth() - 2 * frame - 2 * d;
            if (w > max) {
                w = max;
                h = w / ratio;
            }
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            s.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
            m = Math.min(w, h);
            // The part of the page that gets selected: the picture in it.
            float pad = 0.1f * m;
            question.set(s.left + pad + 0.06f * m, s.top + 0.2f * h, s.right - pad - 0.06f * m, s.top + 0.44f * h);
            place(tab, 0);
        }

        /** The tab on its edge; shift moves it along the edge, as a share of the edge's length. */
        private void place(RectF r, float shift) {
            float len = 0.42f * m, dep = 0.135f * m;
            if (pos == QuickHandle.POS_BOTTOM) {
                float x = s.centerX() + shift * s.width(), y = s.bottom - 0.05f * m;
                r.set(x - len / 2, y - dep, x + len / 2, y);
            } else {
                float y = s.centerY() + shift * s.height();
                if (pos == QuickHandle.POS_LEFT) r.set(s.left, y - len / 2, s.left + dep, y + len / 2);
                else r.set(s.right - dep, y - len / 2, s.right, y + len / 2);
            }
        }

        /** The page being read: a title, a picture and lines of text. For Translate the words change language. */
        private void page(Canvas c, float t, float kept) {
            float pad = 0.1f * m, h = s.height();
            boolean rtl = toArabic;
            text.setTextSize(0.088f * m);
            text.setTextAlign(Paint.Align.LEFT);
            float ty = s.top + 0.135f * h;
            float k = ease(MOVE_EASE, t, 2150, 2550) * kept;
            word(c, false, ty, pad, k);
            word(c, true, ty, pad, k);

            tmp.set(question);
            fill.setColor(cPage);
            c.drawRoundRect(tmp, 0.04f * m, 0.04f * m, fill);
            // A small graph: Ohm's law is a straight line.
            line.setColor(alpha(cSoft, 0.55f));
            line.setStrokeWidth(1.4f * d);
            float gx = tmp.left + tmp.width() * 0.14f, gy = tmp.bottom - tmp.height() * 0.18f;
            c.drawLine(gx, tmp.top + tmp.height() * 0.16f, gx, gy, line);
            c.drawLine(gx, gy, tmp.right - tmp.width() * 0.12f, gy, line);
            line.setColor(cAccent);
            line.setStrokeWidth(2f * d);
            path.reset();
            path.moveTo(gx, gy);
            path.lineTo(tmp.right - tmp.width() * 0.2f, tmp.top + tmp.height() * 0.22f);
            c.drawPath(path, line);

            float[] lens = {1f, 0.92f, 0.97f, 0.6f, 0f, 1f, 0.94f, 0.5f};
            float y = question.bottom + 0.085f * h, step = 0.05f * h, full = s.width() - 2 * pad, th = 0.026f * m;
            for (int i = 0; i < lens.length; i++, y += step) {
                if (lens[i] == 0) continue;
                float q = ease(MOVE_EASE, t, 2230 + i * 45, 2680 + i * 45) * kept; // one after the other
                float len = full * lens[i];
                // The old line is wiped away while the new one is written from the other side.
                boolean oldRtl = !rtl;
                bar(c, oldRtl, pad, y, len * (1 - q), th, alpha(cSoft, 0.38f));
                if (q > 0) bar(c, rtl, pad, y, full * lens[(i + 2) % 4] * q, th, alpha(cAccent, 0.8f));
            }
        }

        private void bar(Canvas c, boolean right, float pad, float y, float len, float th, int color) {
            if (len < 1) return;
            fill.setColor(color);
            if (right) tmp.set(s.right - pad - len, y - th, s.right - pad, y + th);
            else tmp.set(s.left + pad, y - th, s.left + pad + len, y + th);
            c.drawRoundRect(tmp, th, th, fill);
        }

        /** The page's title: before (k = 0) in one language, afterwards (k = 1) in the other. */
        private void word(Canvas c, boolean after, float y, float pad, float k) {
            boolean arabic = after == toArabic;
            float a = after ? k : 1 - k;
            if (a <= 0) return;
            String w = arabic ? "قانون أوم" : "Ohm’s law";
            float x = arabic ? s.right - pad - text.measureText(w) : s.left + pad;
            text.setColor(alpha(after ? cAccent : cInk, a));
            c.drawText(w, x, y + (after ? (1 - k) : -k) * 0.05f * m, text);
        }

        // ---------- The tab ----------

        private void stripes(RectF r, boolean flat) {
            int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
            stripe.setShader(flat ? new LinearGradient(r.left, 0, r.right, 0, cols, null, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, r.top, 0, r.bottom, cols, null, Shader.TileMode.CLAMP));
        }

        /** The tab: moved along its edge, scaled, and tucked away into a thin line as tucked goes to 1. */
        private void tab(Canvas c, float shift, float scale, float tucked) {
            place(tab, shift);
            boolean flat = pos == QuickHandle.POS_BOTTOM;
            float px = flat ? tab.centerX() : pos == QuickHandle.POS_LEFT ? s.left : s.right, py = tab.centerY();
            if (tucked < 1) {
                c.save();
                // It shrinks towards the edge it sits on.
                float k = scale * (1 - 0.7f * tucked);
                c.scale(flat ? scale * (1 - 0.4f * tucked) : k, flat ? k : scale * (1 - 0.4f * tucked), px, py);
                float a = 1 - tucked, r = 0.05f * m, st = 0.018f * m;
                fill.setColor(alpha(0xFF202124, a));
                path.reset();
                float[] radii = flat ? new float[]{r, r, r, r, r, r, r, r}
                        : pos == QuickHandle.POS_LEFT ? new float[]{0, 0, r, r, r, r, 0, 0} : new float[]{r, r, 0, 0, 0, 0, r, r};
                path.addRoundRect(tab, radii, Path.Direction.CW);
                c.drawPath(path, fill);
                line.setColor(alpha(0x55FFFFFF, a));
                line.setStrokeWidth(0.8f * d);
                c.drawPath(path, line);
                if (flat) tmp.set(tab.left + r, tab.top, tab.right - r, tab.top + st);
                else if (pos == QuickHandle.POS_LEFT) tmp.set(tab.right - st, tab.top + r, tab.right, tab.bottom - r);
                else tmp.set(tab.left, tab.top + r, tab.left + st, tab.bottom - r);
                stripes(tmp, flat);
                stripe.setAlpha(Math.round(255 * a));
                c.drawRoundRect(tmp, st / 2, st / 2, stripe);
                text.setTextSize(0.066f * m);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(alpha(Color.WHITE, a));
                Paint.FontMetrics fm = text.getFontMetrics();
                if (!flat) c.rotate(pos == QuickHandle.POS_LEFT ? -90 : 90, tab.centerX(), tab.centerY());
                c.drawText("✦ Ask AI", tab.centerX(), tab.centerY() - (fm.ascent + fm.descent) / 2, text);
                c.restore();
            }
            if (tucked > 0) {
                float len = mix(0.42f, 0.2f, tucked) * m, th = 0.026f * m;
                if (flat) tmp.set(tab.centerX() - len / 2, tab.centerY() - th / 2, tab.centerX() + len / 2, tab.centerY() + th / 2);
                else if (pos == QuickHandle.POS_LEFT) tmp.set(s.left, py - len / 2, s.left + th, py + len / 2);
                else tmp.set(s.right - th, py - len / 2, s.right, py + len / 2);
                stripes(tmp, flat);
                stripe.setAlpha(Math.round(255 * tucked));
                c.drawRoundRect(tmp, th / 2, th / 2, stripe);
            }
        }

        // ---------- The finger ----------

        private float[] inward() {
            return pos == QuickHandle.POS_BOTTOM ? new float[]{0, -1}
                    : pos == QuickHandle.POS_LEFT ? new float[]{1, 0} : new float[]{-1, 0};
        }

        /** A touch: down (0..1) presses it, seen (0..1) brings it in. */
        private void finger(Canvas c, float down, float seen) {
            if (seen <= 0) return;
            float r = mix(0.088f, 0.07f, down) * m * mix(1.35f, 1, seen);
            fill.setColor(alpha(Color.BLACK, 0.22f * seen));
            c.drawCircle(fx, fy + 1.5f * d, r + 1.5f * d, fill);
            fill.setColor(alpha(Color.WHITE, mix(0.62f, 0.9f, down) * seen));
            c.drawCircle(fx, fy, r, fill);
            line.setColor(alpha(0xFF3B6BD6, seen));
            line.setStrokeWidth(mix(1.6f, 2.4f, down) * d);
            c.drawCircle(fx, fy, r, line);
        }

        /** The ring that spreads from a tap at time at. */
        private void ripple(Canvas c, float t, float at, float x, float y) {
            float k = (t - at) / 520f;
            if (k <= 0 || k >= 1) return;
            float e = IN_EASE.getInterpolation(k);
            line.setColor(alpha(0xFF3B6BD6, 0.9f * (1 - k)));
            line.setStrokeWidth(2.4f * d * (1 - 0.6f * k));
            c.drawCircle(x, y, mix(0.07f, 0.23f, e) * m, line);
        }

        /** The finger comes from inside the screen to the tab. */
        private float arrive(float t, float until) {
            float k = ease(MOVE_EASE, t, 150, until);
            float[] in = inward();
            fx = mix(tab.centerX() + in[0] * 0.3f * m + 0.12f * m * Math.abs(in[1]), tab.centerX(), k);
            fy = mix(tab.centerY() + in[1] * 0.3f * m + 0.12f * m * Math.abs(in[0]), tab.centerY(), k);
            return ease(IN_EASE, t, 150, 420);
        }

        private void go(float t, float a, float b, float x0, float y0, float x1, float y1) {
            float k = ease(MOVE_EASE, t, a, b);
            // A slight curve: a hand does not move along a ruler.
            float bend = (float) Math.sin(Math.PI * k) * 0.06f * m;
            float dx = x1 - x0, dy = y1 - y0, l = Math.max(1, (float) Math.hypot(dx, dy));
            fx = x0 + dx * k - dy / l * bend;
            fy = y0 + dy * k + dx / l * bend;
        }

        // ---------- The AI app ----------

        /** The AI app comes up from below with the picture in its message box, not sent yet. from: where the picture was. */
        private void app(Canvas c, float t, float at, Item ai, RectF from) {
            float k = ease(IN_EASE, t, at, at + 480);
            if (k <= 0) return;
            float h = s.height(), top = mix(s.bottom, s.top + 0.4f * h, k);
            tmp.set(s.left, top, s.right, s.bottom + 0.1f * h);
            fill.setColor(0xFF17181B);
            c.drawRoundRect(tmp, 0.08f * m, 0.08f * m, fill);
            float pad = 0.07f * m, ir = 0.055f * m;
            icon(c, ai, s.left + pad + ir, top + pad + ir, ir, 1);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(0.07f * m);
            text.setColor(Color.WHITE);
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(ai.label, s.left + pad + ir * 2 + 0.03f * m, top + pad + ir - (fm.ascent + fm.descent) / 2, text);

            float lift = top - (s.top + 0.4f * h);
            float bh = 0.34f * h;
            RectF box = new RectF(s.left + pad * 0.7f, s.bottom - pad * 0.8f - bh + lift, s.right - pad * 0.7f, s.bottom - pad * 0.8f + lift);
            fill.setColor(0xFF2A2C31);
            c.drawRoundRect(box, 0.07f * m, 0.07f * m, fill);

            // The words the user is about to write: a blinking cursor and an empty line.
            float ly = box.bottom - 0.1f * m;
            fill.setColor(0x55FFFFFF);
            tmp.set(box.left + 0.075f * m, ly - 0.013f * m, box.left + 0.4f * m, ly + 0.013f * m);
            c.drawRoundRect(tmp, 0.013f * m, 0.013f * m, fill);
            if (t > at + 700 && ((long) t / 430) % 2 == 0) {
                fill.setColor(Color.WHITE);
                c.drawRect(box.left + 0.05f * m, ly - 0.035f * m, box.left + 0.05f * m + 1.2f * d, ly + 0.035f * m, fill);
            }
            float sr = 0.062f * m, sx = box.right - 0.1f * m;
            fill.setColor(ai.color);
            c.drawCircle(sx, ly, sr, fill);
            if (send != null) {
                int q = Math.round(sr * 0.55f);
                send.setBounds(Math.round(sx) - q, Math.round(ly) - q, Math.round(sx) + q, Math.round(ly) + q);
                send.draw(c);
            }

            // The picture flies from the page into the box.
            float p = ease(MOVE_EASE, t, at + 60, at + 640);
            float ph = box.bottom - box.top - 0.24f * m, scale = ph / from.height();
            float pw = Math.min(from.width() * scale, box.width() * 0.62f);
            float x0 = box.left + 0.045f * m, y0 = box.top + 0.045f * m;
            tmp.set(mix(from.left, x0, p), mix(from.top, y0, p), mix(from.right, x0 + pw, p), mix(from.bottom, y0 + ph, p));
            thumb(c, tmp, from == question);
        }

        /** The screenshot as a little picture: the whole page, or only the graph. */
        private void thumb(Canvas c, RectF r, boolean graph) {
            float rad = 0.03f * m, w = r.width(), h = r.height(), l = r.left, t = r.top;
            fill.setColor(cScreen);
            c.drawRoundRect(r, rad, rad, fill);
            line.setColor(0x66FFFFFF);
            line.setStrokeWidth(0.8f * d);
            c.drawRoundRect(r, rad, rad, line);
            float gt = graph ? 0.16f : 0.2f, gb = graph ? 0.82f : 0.46f;
            if (!graph) {
                fill.setColor(cInk);
                c.drawRect(l + w * 0.1f, t + h * 0.09f, l + w * 0.5f, t + h * 0.09f + Math.max(1, h * 0.035f), fill);
                fill.setColor(alpha(cSoft, 0.5f));
                for (int i = 0; i < 5; i++) {
                    float y = t + h * (0.56f + i * 0.08f);
                    c.drawRect(l + w * 0.1f, y, l + w * (i == 4 ? 0.55f : 0.9f), y + Math.max(1, h * 0.025f), fill);
                }
            }
            line.setColor(cAccent);
            line.setStrokeWidth(1.6f * d);
            path.reset();
            path.moveTo(l + w * 0.14f, t + h * gb);
            path.lineTo(l + w * 0.82f, t + h * gt);
            c.drawPath(path, line);
        }

        private void icon(Canvas c, Item it, float x, float y, float r, float a) {
            int al = Math.round(255 * a);
            if (it.symbol || it.icon == null) {
                fill.setColor(alpha(it.color, a));
                c.drawCircle(x, y, r, fill);
                if (it.icon == null) return;
                int q = Math.round(r * 0.55f);
                it.icon.setBounds(Math.round(x) - q, Math.round(y) - q, Math.round(x) + q, Math.round(y) + q);
                it.icon.setAlpha(al);
                it.icon.draw(c);
                return;
            }
            c.save();
            Path round = new Path();
            round.addCircle(x, y, r, Path.Direction.CW);
            c.clipPath(round);
            int q = Math.round(r * 1.18f);
            it.icon.setBounds(Math.round(x) - q, Math.round(y) - q, Math.round(x) + q, Math.round(y) + q);
            it.icon.setAlpha(al);
            it.icon.draw(c);
            c.restore();
        }

        private void dim(Canvas c, float k) {
            fill.setColor(alpha(Color.BLACK, 0.5f * k));
            c.drawRect(s, fill);
        }

        // ---------- Shortcut 1: tap, draw a box, pick an app ----------

        private void tap(Canvas c, float t) {
            Item ai = items.get(firstAi);
            float open = ease(IN_EASE, t, 900, 1300), leave = ease(OUT_EASE, t, 3950, 4150);
            float shown = open * (1 - leave);
            tab(c, 0, 1 - 0.06f * press(t, 620, 860), 0);
            float bx0 = question.left - 0.03f * m, by0 = question.top - 0.03f * m;
            float bx1 = question.right + 0.03f * m, by1 = question.bottom + 0.03f * m;
            float drawn = ease(MOVE_EASE, t, 1850, 2700);
            RectF box = new RectF(bx0, by0, mix(bx0, bx1, drawn), mix(by0, by1, drawn));

            if (shown > 0) {
                // Everything outside the box goes dark.
                c.save();
                if (drawn > 0) c.clipOutRect(box);
                dim(c, shown * 1.1f);
                c.restore();
                if (drawn > 0) {
                    line.setColor(alpha(Color.WHITE, shown));
                    line.setStrokeWidth(1.8f * d);
                    c.drawRect(box, line);
                    fill.setColor(alpha(Color.WHITE, shown));
                    float q = 0.02f * m;
                    for (int i = 0; i < 4; i++) {
                        c.drawCircle(i % 2 == 0 ? box.left : box.right, i < 2 ? box.top : box.bottom, q, fill);
                    }
                }
                panel(c, shown, press(t, 3480, 3720));
            }

            float px = panelX(0), py = panelY();
            if (t >= 3950) app(c, t, 3950, ai, question);
            float seen = arrive(t, 620);
            if (t > 1250) go(t, 1250, 1720, tab.centerX(), tab.centerY(), bx0, by0);
            if (t > 1850) {
                fx = box.right;
                fy = box.bottom;
            }
            if (t > 2850) go(t, 2850, 3400, bx1, by1, px, py);
            float down = Math.max(press(t, 620, 860), Math.max(hold(t, 1740, 2760), press(t, 3480, 3720)));
            ripple(c, t, 780, tab.centerX(), tab.centerY());
            ripple(c, t, 3620, px, py);
            finger(c, down, seen * (1 - ease(OUT_EASE, t, 3800, 4000)));
        }

        private int aiCount() {
            int n = 0;
            for (Item i : items) if (i.ai) n++;
            return n;
        }

        private float panelX(int i) {
            float pad = 0.05f * m, w = (s.width() - pad) / aiCount();
            return s.left + pad / 2 + w * (i + 0.5f);
        }

        private float panelY() {
            return s.bottom - 0.17f * m;
        }

        /** The row of AI buttons under the selection screen. */
        private void panel(Canvas c, float k, float pressed) {
            float h = 0.34f * m, off = (1 - k) * h;
            fill.setColor(0xFF161616);
            c.drawRect(s.left, s.bottom - h + off, s.right, s.bottom + off, fill);
            int n = aiCount();
            float w = (s.width() - 0.05f * m) / n - 0.04f * m, bh = 0.18f * m;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(Math.min(0.064f * m, w * 0.2f));
            Paint.FontMetrics fm = text.getFontMetrics();
            for (int i = 0; i < n; i++) {
                Item it = items.get(firstAi + i);
                float x = panelX(i), y = panelY() + off, z = i == 0 ? 1 - 0.08f * pressed : 1;
                tmp.set(x - w / 2 * z, y - bh / 2 * z, x + w / 2 * z, y + bh / 2 * z);
                fill.setColor(it.color);
                c.drawRoundRect(tmp, 0.04f * m, 0.04f * m, fill);
                text.setColor(Color.WHITE);
                c.drawText(it.label, x, y - (fm.ascent + fm.descent) / 2, text);
            }
        }

        /** Down and up again between a and b. */
        private static float press(float t, float a, float b) {
            if (t <= a || t >= b) return 0;
            float k = (t - a) / (b - a);
            return k < 0.45f ? k / 0.45f : 1 - (k - 0.45f) / 0.55f;
        }

        /** Down at a, held, up at b. */
        private static float hold(float t, float a, float b) {
            return Math.min(ease(MOVE_EASE, t, a, a + 120), 1 - ease(MOVE_EASE, t, b, b + 160));
        }

        // ---------- Shortcuts 2 and 3: drag to an app or to Translate ----------

        private float[] angles() {
            int n = items.size();
            if (n == 2) return new float[]{-40, 40};
            if (n == 3) return new float[]{-55, 0, 55};
            if (n == 4) return new float[]{-72, -24, 24, 72};
            return new float[]{-82, -41, 0, 41, 82};
        }

        private float[] spot(int i, float k) {
            float[] in = inward(), ang = angles();
            float widest = (float) Math.sin(Math.toRadians(ang[ang.length - 1]));
            boolean flat = pos == QuickHandle.POS_BOTTOM;
            float across = (flat ? s.width() : s.height()) / 2 - 0.13f * m, deep = (flat ? s.height() : s.width()) - 0.35f * m;
            float r = Math.min(0.62f * m, Math.min(across / widest, deep)) * k;
            double a = Math.toRadians(ang[Math.min(i, ang.length - 1)]);
            float vx = (float) (in[0] * Math.cos(a) - in[1] * Math.sin(a));
            float vy = (float) (in[1] * Math.cos(a) + in[0] * Math.sin(a));
            return new float[]{tab.centerX() + vx * r, tab.centerY() + vy * r};
        }

        private void drag(Canvas c, float t, boolean toAi) {
            int target = toAi ? firstAi : translateItem;
            float gone = ease(OUT_EASE, t, 1980, 2140);
            float open = ease(IN_EASE, t, 820, 1150) * (1 - gone);
            tab(c, 0, 1, 0);
            float[] to = spot(target, 1);
            float on = ease(IN_EASE, t, 1380, 1560);

            if (open > 0) {
                dim(c, open);
                for (int i = 0; i < items.size(); i++) {
                    float k = ease(IN_EASE, t, 820 + i * 40, 1180 + i * 40) * (1 - gone);
                    if (k <= 0) continue;
                    float[] p = spot(i, mix(0.35f, 1, k));
                    boolean me = i == target;
                    float r = 0.105f * m * mix(0.5f, 1, k) * (me ? mix(1, 1.22f, on) : 1);
                    icon(c, items.get(i), p[0], p[1], r, k * (me ? 1 : mix(1, 0.55f, on)));
                    if (me && on > 0) {
                        line.setColor(alpha(Color.WHITE, on * k));
                        line.setStrokeWidth(1.8f * d);
                        c.drawCircle(p[0], p[1], r + 2.6f * d, line);
                        label(c, items.get(i).label, p[0], p[1] - r - 0.1f * m, on * k);
                    }
                }
            }
            // The screenshot: a short flash.
            float flash = t < 2080 ? 0 : t < 2160 ? (t - 2080) / 80 : 1 - ease(IN_EASE, t, 2160, 2500);
            if (toAi && flash > 0) {
                fill.setColor(alpha(Color.WHITE, 0.55f * flash));
                c.drawRect(s, fill);
            }
            if (toAi && t >= 2300) app(c, t, 2300, items.get(target), new RectF(s));

            float seen = arrive(t, 620);
            if (t > 760) go(t, 800, 1560, tab.centerX(), tab.centerY(), to[0], to[1]);
            ripple(c, t, 1960, to[0], to[1]);
            finger(c, hold(t, 620, 1920), seen * (1 - ease(OUT_EASE, t, 2050, 2250)));
        }

        private void label(Canvas c, String w, float x, float y, float a) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(0.07f * m);
            Paint.FontMetrics fm = text.getFontMetrics();
            float half = text.measureText(w) / 2 + 0.045f * m;
            float cx = Math.max(s.left + half + 0.02f * m, Math.min(s.right - half - 0.02f * m, x));
            tmp.set(cx - half, y - 0.065f * m, cx + half, y + 0.065f * m);
            fill.setColor(alpha(0xFF202124, a));
            c.drawRoundRect(tmp, tmp.height() / 2, tmp.height() / 2, fill);
            text.setColor(alpha(Color.WHITE, a));
            c.drawText(w, cx, y - (fm.ascent + fm.descent) / 2, text);
        }

        // ---------- Shortcut 4: long-press and slide ----------

        private void move(Canvas c, float t) {
            boolean flat = pos == QuickHandle.POS_BOTTOM;
            float far = flat ? 0.26f : 0.27f;
            float lifted = Math.min(ease(IN_EASE, t, 1250, 1450), 1 - ease(MOVE_EASE, t, 3500, 3700));
            float shift = -far * ease(MOVE_EASE, t, 1650, 2250) + 1.9f * far * ease(MOVE_EASE, t, 2450, 3250);
            if (lifted > 0) {
                dim(c, lifted * 0.7f);
                cross(c, lifted, 0);
                arrows(c, shift, lifted);
            }
            tab(c, shift, 1 + 0.08f * lifted, 0);
            float seen = arrive(t, 620);
            if (t > 1250) {
                fx = tab.centerX();
                fy = tab.centerY();
            }
            finger(c, hold(t, 620, 3500), seen * (1 - ease(OUT_EASE, t, 3650, 3900)));
            holding(c, t);
        }

        /** The time to hold the tab, as a ring that fills up. */
        private void holding(Canvas c, float t) {
            float wait = (t - 700) / 550f;
            if (wait <= 0 || t >= 1420) return;
            float a = 1 - ease(OUT_EASE, t, 1250, 1420), r = 0.12f * m;
            line.setStrokeWidth(2.6f * d);
            line.setColor(alpha(0xFF3B6BD6, 0.25f * a));
            c.drawCircle(fx, fy, r, line);
            line.setColor(alpha(0xFF3B6BD6, a));
            tmp.set(fx - r, fy - r, fx + r, fy + r);
            c.drawArc(tmp, -90, 360 * Math.min(1, wait), false, line);
        }

        /** The X in the middle; over (0..1): the tab is on it. */
        private void cross(Canvas c, float a, float over) {
            float hx = s.centerX(), hy = s.top + 0.42f * s.height(), r = 0.1f * m * mix(0.6f, 1, a) * mix(1, 1.25f, over);
            fill.setColor(alpha(0xFF202124, a));
            c.drawCircle(hx, hy, r, fill);
            if (over > 0) {
                line.setColor(alpha(Color.WHITE, a * over));
                line.setStrokeWidth(2f * d);
                c.drawCircle(hx, hy, r, line);
            }
            if (close != null) {
                int q = Math.round(r * 0.42f);
                close.setBounds(Math.round(hx) - q, Math.round(hy) - q, Math.round(hx) + q, Math.round(hy) + q);
                close.setAlpha(Math.round(255 * a));
                close.draw(c);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(0.07f * m);
            text.setColor(alpha(Color.WHITE, a));
            c.drawText(getContext().getString(R.string.handle_hide), hx, hy + r + 0.09f * m, text);
        }

        // ---------- Shortcut 6: long-press and drag to the X ----------

        private void takeOff(Canvas c, float t) {
            float lifted = Math.min(ease(IN_EASE, t, 1250, 1450), 1 - ease(MOVE_EASE, t, 2700, 2950));
            float way = ease(MOVE_EASE, t, 1650, 2350), over = ease(IN_EASE, t, 2150, 2350);
            float left = 1 - ease(OUT_EASE, t, 2600, 2800); // let go: the tab is gone
            place(tab, 0);
            float x = tab.centerX(), y = tab.centerY();
            float dx = (s.centerX() - x) * way, dy = (s.top + 0.42f * s.height() - y) * way;
            if (lifted > 0) {
                dim(c, lifted * 0.7f);
                cross(c, lifted, over);
            }
            if (left > 0) {
                float a = left * mix(1, 0.4f, over);
                c.saveLayerAlpha(s, Math.round(255 * a));
                c.translate(dx, dy);
                tab(c, 0, (1 + 0.08f * lifted) * mix(0.6f, 1, left), 0);
                c.restore();
            }
            float seen = arrive(t, 620);
            if (t > 1250) {
                fx = x + dx;
                fy = y + dy;
            }
            finger(c, hold(t, 620, 2600), seen * (1 - ease(OUT_EASE, t, 2750, 3000)));
            holding(c, t);
        }

        /** Two arrow heads at the ends of the tab, showing which way it slides. */
        private void arrows(Canvas c, float shift, float a) {
            place(tab, shift);
            boolean flat = pos == QuickHandle.POS_BOTTOM;
            line.setColor(alpha(Color.WHITE, 0.85f * a));
            line.setStrokeWidth(2f * d);
            float q = 0.035f * m, gap = 0.08f * m;
            for (int side = -1; side <= 1; side += 2) {
                path.reset();
                if (flat) {
                    float x = side < 0 ? tab.left - gap : tab.right + gap, y = tab.centerY();
                    path.moveTo(x - side * q, y - q);
                    path.lineTo(x, y);
                    path.lineTo(x - side * q, y + q);
                } else {
                    float y = side < 0 ? tab.top - gap : tab.bottom + gap, x = tab.centerX();
                    path.moveTo(x - q, y - side * q);
                    path.lineTo(x, y);
                    path.lineTo(x + q, y - side * q);
                }
                c.drawPath(path, line);
            }
        }

        // ---------- Shortcut 5: double tap to hide, tap the line to bring it back ----------

        private void hide(Canvas c, float t) {
            float tucked = ease(MOVE_EASE, t, 1200, 1520) * (1 - ease(IN_EASE, t, 3350, 3700));
            float down = Math.max(press(t, 620, 800), press(t, 900, 1080));
            tab(c, 0, 1 - 0.06f * down, tucked);
            float[] in = inward();
            float x = tab.centerX(), y = tab.centerY();
            float lineX = pos == QuickHandle.POS_LEFT ? s.left + 0.04f * m : pos == QuickHandle.POS_RIGHT ? s.right - 0.04f * m : x;
            float restX = x + in[0] * 0.34f * m + 0.2f * m * Math.abs(in[1]), restY = y + in[1] * 0.34f * m + 0.2f * m * Math.abs(in[0]);
            float seen = arrive(t, 620);
            if (t > 1500) go(t, 1500, 2050, x, y, restX, restY);
            if (t > 2550) go(t, 2550, 3000, restX, restY, lineX, y);
            ripple(c, t, 720, x, y);
            ripple(c, t, 1000, x, y);
            ripple(c, t, 3220, lineX, y);
            finger(c, Math.max(down, press(t, 3080, 3300)), seen * (1 - ease(OUT_EASE, t, 3800, 4050)));
            // How many taps: this is what sets it apart from the single tap.
            float two = ease(IN_EASE, t, 900, 1040) * (1 - ease(OUT_EASE, t, 1650, 1850));
            if (two > 0) label(c, "×2", x + in[0] * 0.32f * m, y + in[1] * 0.27f * m, two);
        }
    }
}
