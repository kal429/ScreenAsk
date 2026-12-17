package com.darkachli.screenask;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * First-run setup, step by step:
 * 1 welcome and language, 2 which AI apps, 3 how the AI opens, 4 accessibility (with the prominent
 * disclosure Google Play requires before asking for it), 5 how to use the handle.
 */
public class SetupActivity extends Activity {

    private static final int STEPS = 5;
    private int step = 0;
    private LinearLayout content;
    private Button back, next;
    private TextView progress;
    private final List<CheckBox> aiBoxes = new ArrayList<>();
    private RadioGroup modeGroup;
    private TextView a11yStatus;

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

    private void go(int s) {
        step = Math.max(0, Math.min(STEPS - 1, s));
        show();
    }

    private void show() {
        content.removeAllViews();
        aiBoxes.clear();
        modeGroup = null;
        a11yStatus = null;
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
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(v -> {
            LocaleManager lm = getSystemService(LocaleManager.class);
            if (lm != null) lm.setApplicationLocales(new LocaleList(Locale.forLanguageTag(tag)));
        });
        return b;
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
        modeGroup = new RadioGroup(this);
        int[][] modes = {{1, R.string.setup_mode_popup, R.string.setup_mode_popup_desc},
                {0, R.string.setup_mode_full, R.string.setup_mode_full_desc},
                {2, R.string.setup_mode_split, R.string.setup_mode_split_desc}};
        for (int[] m : modes) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(m[0]);
            rb.setText(getString(m[1]) + "\n" + getString(m[2]));
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            rb.setPadding(dp(8), dp(12), 0, dp(12));
            modeGroup.addView(rb);
            if (m[0] == Store.openMode(this)) modeGroup.check(rb.getId());
        }
        content.addView(modeGroup);
    }

    // Step 4: accessibility, with the prominent disclosure and consent
    private void showAccessibility() {
        content.addView(title(R.string.setup_a11y_title));
        content.addView(body(getString(R.string.setup_a11y_disclosure)));
        a11yStatus = body("");
        a11yStatus.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(a11yStatus);
        Button agree = new Button(this);
        agree.setAllCaps(false);
        agree.setText(R.string.setup_a11y_agree);
        agree.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (RuntimeException ignored) {
            }
        });
        content.addView(agree);
        content.addView(body(getString(R.string.setup_a11y_restricted)));
        Button info = new Button(this, null, android.R.attr.borderlessButtonStyle);
        info.setAllCaps(false);
        info.setText(R.string.btn_app_info);
        info.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            } catch (RuntimeException ignored) {
            }
        });
        content.addView(info);
        updateA11yStatus();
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

    // Step 5: how to use it
    private void showDone() {
        content.addView(title(R.string.setup_done_title));
        content.addView(body(getString(R.string.setup_done_body)));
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
        } else if (step == 2 && modeGroup != null) {
            View v = modeGroup.findViewById(modeGroup.getCheckedRadioButtonId());
            Store.setOpenMode(this, v == null ? 1 : (Integer) v.getTag());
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
