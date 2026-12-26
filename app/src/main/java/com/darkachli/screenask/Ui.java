package com.darkachli.screenask;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.radiobutton.MaterialRadioButton;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * The shared pieces of the setup and settings screens, built on Material 3: the type scale, colour roles
 * (from the wallpaper on Android 12+), option cards, switch rows, status rows and buttons.
 */
final class Ui {

    private Ui() {
    }

    // ---------- Window ----------

    /** Wallpaper colours (Android 12+). Call first in onCreate, before super.onCreate. */
    static void prepare(Activity a) {
        DynamicColors.applyToActivityIfAvailable(a);
    }

    /** System-bar icons that match light or dark, and the surface colour behind them. Call after setContentView. */
    static void styleWindow(Activity a) {
        boolean night = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsController c = a.getWindow().getInsetsController();
        if (c != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(night ? 0 : light, light);
        }
        a.getWindow().getDecorView().setBackgroundColor(color(a, com.google.android.material.R.attr.colorSurface));
    }

    /** Pads a view by the system bars, keeping its own padding. */
    static void padForBars(View v) {
        final int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets in = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(l + in.left, t + in.top, r + in.right, b + in.bottom);
            return insets;
        });
    }

    // ---------- Basics ----------

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static int color(Context c, int attr) {
        return MaterialColors.getColor(c, attr, 0xFF808080);
    }

    static int primary(Context c) {
        return color(c, android.R.attr.colorPrimary);
    }

    static int onSurface(Context c) {
        return color(c, com.google.android.material.R.attr.colorOnSurface);
    }

    static int onSurfaceVariant(Context c) {
        return color(c, com.google.android.material.R.attr.colorOnSurfaceVariant);
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A column that never grows wider than maxDp, centred: long lines stay readable on a tablet. */
    static LinearLayout readableColumn(Context c, int maxDp) {
        final int max = dp(c, maxDp);
        LinearLayout l = new LinearLayout(c) {
            @Override
            protected void onMeasure(int w, int h) {
                int size = MeasureSpec.getSize(w);
                if (size > max) w = MeasureSpec.makeMeasureSpec(max, MeasureSpec.getMode(w));
                super.onMeasure(w, h);
            }
        };
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static FrameLayout.LayoutParams centred() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL);
    }

    // ---------- Type (Material 3 type scale) ----------

    static TextView text(Context c, int appearance, CharSequence s, int color) {
        TextView t = new TextView(c);
        t.setTextAppearance(appearance);
        t.setTextColor(color);
        // Align by the app's language, not by the first word: "Claude: …" in Arabic still starts on the right.
        t.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setText(s);
        return t;
    }

    /** A screen title. */
    static TextView headline(Context c, CharSequence s) {
        TextView t = text(c, com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium, s, onSurface(c));
        t.setPadding(0, dp(c, 8), 0, dp(c, 12));
        return t;
    }

    /** Explanatory text under a title. */
    static TextView body(Context c, CharSequence s) {
        TextView t = text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge, s, onSurfaceVariant(c));
        t.setLineSpacing(0, 1.1f);
        t.setPadding(0, 0, 0, dp(c, 12));
        return t;
    }

    /** Small print: notes and details. */
    static TextView note(Context c, CharSequence s) {
        TextView t = text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium, s, onSurfaceVariant(c));
        t.setLineSpacing(0, 1.1f);
        t.setPadding(0, dp(c, 4), 0, dp(c, 8));
        return t;
    }

    /** The name of a group of settings, in the primary colour. */
    static TextView section(Context c, CharSequence s) {
        TextView t = text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall, s, primary(c));
        t.setPadding(0, dp(c, 28), 0, dp(c, 10));
        t.setAccessibilityHeading(true);
        return t;
    }

    // ---------- Buttons ----------

    static final int FILLED = 0, TONAL = 1, OUTLINED = 2, PLAIN = 3, ICON = 4;

    static MaterialButton button(Context c, int kind, CharSequence label, View.OnClickListener l) {
        Context themed = c;
        if (kind == TONAL) themed = new ContextThemeWrapper(c, R.style.ThemeOverlay_ScreenAsk_TonalButton);
        else if (kind == OUTLINED) themed = new ContextThemeWrapper(c, R.style.ThemeOverlay_ScreenAsk_OutlinedButton);
        else if (kind == PLAIN) themed = new ContextThemeWrapper(c, R.style.ThemeOverlay_ScreenAsk_TextButton);
        else if (kind == ICON) themed = new ContextThemeWrapper(c, R.style.ThemeOverlay_ScreenAsk_IconButton);
        MaterialButton b = new MaterialButton(themed);
        b.setText(label);
        b.setAllCaps(false);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ---------- Option cards ----------

    /**
     * A list of options shown as cards: a title, an optional line of supporting text, an optional icon, and a
     * radio button (one choice) or a check box (several). The whole card is the touch target.
     */
    static final class Options extends LinearLayout {
        private final boolean multi;
        private final List<Integer> values = new ArrayList<>();
        private final List<MaterialCardView> cards = new ArrayList<>();
        private final List<CompoundButton> marks = new ArrayList<>();
        private final List<TextView[]> texts = new ArrayList<>();
        private IntConsumer listener;

        Options(Context c, boolean multi) {
            super(c);
            this.multi = multi;
            setOrientation(VERTICAL);
        }

        Options onPick(IntConsumer l) {
            listener = l;
            return this;
        }

        Options add(int value, CharSequence title, CharSequence detail) {
            return add(value, title, detail, null, true);
        }

        Options add(int value, CharSequence title, CharSequence detail, Drawable icon, boolean enabled) {
            Context c = getContext();
            MaterialCardView card = new MaterialCardView(c, null,
                    com.google.android.material.R.attr.materialCardViewOutlinedStyle);
            card.setRadius(dp(c, 16));
            card.setCardElevation(0);

            LinearLayout row = new LinearLayout(c);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(c, detail == null ? 56 : 72));
            int pv = dp(c, detail == null ? 4 : 12);
            row.setPaddingRelative(dp(c, 16), pv, dp(c, 8), pv);

            if (icon != null) {
                ImageView iv = new ImageView(c);
                iv.setImageDrawable(icon);
                LayoutParams ilp = new LayoutParams(dp(c, 40), dp(c, 40));
                ilp.setMarginEnd(dp(c, 16));
                row.addView(iv, ilp);
            }

            LinearLayout col = column(c);
            TextView t = text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium, title, onSurface(c));
            col.addView(t);
            TextView d = null;
            if (detail != null) {
                d = text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium, detail, onSurfaceVariant(c));
                d.setPadding(0, dp(c, 2), 0, 0);
                col.addView(d);
            }
            row.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            CompoundButton mark = multi ? new MaterialCheckBox(c) : new MaterialRadioButton(c);
            mark.setClickable(false);
            mark.setFocusable(false);
            mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams mlp = wrap();
            mlp.setMarginStart(dp(c, 8));
            row.addView(mark, mlp);

            card.addView(row);
            card.setEnabled(enabled);
            card.setAlpha(enabled ? 1f : 0.5f);
            card.setContentDescription(detail == null ? title : title + ". " + detail);
            final int index = values.size();
            card.setOnClickListener(v -> {
                if (multi) setChecked(index, !marks.get(index).isChecked());
                else select(index);
                if (listener != null) listener.accept(values.get(index));
            });
            card.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(multi ? android.widget.CheckBox.class.getName() : RadioButton.class.getName());
                    info.setCheckable(true);
                    info.setChecked(marks.get(index).isChecked());
                }
            });

            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(c, 8);
            addView(card, lp);
            values.add(value);
            cards.add(card);
            marks.add(mark);
            texts.add(new TextView[]{t, d});
            paint(index);
            return this;
        }

        /** One-choice lists: mark the option with this value. */
        Options value(int v) {
            int i = values.indexOf(v);
            if (i >= 0) select(i);
            return this;
        }

        boolean isChecked(int value) {
            int i = values.indexOf(value);
            return i >= 0 && marks.get(i).isChecked();
        }

        Options check(int value, boolean on) {
            int i = values.indexOf(value);
            if (i >= 0) setChecked(i, on);
            return this;
        }

        private void select(int index) {
            for (int i = 0; i < marks.size(); i++) setChecked(i, i == index);
        }

        private void setChecked(int i, boolean on) {
            marks.get(i).setChecked(on);
            paint(i);
        }

        /** A chosen card takes the secondary container colour; the others stay on the surface with an outline. */
        private void paint(int i) {
            Context c = getContext();
            boolean on = marks.get(i).isChecked();
            MaterialCardView card = cards.get(i);
            int bg = on ? color(c, com.google.android.material.R.attr.colorSecondaryContainer)
                    : color(c, com.google.android.material.R.attr.colorSurface);
            card.setCardBackgroundColor(bg);
            card.setStrokeColor(on ? bg : color(c, com.google.android.material.R.attr.colorOutlineVariant));
            TextView[] tv = texts.get(i);
            tv[0].setTextColor(on ? color(c, com.google.android.material.R.attr.colorOnSecondaryContainer) : onSurface(c));
            if (tv[1] != null) {
                tv[1].setTextColor(on ? color(c, com.google.android.material.R.attr.colorOnSecondaryContainer) : onSurfaceVariant(c));
            }
            card.setStateDescription(c.getString(on ? R.string.ui_selected : R.string.ui_not_selected));
        }
    }

    // ---------- Rows ----------

    /** A tappable card with a label, its current value, and a drop-down arrow: opens a list to choose from. */
    static TextView[] pickerRow(LinearLayout parent, CharSequence label, CharSequence value, View.OnClickListener l) {
        Context c = parent.getContext();
        MaterialCardView card = new MaterialCardView(c, null, com.google.android.material.R.attr.materialCardViewOutlinedStyle);
        card.setRadius(dp(c, 16));
        card.setCardElevation(0);
        card.setStrokeColor(color(c, com.google.android.material.R.attr.colorOutline));
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 64));
        row.setPaddingRelative(dp(c, 16), dp(c, 10), dp(c, 12), dp(c, 10));
        LinearLayout col = column(c);
        TextView lab = text(c, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium, label, onSurfaceVariant(c));
        TextView val = text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium, value, onSurface(c));
        col.addView(lab);
        col.addView(val);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView arrow = new ImageView(c);
        arrow.setImageResource(R.drawable.ic_arrow_drop_down);
        arrow.setColorFilter(onSurfaceVariant(c));
        row.addView(arrow, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
        card.addView(row);
        card.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 8);
        parent.addView(card, lp);
        return new TextView[]{lab, val};
    }

    /** A setting that is on or off: title, supporting text, and a switch. The whole row toggles it. */
    static MaterialSwitch switchRow(LinearLayout parent, CharSequence title, CharSequence detail,
                                    CompoundButton.OnCheckedChangeListener l) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, detail == null ? 56 : 72));
        row.setPadding(0, dp(c, 8), 0, dp(c, 8));
        LinearLayout col = column(c);
        col.addView(text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium, title, onSurface(c)));
        if (detail != null) {
            TextView d = text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium, detail, onSurfaceVariant(c));
            d.setPadding(0, dp(c, 2), 0, 0);
            col.addView(d);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialSwitch sw = new MaterialSwitch(c);
        sw.setContentDescription(title);
        LinearLayout.LayoutParams slp = wrap();
        slp.setMarginStart(dp(c, 16));
        row.addView(sw, slp);
        TypedRipple.apply(row);
        row.setOnClickListener(v -> sw.toggle());
        sw.setOnCheckedChangeListener(l);
        parent.addView(row);
        return sw;
    }

    /** The background ripple used by rows that are not cards. */
    private static final class TypedRipple {
        static void apply(View v) {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (v.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                v.setBackgroundResource(tv.resourceId);
            }
        }
    }

    /** A line that says whether something is done: an icon and text on a tinted, rounded background. */
    static final class Status extends LinearLayout {
        private final ImageView icon;
        private final TextView label;
        private final GradientDrawable bg = new GradientDrawable();

        Status(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPaddingRelative(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
            bg.setCornerRadius(dp(c, 12));
            setBackground(bg);
            icon = new ImageView(c);
            LayoutParams ilp = new LayoutParams(dp(c, 20), dp(c, 20));
            ilp.setMarginEnd(dp(c, 12));
            addView(icon, ilp);
            label = text(c, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge, "", onSurface(c));
            addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        Status set(boolean ok, CharSequence s) {
            Context c = getContext();
            int container = color(c, ok ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorErrorContainer);
            int on = color(c, ok ? com.google.android.material.R.attr.colorOnSecondaryContainer
                    : com.google.android.material.R.attr.colorOnErrorContainer);
            bg.setColor(container);
            icon.getLayoutParams().width = dp(c, 20);
            ((LayoutParams) icon.getLayoutParams()).setMarginEnd(dp(c, 12));
            icon.setImageResource(ok ? R.drawable.ic_check_circle : R.drawable.ic_error);
            icon.setColorFilter(on);
            label.setTextColor(on);
            label.setText(s);
            setVisibility(TextUtils.isEmpty(s) ? GONE : VISIBLE);
            return this;
        }

        /** A neutral line (no icon), e.g. while something is downloading. */
        Status neutral(CharSequence s) {
            Context c = getContext();
            bg.setColor(color(c, com.google.android.material.R.attr.colorSurfaceContainerHigh));
            icon.setImageDrawable(null);
            ((LayoutParams) icon.getLayoutParams()).setMarginEnd(0);
            icon.getLayoutParams().width = 0;
            label.setTextColor(onSurfaceVariant(c));
            label.setText(s);
            setVisibility(VISIBLE);
            return this;
        }
    }

    /** A row for one way of using the app: an icon, a short title and one line of explanation. */
    static void howRow(LinearLayout parent, int iconRes, CharSequence title, CharSequence detail) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setPadding(0, dp(c, 10), 0, dp(c, 10));
        ImageView iv = new ImageView(c);
        iv.setImageResource(iconRes);
        iv.setColorFilter(primary(c));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24));
        ilp.setMarginEnd(dp(c, 16));
        ilp.topMargin = dp(c, 2);
        row.addView(iv, ilp);
        LinearLayout col = column(c);
        col.addView(text(c, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium, title, onSurface(c)));
        TextView d = text(c, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium, detail, onSurfaceVariant(c));
        d.setPadding(0, dp(c, 2), 0, 0);
        col.addView(d);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }

    static Drawable appIcon(Context c, AiTarget t) {
        try {
            return c.getPackageManager().getApplicationIcon(t.pkg);
        } catch (Exception e) {
            return null;
        }
    }

    /** The app's icon as a full circle, the same size on every device: some of them put a plate or a margin around icons. */
    static Drawable roundIcon(Context c, AiTarget t) {
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            android.content.pm.ApplicationInfo app = pm.getApplicationInfo(t.pkg, 0);
            Drawable own = pm.getResourcesForApplication(app).getDrawable(app.icon, null); // as the app brings it
            if (own instanceof AdaptiveIconDrawable) {
                Drawable back = ((AdaptiveIconDrawable) own).getBackground(), front = ((AdaptiveIconDrawable) own).getForeground();
                if (back != null && front != null) {
                    // The layers are 108 wide, of which the middle 72 are for show.
                    return new RoundIcon(1.5f, back, front);
                }
            }
        } catch (Exception ignored) { // not to be had: the device's own picture of it then
        }
        Drawable d = appIcon(c, t);
        return d == null ? null : new RoundIcon(1.18f, d); // a little larger, to fill the circle in spite of a margin
    }

    /** A picture, in one or more layers, cut to a circle. The bounds are the circle's; the picture is larger by this factor. */
    private static final class RoundIcon extends Drawable {
        private final float larger;
        private final Drawable[] layers;
        private final Path circle = new Path();
        private int alpha = 255;

        RoundIcon(float larger, Drawable... layers) {
            this.larger = larger;
            this.layers = layers;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            circle.reset();
            circle.addCircle(b.exactCenterX(), b.exactCenterY(), b.width() / 2f, Path.Direction.CW);
            int more = Math.round(b.width() / 2f * (larger - 1));
            for (Drawable d : layers) d.setBounds(b.left - more, b.top - more, b.right + more, b.bottom + more);
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            int saved = alpha == 255 ? c.save() : c.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha); // the layers as one
            c.clipPath(circle);
            for (Drawable d : layers) d.draw(c);
            c.restoreToCount(saved);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
            for (Drawable d : layers) d.setColorFilter(f);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
