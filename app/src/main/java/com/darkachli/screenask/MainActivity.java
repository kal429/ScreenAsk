package com.darkachli.screenask;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Date;
import java.util.Locale;

/** Settings: the "Ask AI" tab, sending, daily chats, Claude, translation, and the app's language. */
public class MainActivity extends Activity {

    private static final int MAX_WIDTH_DP = 720;

    private Ui.Status a11yStatus;
    private MaterialSwitch handleSwitch, autoSwitch, keepSwitch, calcSwitch;
    private Ui.Options handleList, modeList, trModeList, trAiList, claudeList, aiList;
    private LinearLayout claudeBox, trAiHolder, diagBox;
    private TextInputLayout projectField;
    private TextView diag;
    private LinearLayout chats;
    private MaterialButton update;
    private View splitSide;
    private GuideView guide;
    private boolean refreshing;

    @Override
    protected void onCreate(Bundle state) {
        Ui.prepare(this);
        super.onCreate(state);
        if (!Store.setupDone(this)) {
            startActivity(new Intent(this, SetupActivity.class));
            finish();
            return;
        }
        setContentView(buildUi());
        Ui.styleWindow(this);
        UpdateCheck.schedule(this);
        // Only used to say that a new version is out.
        if (Build.VERSION.SDK_INT >= 33 && !UpdateCheck.canNotify(this) && !Store.askedNotifications(this)) {
            Store.setAskedNotifications(this);
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (a11yStatus != null) refresh();
        Store.watch(this, tabWatch);
        if (oldButton != null) oldButton.setVisibility(hasOldButton(this) ? View.VISIBLE : View.GONE);
    }

    private View oldButton;

    /**
     * Earlier versions came with Android's floating accessibility button. Android keeps it after the update, where a
     * tap on it switches the service off, and only the user can remove it.
     */
    static boolean hasOldButton(android.content.Context c) {
        for (String key : new String[]{"accessibility_button_targets", "accessibility_shortcut_target_service",
                "accessibility_gesture_targets"}) {
            try {
                String on = Settings.Secure.getString(c.getContentResolver(), key);
                if (on != null && on.contains(c.getPackageName() + "/")) return true;
            } catch (RuntimeException ignored) { // not readable on this device
            }
        }
        return false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        Store.unwatch(this, tabWatch);
        saveProject();
    }

    /** The tab can be taken off the screen while this page is open: the switch follows. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener tabWatch = (p, key) -> {
        if (handleSwitch == null || handleSwitch.isChecked() == Store.handleEnabled(this)) return;
        refreshing = true;
        handleSwitch.setChecked(Store.handleEnabled(this));
        refreshing = false;
    };

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private View buildUi() {
        LinearLayout root = Ui.column(this);

        ScrollView sv = new ScrollView(this);
        FrameLayout holder = new FrameLayout(this);
        LinearLayout c = Ui.readableColumn(this, MAX_WIDTH_DP);
        c.setPadding(dp(20), dp(20), dp(20), dp(40));
        TextView title = Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_HeadlineLarge,
                getString(R.string.app_name), Ui.onSurface(this));
        title.setAccessibilityHeading(true);
        title.setPadding(0, dp(8), 0, dp(8));
        c.addView(title);
        holder.addView(c, Ui.centred());
        sv.addView(holder);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Ui.padForBars(root);

        // The one thing everything depends on: the accessibility service.
        a11yStatus = new Ui.Status(this);
        c.addView(a11yStatus, fullWidth(8));
        LinearLayout a11yButtons = new LinearLayout(this);
        a11yButtons.addView(Ui.button(this, Ui.TONAL, getString(R.string.btn_open_a11y),
                v -> open(SetupActivity.accessibilitySettings(this))), Ui.wrap());
        a11yButtons.addView(Ui.button(this, Ui.PLAIN, getString(R.string.btn_app_info), v -> open(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)))), Ui.wrap());
        c.addView(a11yButtons);
        oldButton = Ui.note(this, getString(R.string.old_button));
        c.addView(oldButton, fullWidth(8));

        // How to use
        c.addView(Ui.section(this, getString(R.string.how_title)));
        guide = new GuideView(this);
        c.addView(guide);

        // The "Ask AI" tab
        c.addView(Ui.section(this, getString(R.string.handle_title)));
        handleSwitch = Ui.switchRow(c, getString(R.string.handle_on), null, (b, on) -> {
            if (refreshing) return;
            Store.setHandleEnabled(this, on);
            AutoSendService.refreshHandle();
        });
        handleList = new Ui.Options(this, false)
                .add(QuickHandle.POS_LEFT, getString(R.string.handle_left), null)
                .add(QuickHandle.POS_RIGHT, getString(R.string.handle_right), null)
                .add(QuickHandle.POS_BOTTOM, getString(R.string.handle_bottom), null)
                .onPick(p -> {
                    Store.setHandlePos(this, p);
                    AutoSendService.refreshHandle();
                    guide.refresh();
                });
        c.addView(handleList, topGap(8));
        c.addView(Ui.note(this, getString(R.string.handle_tips)), topGap(8));

        // Which AI apps to offer: chosen in setup, changeable here.
        c.addView(Ui.section(this, getString(R.string.ai_apps_title)));
        c.addView(Ui.note(this, getString(R.string.ai_apps_desc)));
        aiList = new Ui.Options(this, true);
        for (AiTarget t : AiTarget.values()) {
            boolean installed = Dispatcher.isInstalled(this, t);
            aiList.add(t.ordinal(), t.label, installed ? null : getString(R.string.chat_not_installed),
                    Ui.appIcon(this, t), installed);
        }
        aiList.onPick(i -> {
            java.util.List<AiTarget> chosen = new java.util.ArrayList<>();
            for (AiTarget t : AiTarget.values()) if (aiList.isChecked(t.ordinal())) chosen.add(t);
            if (chosen.isEmpty()) {
                aiList.check(i, true); // keep at least one
                Toast.makeText(this, R.string.setup_ai_none, Toast.LENGTH_SHORT).show();
                return;
            }
            Store.setEnabledAis(this, chosen);
            aisChanged();
        });
        c.addView(aiList, topGap(4));

        // The calculator: optional, like the AI apps.
        if (BuildConfig.HAS_CALCULATOR) {
            c.addView(Ui.section(this, getString(R.string.s_calc)));
            View calcOpen = Ui.button(this, Ui.OUTLINED, getString(R.string.calc_open), v -> CalculatorActivity.open(this));
            calcSwitch = Ui.switchRow(c, getString(R.string.calc_on), getString(R.string.calc_on_desc), (b, on) -> {
                if (refreshing) return;
                Store.setCalculator(this, on);
                calcOpen.setVisibility(on ? View.VISIBLE : View.GONE);
            });
            calcSwitch.setChecked(Store.calculator(this));
            calcOpen.setVisibility(Store.calculator(this) ? View.VISIBLE : View.GONE);
            c.addView(calcOpen, topGap(8));
        }

        // Sending
        c.addView(Ui.section(this, getString(R.string.setup_send_title)));
        autoSwitch = Ui.switchRow(c, getString(R.string.setup_send_auto_on), getString(R.string.setup_send_auto_on_desc),
                (b, on) -> {
                    if (!refreshing) Store.setAutoSend(this, on);
                });
        c.addView(Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
                getString(R.string.setup_mode_title), Ui.onSurface(this)), topGap(16));
        modeList = new Ui.Options(this, false)
                .add(1, getString(R.string.setup_mode_popup), getString(R.string.setup_mode_popup_desc))
                .add(0, getString(R.string.setup_mode_full), getString(R.string.setup_mode_full_desc))
                .add(2, getString(R.string.setup_mode_split), getString(R.string.setup_mode_split_desc))
                .onPick(m -> {
                    Store.setOpenMode(this, m);
                    splitSide.setVisibility(Dispatcher.sideChoice(this) ? View.VISIBLE : View.GONE);
                });
        c.addView(modeList, topGap(12));
        splitSide = SetupActivity.sidePicker(this);
        c.addView(splitSide);

        // Daily chats
        c.addView(Ui.section(this, getString(R.string.chats_title)));
        keepSwitch = Ui.switchRow(c, getString(R.string.setup_send_same), getString(R.string.setup_send_same_desc),
                (b, on) -> {
                    if (refreshing) return;
                    Store.setKeepSameChat(this, on);
                    renderChats();
                });
        chats = Ui.column(this);
        c.addView(chats, topGap(8));

        // Claude (shown while Claude is one of the chosen apps)
        claudeBox = Ui.column(this);
        claudeBox.addView(Ui.section(this, getString(R.string.claude_title)));
        claudeBox.addView(Ui.note(this, getString(R.string.claude_desc)));
        projectField = SetupActivity.projectField(this);
        claudeList = new Ui.Options(this, false)
                .add(Store.CLAUDE_NEW, getString(R.string.claude_new), null)
                .add(Store.CLAUDE_PROJECT, getString(R.string.claude_project), null)
                .add(Store.CLAUDE_ASK, getString(R.string.claude_ask), null)
                .onPick(m -> {
                    Store.setClaudeMode(this, m);
                    projectField.setEnabled(m == Store.CLAUDE_PROJECT);
                });
        claudeBox.addView(claudeList, topGap(4));
        claudeBox.addView(projectField);
        claudeBox.addView(Ui.button(this, Ui.TONAL, getString(R.string.btn_save), v -> {
            saveProject();
            Toast.makeText(this, R.string.t_saved, Toast.LENGTH_SHORT).show();
        }), topGap(8));
        claudeBox.addView(Ui.note(this, getString(R.string.claude_note)), topGap(8));
        c.addView(claudeBox);

        // Translation
        c.addView(Ui.section(this, getString(R.string.tr_title)));
        trModeList = new Ui.Options(this, false)
                .add(0, getString(R.string.setup_tr_device), getString(R.string.setup_tr_device_desc))
                .add(1, getString(R.string.setup_tr_ai), getString(R.string.setup_tr_ai_desc))
                .onPick(m -> Store.setTranslateMode(this, m == 1 ? "ai" : "device"));
        c.addView(trModeList);
        LinearLayout langHolder = Ui.column(this);
        SetupActivity.pickTargetRow(this, langHolder, null);
        c.addView(langHolder, topGap(8));
        c.addView(Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
                getString(R.string.tr_ai), Ui.onSurface(this)), topGap(16));
        trAiHolder = Ui.column(this);
        c.addView(trAiHolder, topGap(12));

        // The other way to open ScreenAsk: the Quick Settings tile
        c.addView(Ui.section(this, getString(R.string.other_ways_title)));
        c.addView(Ui.note(this, getString(R.string.step_shortcut)));

        // The app's language
        if (Build.VERSION.SDK_INT >= 33) {
            c.addView(Ui.section(this, getString(R.string.language)));
            MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            MaterialButton en = Ui.button(this, Ui.OUTLINED, getString(R.string.lang_en), null);
            MaterialButton ar = Ui.button(this, Ui.OUTLINED, getString(R.string.lang_ar), null);
            en.setId(View.generateViewId());
            ar.setId(View.generateViewId());
            group.addView(en);
            group.addView(ar);
            String current = getResources().getConfiguration().getLocales().get(0).getLanguage();
            group.check(current.equals("ar") ? ar.getId() : en.getId());
            group.addOnButtonCheckedListener((g, id, checked) -> {
                if (checked) setLanguage(id == ar.getId() ? "ar" : "en");
            });
            c.addView(group);
        }

        c.addView(Ui.section(this, getString(R.string.about_title)));
        c.addView(Ui.note(this, getString(R.string.about_desc)));
        TextView version = Ui.note(this, getString(R.string.about_version, BuildConfig.VERSION_NAME));
        // A hidden tool for fixing auto-send: long-press the version to show what auto-send last saw.
        version.setOnLongClickListener(v -> {
            diagBox.setVisibility(diagBox.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            return true;
        });
        c.addView(version);
        update = Ui.button(this, Ui.FILLED, "", v -> open(UpdateCheck.download(this)));
        c.addView(update);
        c.addView(Ui.button(this, Ui.OUTLINED, getString(R.string.setup_again),
                v -> startActivity(new Intent(this, SetupActivity.class))));

        // What auto-send saw the last time it could not finish (hidden until the version is long-pressed).
        diagBox = Ui.column(this);
        diagBox.setVisibility(View.GONE);
        diagBox.addView(Ui.section(this, getString(R.string.diag_title)));
        diagBox.addView(Ui.note(this, getString(R.string.diag_desc)));
        diag = Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall, "", Ui.onSurfaceVariant(this));
        diag.setTextIsSelectable(true);
        diagBox.addView(diag, topGap(4));
        diagBox.addView(Ui.button(this, Ui.PLAIN, getString(R.string.diag_clear), v -> {
            Store.setDiagnostics(this, "");
            diag.setText(R.string.diag_empty);
        }));
        c.addView(diagBox);
        return root;
    }

    private LinearLayout.LayoutParams fullWidth(int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private LinearLayout.LayoutParams topGap(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private void saveProject() {
        if (projectField != null && projectField.getEditText() != null) {
            Store.setClaudeProject(this, projectField.getEditText().getText().toString().trim());
        }
    }

    private void refresh() {
        refreshing = true;
        boolean on = SetupActivity.isAccessibilityOn(this);
        a11yStatus.set(on, getString(on ? R.string.setup_a11y_on : R.string.setup_a11y_off));
        update.setVisibility(UpdateCheck.available(this) ? View.VISIBLE : View.GONE);
        update.setText(getString(R.string.update_download, "1.0." + Store.updateCode(this)));
        handleSwitch.setChecked(Store.handleEnabled(this));
        handleList.value(Store.handlePos(this));
        autoSwitch.setChecked(Store.autoSend(this));
        modeList.value(Store.openMode(this));
        splitSide.setVisibility(Dispatcher.sideChoice(this) ? View.VISIBLE : View.GONE);
        keepSwitch.setChecked(Store.keepSameChat(this));
        trModeList.value(Store.translateMode(this).equals("ai") ? 1 : 0);
        for (AiTarget t : AiTarget.values()) {
            aiList.check(t.ordinal(), Dispatcher.isInstalled(this, t) && Store.aiEnabled(this, t));
        }
        int mode = Store.claudeMode(this);
        claudeList.value(mode);
        projectField.setEnabled(mode == Store.CLAUDE_PROJECT);
        ((TextInputEditText) projectField.getEditText()).setText(Store.claudeProject(this));
        aisChanged();
        String d = Store.diagnostics(this);
        diag.setText(d.isEmpty() ? getString(R.string.diag_empty) : d);
        refreshing = false;
    }

    /** After the chosen AI apps change: the Claude section, the translation AI list and the chat cards follow. */
    private void aisChanged() {
        guide.refresh();
        claudeBox.setVisibility(Store.aiEnabled(this, AiTarget.CLAUDE) ? View.VISIBLE : View.GONE);
        trAiHolder.removeAllViews();
        trAiList = new Ui.Options(this, false).onPick(i -> Store.setTranslateAi(this, AiTarget.values()[i].key));
        for (AiTarget t : Store.activeAis(this)) trAiList.add(t.ordinal(), t.label, null, Ui.appIcon(this, t), true);
        trAiList.value(AiTarget.fromKey(Store.translateAi(this)).ordinal());
        trAiHolder.addView(trAiList);
        renderChats();
    }

    /** One card per AI app: its icon, the state of its daily chat, and the two chat actions. */
    private void renderChats() {
        chats.removeAllViews();
        for (AiTarget t : AiTarget.values()) {
            if (!Store.aiEnabled(this, t)) continue;
            String state;
            boolean installed = Dispatcher.isInstalled(this, t);
            if (!installed) {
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

            MaterialCardView card = new MaterialCardView(this, null,
                    com.google.android.material.R.attr.materialCardViewOutlinedStyle);
            card.setRadius(dp(16));
            card.setCardElevation(0);
            card.setStrokeColor(Ui.color(this, com.google.android.material.R.attr.colorOutlineVariant));
            LinearLayout col = Ui.column(this);
            col.setPaddingRelative(dp(16), dp(14), dp(8), dp(6));

            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            Drawable icon = Ui.appIcon(this, t);
            if (icon != null) {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(icon);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(40), dp(40));
                ilp.setMarginEnd(dp(16));
                head.addView(iv, ilp);
            }
            LinearLayout texts = Ui.column(this);
            texts.addView(Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
                    t.label, Ui.onSurface(this)));
            texts.addView(Ui.text(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                    state, Ui.onSurfaceVariant(this)));
            head.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            col.addView(head);

            boolean ok = installed && Store.keepSameChat(this);
            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.END);
            MaterialButton reset = Ui.button(this, Ui.PLAIN, getString(R.string.chat_reset), v -> {
                Store.endSession(this, t);
                renderChats();
            });
            reset.setEnabled(ok && Store.sessionActive(this, t));
            // Pin the chat that is open in the app right now for the next 24 hours.
            MaterialButton pin = Ui.button(this, Ui.PLAIN, getString(R.string.chat_use_open), v -> {
                Store.startSession(this, t);
                renderChats();
                Toast.makeText(this, getString(R.string.t_pinned, t.label), Toast.LENGTH_LONG).show();
            });
            pin.setEnabled(ok);
            actions.addView(reset, Ui.wrap());
            actions.addView(pin, Ui.wrap());
            col.addView(actions);
            card.addView(col);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            chats.addView(card, lp);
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
