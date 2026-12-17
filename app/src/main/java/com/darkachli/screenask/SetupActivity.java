package com.darkachli.screenask;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * First-run setup, step by step:
 * 1 welcome and language, 2 which AI apps, 3 how the AI opens, 4 sending (auto-send, same chat, Claude),
 * 5 where the "Ask AI" tab sits, 6 translation, 7 accessibility (with the prominent disclosure Google Play
 * requires before asking for it), 8 battery and how to use it.
 * Every choice is saved as soon as it is made, and can be changed later in the settings.
 */
public class SetupActivity extends Activity {

    private static final int STEPS = 8;
    private int step = 0;
    private LinearLayout content;
    private Button back, next;
    private TextView progress;
    private final List<CheckBox> aiBoxes = new ArrayList<>();
    private TextView a11yStatus, batteryStatus, packStatus;
    private EditText projectName;
    private Translator packTranslator;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) step = state.getInt("step", 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(32), dp(24), dp(24));

        progress = new TextView(this);
        progress.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        root.addView(progress);

        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.END);
        back = new Button(this, null, android.R.attr.borderlessButtonStyle);
        back.setAllCaps(false);
        back.setText(R.string.setup_back);
        back.setOnClickListener(v -> go(step - 1));
        next = new Button(this);
        next.setAllCaps(false);
        next.setOnClickListener(v -> onNext());
        nav.addView(back);
        nav.addView(next);
        root.addView(nav);

        // Android 15+ draws edge to edge: keep content clear of the system bars.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                v.setPadding(dp(24) + in.left, dp(16) + in.top, dp(24) + in.right, dp(16) + in.bottom);
            }
            return insets;
        });
        setContentView(root);
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", step);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (a11yStatus != null) updateA11yStatus();
        if (batteryStatus != null) updateBatteryStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveProject();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (packTranslator != null) packTranslator.close();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView title(int res) {
        TextView t = new TextView(this);
        t.setText(res);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(12), 0, dp(12));
        return t;
    }

    private TextView body(CharSequence s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(4), 0, dp(8));
        return t;
    }

    private TextView subtitle(int res) {
        TextView t = body(getString(res));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setPadding(0, dp(18), 0, dp(4));
        return t;
    }

    private Button button(int label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(l);
        return b;
    }

    /** A radio group of {value, label, description (0 = none)}; calls pick with the value chosen. */
    private RadioGroup choices(int[][] options, int current, java.util.function.IntConsumer pick) {
        RadioGroup g = new RadioGroup(this);
        for (int[] m : options) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(m[0]);
            rb.setText(m[2] != 0 ? getString(m[1]) + "\n" + getString(m[2]) : getString(m[1]));
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            rb.setPadding(dp(8), dp(10), 0, dp(10));
            g.addView(rb);
            if (m[0] == current) g.check(rb.getId());
        }
        g.setOnCheckedChangeListener((group, id) -> {
            View v = group.findViewById(id);
            if (v != null) pick.accept((Integer) v.getTag());
        });
        return g;
    }

    private void go(int s) {
        saveProject();
        step = Math.max(0, Math.min(STEPS - 1, s));
        show();
    }

    private void show() {
        content.removeAllViews();
        aiBoxes.clear();
        a11yStatus = batteryStatus = packStatus = null;
        projectName = null;
        progress.setText(getString(R.string.setup_step, step + 1, STEPS));
        back.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        next.setText(step == STEPS - 1 ? R.string.setup_finish : R.string.setup_next);
        switch (step) {
            case 0:
                showWelcome();
                break;
            case 1:
                showAis();
                break;
            case 2:
                showMode();
                break;
            case 3:
                showSending();
                break;
            case 4:
                showHandle();
                break;
            case 5:
                showTranslation();
                break;
            case 6:
                showAccessibility();
                break;
            default:
                showDone();
                break;
        }
    }

    // Step 1: welcome and language
    private void showWelcome() {
        content.addView(title(R.string.setup_welcome_title));
        content.addView(body(getString(R.string.setup_welcome_body)));
        if (Build.VERSION.SDK_INT >= 33) {
            content.addView(body(getString(R.string.language)));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(langButton(R.string.lang_en, "en"));
            row.addView(langButton(R.string.lang_ar, "ar"));
            content.addView(row);
        }
    }

    private Button langButton(int label, String tag) {
        return button(label, v -> {
            LocaleManager lm = getSystemService(LocaleManager.class);
            if (lm != null) lm.setApplicationLocales(new LocaleList(Locale.forLanguageTag(tag)));
        });
    }

    // Step 2: which AI apps
    private void showAis() {
        content.addView(title(R.string.setup_ai_title));
        content.addView(body(getString(R.string.setup_ai_body)));
        for (AiTarget t : AiTarget.values()) {
            CheckBox cb = new CheckBox(this);
            cb.setTag(t);
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            cb.setPadding(dp(8), dp(10), 0, dp(10));
            boolean installed = Dispatcher.isInstalled(this, t);
            cb.setText(installed ? t.label : t.label + " — " + getString(R.string.chat_not_installed));
            cb.setEnabled(installed);
            cb.setChecked(installed && Store.aiEnabled(this, t));
            content.addView(cb);
            aiBoxes.add(cb);
        }
    }

    // Step 3: how the AI opens
    private void showMode() {
        content.addView(title(R.string.setup_mode_title));
        content.addView(body(getString(R.string.setup_mode_body)));
        content.addView(choices(new int[][]{
                {1, R.string.setup_mode_popup, R.string.setup_mode_popup_desc},
                {0, R.string.setup_mode_full, R.string.setup_mode_full_desc},
                {2, R.string.setup_mode_split, R.string.setup_mode_split_desc}},
                Store.openMode(this), m -> Store.setOpenMode(this, m)));
    }

    // Step 4: sending — auto-send, same chat, and Claude's "Send to" choice
    private void showSending() {
        content.addView(title(R.string.setup_send_title));
        content.addView(subtitle(R.string.setup_send_auto));
        content.addView(choices(new int[][]{
                {1, R.string.setup_send_auto_on, R.string.setup_send_auto_on_desc},
                {0, R.string.setup_send_auto_off, R.string.setup_send_auto_off_desc}},
                Store.autoSend(this) ? 1 : 0, v -> Store.setAutoSend(this, v == 1)));

        content.addView(subtitle(R.string.setup_send_chat));
        content.addView(choices(new int[][]{
                {1, R.string.setup_send_same, R.string.setup_send_same_desc},
                {0, R.string.setup_send_new, R.string.setup_send_new_desc}},
                Store.keepSameChat(this) ? 1 : 0, v -> Store.setKeepSameChat(this, v == 1)));

        if (Store.aiEnabled(this, AiTarget.CLAUDE) && Dispatcher.isInstalled(this, AiTarget.CLAUDE)) {
            content.addView(subtitle(R.string.claude_title));
            content.addView(body(getString(R.string.setup_send_claude)));
            projectName = new EditText(this);
            projectName.setHint(R.string.claude_project_hint);
            projectName.setSingleLine(true);
            projectName.setText(Store.claudeProject(this));
            projectName.setEnabled(Store.claudeMode(this) == Store.CLAUDE_PROJECT);
            content.addView(choices(new int[][]{
                    {Store.CLAUDE_NEW, R.string.claude_new, 0},
                    {Store.CLAUDE_PROJECT, R.string.claude_project, 0},
                    {Store.CLAUDE_ASK, R.string.claude_ask, 0}},
                    Store.claudeMode(this), m -> {
                        Store.setClaudeMode(this, m);
                        projectName.setEnabled(m == Store.CLAUDE_PROJECT);
                    }));
            content.addView(projectName);
        }
    }

    private void saveProject() {
        if (projectName != null) Store.setClaudeProject(this, projectName.getText().toString().trim());
    }

    // Step 5: where the "Ask AI" tab sits
    private void showHandle() {
        content.addView(title(R.string.setup_handle_title));
        content.addView(body(getString(R.string.setup_handle_body)));
        final HandlePreview preview = new HandlePreview(this, Store.handlePos(this));
        content.addView(choices(new int[][]{
                {QuickHandle.POS_LEFT, R.string.handle_left, 0},
                {QuickHandle.POS_RIGHT, R.string.handle_right, 0},
                {QuickHandle.POS_BOTTOM, R.string.handle_bottom, 0}},
                Store.handlePos(this), p -> {
                    Store.setHandlePos(this, p);
                    AutoSendService.refreshHandle();
                    preview.setPos(p);
                }));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(260), dp(170));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(12);
        content.addView(preview, lp);
    }

    /** A small drawing of a tablet with the "Ask AI" tab where it will sit. */
    private static final class HandlePreview extends View {
        private int pos;
        private final float d;
        private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint screen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tab = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

        HandlePreview(Context c, int pos) {
            super(c);
            this.pos = pos;
            d = c.getResources().getDisplayMetrics().density;
            frame.setColor(0xFF3C4043);
            screen.setColor(0xFFE8EAED);
            tab.setColor(0xF2202124);
            ink.setColor(Color.WHITE);
            ink.setTextSize(7 * d);
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            ink.setTextAlign(Paint.Align.CENTER);
        }

        void setPos(int p) {
            pos = p;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), b = 8 * d;
            c.drawRoundRect(new RectF(0, 0, w, h), 14 * d, 14 * d, frame);
            RectF s = new RectF(b, b, w - b, h - b);
            c.drawRoundRect(s, 6 * d, 6 * d, screen);
            float len = 52 * d, dep = 17 * d, st = 2 * d;
            int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
            RectF t;
            if (pos == QuickHandle.POS_BOTTOM) {
                t = new RectF(s.centerX() - len / 2, s.bottom - dep - 6 * d, s.centerX() + len / 2, s.bottom - 6 * d);
                c.drawRoundRect(t, 6 * d, 6 * d, tab);
                stripe.setShader(new LinearGradient(t.left, 0, t.right, 0, cols, null, Shader.TileMode.CLAMP));
                c.drawRect(t.left + 6 * d, t.top, t.right - 6 * d, t.top + st, stripe);
                c.drawText("✦ Ask AI", t.centerX(), t.centerY() + 3 * d, ink);
            } else {
                boolean left = pos == QuickHandle.POS_LEFT;
                t = left ? new RectF(s.left, s.centerY() - len / 2, s.left + dep, s.centerY() + len / 2)
                        : new RectF(s.right - dep, s.centerY() - len / 2, s.right, s.centerY() + len / 2);
                c.drawRoundRect(t, 6 * d, 6 * d, tab);
                stripe.setShader(new LinearGradient(0, t.top, 0, t.bottom, cols, null, Shader.TileMode.CLAMP));
                float sx = left ? t.right - st : t.left;
                c.drawRect(sx, t.top + 5 * d, sx + st, t.bottom - 5 * d, stripe);
                c.save();
                c.rotate(left ? -90 : 90, t.centerX(), t.centerY());
                c.drawText("✦ Ask AI", t.centerX(), t.centerY() + 3 * d, ink);
                c.restore();
            }
        }
    }

    // Step 6: translation
    private void showTranslation() {
        content.addView(title(R.string.setup_tr_title));
        content.addView(subtitle(R.string.tr_mode));
        content.addView(choices(new int[][]{
                {0, R.string.setup_tr_device, R.string.setup_tr_device_desc},
                {1, R.string.setup_tr_ai, R.string.setup_tr_ai_desc}},
                Store.translateMode(this).equals("ai") ? 1 : 0,
                m -> Store.setTranslateMode(this, m == 1 ? "ai" : "device")));

        content.addView(subtitle(R.string.tr_lang));
        final List<String> codes = TranslateActivity.sortedLanguages(false);
        final Button lang = button(R.string.tr_lang, null);
        lang.setText(TranslateActivity.langName(Store.translateTarget(this)) + "  ▾");
        lang.setOnClickListener(v -> {
            String[] names = new String[codes.size()];
            int checked = 0;
            for (int k = 0; k < codes.size(); k++) {
                names[k] = TranslateActivity.langName(codes.get(k));
                if (codes.get(k).equals(Store.translateTarget(this))) checked = k;
            }
            new AlertDialog.Builder(this)
                    .setTitle(R.string.tl_to)
                    .setSingleChoiceItems(names, checked, (dlg, which) -> {
                        dlg.dismiss();
                        String code = codes.get(which);
                        Store.setTranslateTarget(this, code);
                        // The AI method only knows Arabic and English.
                        if (code.equals("ar") || code.equals("en")) Store.setTranslateLang(this, code);
                        lang.setText(TranslateActivity.langName(code) + "  ▾");
                        if (packStatus != null) packStatus.setText("");
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
        content.addView(lang);

        content.addView(subtitle(R.string.setup_tr_pack));
        content.addView(body(getString(R.string.setup_tr_pack_desc)));
        content.addView(button(R.string.setup_tr_pack_btn, v -> downloadPack()));
        packStatus = body("");
        packStatus.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(packStatus);
    }

    /** Downloads the English ↔ chosen language pack now, so the first translation is instant and works offline. */
    private void downloadPack() {
        String target = TranslateLanguage.fromLanguageTag(Store.translateTarget(this));
        if (target == null) target = TranslateLanguage.ARABIC;
        final TextView st = packStatus;
        if (target.equals(TranslateLanguage.ENGLISH)) {
            st.setText(R.string.setup_tr_pack_ready);
            return;
        }
        if (packTranslator != null) packTranslator.close();
        packTranslator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(target)
                .build());
        st.setText(R.string.setup_tr_pack_busy);
        packTranslator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(x -> st.setText(R.string.setup_tr_pack_ready))
                .addOnFailureListener(e -> st.setText(R.string.tl_no_pack));
    }

    // Step 7: accessibility, with the prominent disclosure and consent
    private void showAccessibility() {
        content.addView(title(R.string.setup_a11y_title));
        content.addView(body(getString(R.string.setup_a11y_disclosure)));
        a11yStatus = body("");
        a11yStatus.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(a11yStatus);
        content.addView(button(R.string.setup_a11y_agree, v -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        content.addView(body(getString(R.string.setup_a11y_restricted)));
        Button info = new Button(this, null, android.R.attr.borderlessButtonStyle);
        info.setAllCaps(false);
        info.setText(R.string.btn_app_info);
        info.setOnClickListener(v -> openAppInfo());
        content.addView(info);
        updateA11yStatus();
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException ignored) {
        }
    }

    private void openAppInfo() {
        open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    private void updateA11yStatus() {
        a11yStatus.setText(isAccessibilityOn() ? R.string.setup_a11y_on : R.string.setup_a11y_off);
    }

    private boolean isAccessibilityOn() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName cn = new ComponentName(this, AutoSendService.class);
        String all = enabled.toLowerCase(Locale.ROOT);
        return all.contains(cn.flattenToString().toLowerCase(Locale.ROOT))
                || all.contains(cn.flattenToShortString().toLowerCase(Locale.ROOT));
    }

    // Step 8: battery, and how to use it
    private void showDone() {
        content.addView(title(R.string.setup_done_title));
        int where = Store.handlePos(this) == QuickHandle.POS_LEFT ? R.string.setup_done_left
                : Store.handlePos(this) == QuickHandle.POS_RIGHT ? R.string.setup_done_right : R.string.setup_done_bottom;
        content.addView(body(getString(R.string.setup_done_body, getString(where))));

        content.addView(subtitle(R.string.setup_battery_title));
        content.addView(body(getString(R.string.setup_battery_body)));
        batteryStatus = body("");
        batteryStatus.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(batteryStatus);
        content.addView(button(R.string.btn_app_info, v -> openAppInfo()));
        updateBatteryStatus();
    }

    private void updateBatteryStatus() {
        PowerManager pm = getSystemService(PowerManager.class);
        boolean free = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        batteryStatus.setText(free ? R.string.setup_battery_ok : R.string.setup_battery_no);
    }

    private void onNext() {
        if (step == 1) {
            List<AiTarget> chosen = new ArrayList<>();
            for (CheckBox cb : aiBoxes) if (cb.isChecked()) chosen.add((AiTarget) cb.getTag());
            if (chosen.isEmpty()) {
                android.widget.Toast.makeText(this, R.string.setup_ai_none, android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            Store.setEnabledAis(this, chosen);
        } else if (step == STEPS - 1) {
            Store.setSetupDone(this, true);
            AutoSendService.refreshHandle();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
            return;
        }
        go(step + 1);
    }
}
