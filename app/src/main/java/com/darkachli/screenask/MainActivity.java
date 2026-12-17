package com.darkachli.screenask;

import android.app.Activity;
import android.app.LocaleManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;

/** Setup steps, the daily chat of each AI, and settings. */
public class MainActivity extends Activity {

    private TextView a11yStatus;
    private TextView assistStatus;
    private Switch autoSwitch;
    private Switch popupSwitch;
    private Switch handleSwitch;
    private Switch splitSwitch;
    private RadioGroup trAiGroup;
    private RadioGroup trLangGroup;
    private RadioGroup handleGroup;
    private Switch keepSwitch;
    private RadioGroup claudeGroup;
    private EditText projectName;
    private TextView diag;
    private LinearLayout chats;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Store.setupDone(this)) {
            startActivity(new Intent(this, SetupActivity.class));
            finish();
            return;
        }
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(CharSequence s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView header(int res) {
        TextView t = text(getString(res), 19, true);
        t.setPadding(0, dp(24), 0, dp(6));
        return t;
    }

    private Button button(int res, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(res);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) r.addView(v);
        return r;
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = vertical();
        root.setPadding(dp(20), dp(24), dp(20), dp(40));
        sv.addView(root);

        root.addView(text(getString(R.string.app_name), 26, true));
        root.addView(text(getString(R.string.author), 13, false));
        root.addView(button(R.string.setup_again, v -> startActivity(new Intent(this, SetupActivity.class))));

        root.addView(header(R.string.how_title));
        root.addView(text(getString(R.string.how_desc), 15, false));

        // The quick handle: tap/long-press opens ScreenAsk, drag sends the screen at once.
        root.addView(header(R.string.handle_title));
        handleSwitch = new Switch(this);
        handleSwitch.setText(R.string.handle_on);
        handleSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        handleSwitch.setPadding(0, dp(4), 0, dp(4));
        handleSwitch.setOnCheckedChangeListener((b, on) -> {
            Store.setHandleEnabled(this, on);
            AutoSendService.refreshHandle();
        });
        root.addView(handleSwitch);
        root.addView(text(getString(R.string.handle_desc), 14, false));
        handleGroup = new RadioGroup(this);
        int[][] spots = {{QuickHandle.POS_BOTTOM, R.string.handle_bottom}, {QuickHandle.POS_RIGHT, R.string.handle_right},
                {QuickHandle.POS_LEFT, R.string.handle_left}};
        for (int[] sp : spots) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(sp[0]);
            rb.setText(sp[1]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            handleGroup.addView(rb);
        }
        handleGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null && (Integer) v.getTag() != Store.handlePos(this)) {
                Store.setHandlePos(this, (Integer) v.getTag());
                AutoSendService.refreshHandle();
            }
        });
        root.addView(handleGroup);

        // Step 1: accessibility (floating button + auto-send)
        root.addView(header(R.string.setup_title));
        root.addView(text(getString(R.string.step_a11y), 15, true));
        root.addView(text(getString(R.string.step_a11y_desc), 14, false));
        a11yStatus = text("", 14, true);
        root.addView(a11yStatus);
        root.addView(row(
                button(R.string.btn_open_a11y, v -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),
                button(R.string.btn_app_info, v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))));
        root.addView(text(getString(R.string.step_shortcut), 14, false));
        root.addView(button(R.string.btn_open_shortcut, v -> openShortcutSettings()));

        // Step 2 (optional): home long-press as assistant
        root.addView(text(getString(R.string.step_assistant), 15, true));
        root.addView(text(getString(R.string.step_assistant_desc), 14, false));
        assistStatus = text("", 14, true);
        root.addView(assistStatus);
        root.addView(button(R.string.btn_open_assistant, v -> openDefaultApps()));

        autoSwitch = new Switch(this);
        autoSwitch.setText(R.string.auto_send);
        autoSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        autoSwitch.setPadding(0, dp(16), 0, dp(4));
        autoSwitch.setOnCheckedChangeListener((b, on) -> Store.setAutoSend(this, on));
        root.addView(autoSwitch);
        root.addView(text(getString(R.string.auto_send_hint), 14, false));

        popupSwitch = new Switch(this);
        popupSwitch.setText(R.string.popup);
        popupSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        popupSwitch.setPadding(0, dp(16), 0, dp(4));
        popupSwitch.setOnCheckedChangeListener((b, on) -> Store.setPopup(this, on));
        root.addView(popupSwitch);
        root.addView(text(getString(R.string.popup_hint), 14, false));

        splitSwitch = new Switch(this);
        splitSwitch.setText(R.string.split);
        splitSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        splitSwitch.setPadding(0, dp(16), 0, dp(4));
        splitSwitch.setOnCheckedChangeListener((b, on) -> Store.setSplit(this, on));
        root.addView(splitSwitch);
        root.addView(text(getString(R.string.split_hint), 14, false));

        // Translation: which AI, and into which language
        root.addView(header(R.string.tr_title));
        root.addView(text(getString(R.string.tr_desc), 14, false));
        root.addView(text(getString(R.string.tr_mode), 15, true));
        RadioGroup trModeGroup = new RadioGroup(this);
        String[][] trModes = {{"device", getString(R.string.tr_mode_device)}, {"ai", getString(R.string.tr_mode_ai)}};
        for (String[] m : trModes) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(m[0]);
            rb.setText(m[1]);
            trModeGroup.addView(rb);
            if (m[0].equals(Store.translateMode(this))) rb.setChecked(true);
        }
        trModeGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) Store.setTranslateMode(this, (String) v.getTag());
        });
        root.addView(trModeGroup);
        root.addView(text(getString(R.string.tr_ai), 15, true));
        trAiGroup = new RadioGroup(this);
        for (AiTarget t : AiTarget.values()) {
            if (!Store.aiEnabled(this, t)) continue;
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(t.key);
            rb.setText(t.label);
            trAiGroup.addView(rb);
        }
        trAiGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) Store.setTranslateAi(this, (String) v.getTag());
        });
        root.addView(trAiGroup);
        root.addView(text(getString(R.string.tr_lang), 15, true));
        trLangGroup = new RadioGroup(this);
        String[][] langs = {{"ar", getString(R.string.tr_lang_ar)}, {"en", getString(R.string.tr_lang_en)}};
        for (String[] l : langs) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(l[0]);
            rb.setText(l[1]);
            trLangGroup.addView(rb);
        }
        trLangGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) Store.setTranslateLang(this, (String) v.getTag());
        });
        root.addView(trLangGroup);

        if (BuildConfig.HAS_CALCULATOR) {
            root.addView(button(R.string.calc_open, v -> CalculatorActivity.open(this)));
        }

        root.addView(header(R.string.chats_title));
        keepSwitch = new Switch(this);
        keepSwitch.setText(R.string.keep_same);
        keepSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        keepSwitch.setPadding(0, dp(8), 0, dp(4));
        keepSwitch.setOnCheckedChangeListener((b, on) -> {
            Store.setKeepSameChat(this, on);
            renderChats();
        });
        root.addView(keepSwitch);
        root.addView(text(getString(R.string.chats_desc), 14, false));
        chats = vertical();
        root.addView(chats);

        // Claude: what to pick in Claude's "Send to" sheet on the first send of a day.
        root.addView(header(R.string.claude_title));
        root.addView(text(getString(R.string.claude_desc), 14, false));
        claudeGroup = new RadioGroup(this);
        int[][] modes = {{Store.CLAUDE_NEW, R.string.claude_new}, {Store.CLAUDE_PROJECT, R.string.claude_project},
                {Store.CLAUDE_ASK, R.string.claude_ask}};
        for (int[] m : modes) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(m[0]);
            rb.setText(m[1]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            rb.setPadding(0, dp(6), 0, dp(6));
            claudeGroup.addView(rb);
        }
        claudeGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v != null) Store.setClaudeMode(this, (Integer) v.getTag());
            projectName.setEnabled(Store.claudeMode(this) == Store.CLAUDE_PROJECT);
        });
        root.addView(claudeGroup);
        projectName = new EditText(this);
        projectName.setHint(R.string.claude_project_hint);
        projectName.setSingleLine(true);
        projectName.setOnFocusChangeListener((v, has) -> {
            if (!has) Store.setClaudeProject(this, projectName.getText().toString());
        });
        root.addView(projectName);
        root.addView(button(R.string.btn_save, v -> {
            Store.setClaudeProject(this, projectName.getText().toString());
            android.widget.Toast.makeText(this, R.string.t_saved, android.widget.Toast.LENGTH_SHORT).show();
        }));
        root.addView(text(getString(R.string.claude_note), 14, false));

        // What auto-send saw the last time it could not finish.
        root.addView(header(R.string.diag_title));
        root.addView(text(getString(R.string.diag_desc), 14, false));
        diag = text("", 12, false);
        diag.setTextIsSelectable(true);
        root.addView(diag);
        root.addView(button(R.string.diag_clear, v -> {
            Store.setDiagnostics(this, "");
            diag.setText(R.string.diag_empty);
        }));

        if (Build.VERSION.SDK_INT >= 33) {
            root.addView(header(R.string.language));
            root.addView(row(
                    button(R.string.lang_en, v -> setLanguage("en")),
                    button(R.string.lang_ar, v -> setLanguage("ar"))));
        }
        return sv;
    }

    private void refresh() {
        a11yStatus.setText(isAccessibilityOn() ? R.string.status_ok : R.string.status_no);
        assistStatus.setText(isAssistant() ? R.string.status_ok : R.string.status_no);
        autoSwitch.setChecked(Store.autoSend(this));
        popupSwitch.setChecked(Store.popup(this));
        handleSwitch.setChecked(Store.handleEnabled(this));
        splitSwitch.setChecked(Store.split(this));
        checkByTag(trAiGroup, Store.translateAi(this));
        checkByTag(trLangGroup, Store.translateLang(this));
        for (int i = 0; i < handleGroup.getChildCount(); i++) {
            View v = handleGroup.getChildAt(i);
            if ((Integer) v.getTag() == Store.handlePos(this)) handleGroup.check(v.getId());
        }
        keepSwitch.setChecked(Store.keepSameChat(this));
        int mode = Store.claudeMode(this);
        for (int i = 0; i < claudeGroup.getChildCount(); i++) {
            View v = claudeGroup.getChildAt(i);
            if ((Integer) v.getTag() == mode) claudeGroup.check(v.getId());
        }
        projectName.setText(Store.claudeProject(this));
        projectName.setEnabled(mode == Store.CLAUDE_PROJECT);
        String d = Store.diagnostics(this);
        diag.setText(d.isEmpty() ? getString(R.string.diag_empty) : d);
        renderChats();
    }

    private void renderChats() {
        chats.removeAllViews();
        for (AiTarget t : AiTarget.values()) {
            if (!Store.aiEnabled(this, t)) continue;
            String state;
            if (!Dispatcher.isInstalled(this, t)) {
                state = getString(R.string.chat_not_installed);
            } else if (!Store.keepSameChat(this)) {
                state = getString(R.string.chat_always_new);
            } else if (Store.sessionActive(this, t)) {
                long until = Store.sessionStart(this, t) + Store.SESSION_MS;
                String when = DateFormat.getMediumDateFormat(this).format(new Date(until)) + " "
                        + DateFormat.getTimeFormat(this).format(new Date(until));
                state = getString(R.string.chat_active, when);
            } else {
                state = getString(R.string.chat_none);
            }
            TextView info = text(t.label + "\n" + state, 15, false);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button reset = button(R.string.chat_reset, v -> {
                Store.endSession(this, t);
                renderChats();
            });
            reset.setEnabled(Store.sessionActive(this, t));
            // Pin the chat that is open in the app right now for the next 24 hours.
            Button pin = button(R.string.chat_use_open, v -> {
                Store.startSession(this, t);
                renderChats();
                android.widget.Toast.makeText(this, getString(R.string.t_pinned, t.label), android.widget.Toast.LENGTH_LONG).show();
            });
            boolean ok = Dispatcher.isInstalled(this, t) && Store.keepSameChat(this);
            pin.setEnabled(ok);
            if (!ok) reset.setEnabled(false);
            LinearLayout buttons = vertical();
            buttons.addView(reset);
            buttons.addView(pin);
            LinearLayout r = row(info, buttons);
            r.setPadding(0, dp(6), 0, dp(6));
            chats.addView(r);
        }
    }

    private boolean isAssistant() {
        RoleManager rm = getSystemService(RoleManager.class);
        return rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT);
    }

    private boolean isAccessibilityOn() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName cn = new ComponentName(this, AutoSendService.class);
        String all = enabled.toLowerCase(Locale.ROOT);
        return all.contains(cn.flattenToString().toLowerCase(Locale.ROOT))
                || all.contains(cn.flattenToShortString().toLowerCase(Locale.ROOT));
    }

    /** The system page for ScreenAsk's shortcut (gesture, floating button or volume keys). */
    private void openShortcutSettings() {
        // The page for one service needs a system permission, so open Accessibility settings,
        // highlighting ScreenAsk where the device supports it.
        Bundle args = new Bundle();
        String key = new ComponentName(this, AutoSendService.class).flattenToString();
        args.putString(":settings:fragment_args_key", key);
        Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", key)
                .putExtra(":settings:show_fragment_args", args);
        open(i);
    }

    private static void checkByTag(RadioGroup g, Object tag) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (tag.equals(v.getTag())) g.check(v.getId());
        }
    }

    private void openDefaultApps() {
        if (!open(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                && !open(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))) {
            open(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private boolean open(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private void setLanguage(String tag) {
        if (Build.VERSION.SDK_INT < 33) return;
        LocaleManager lm = getSystemService(LocaleManager.class);
        if (lm != null) lm.setApplicationLocales(new LocaleList(Locale.forLanguageTag(tag)));
    }
}
