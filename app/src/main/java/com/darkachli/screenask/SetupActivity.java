package com.darkachli.screenask;

import android.app.Activity;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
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
 * 5 where the "Ask AI" tab sits, 6 its shortcuts, shown by a moving picture, 7 translation, 8 accessibility (with the
 * prominent disclosure Google Play requires before asking for it), 9 notifications and battery (Android's own "Allow" windows) and how to use it.
 * Every choice is saved as soon as it is made, and can be changed later in the settings.
 */
public class SetupActivity extends Activity {

    private static final int STEPS = 9;
    private static final int MAX_WIDTH_DP = 640;
    private int step = 0;
    private LinearLayout content;
    private ScrollView scroll;
    private MaterialButton back, next;
    private LinearProgressIndicator progress;
    private Ui.Options aiList;
    private Ui.Status a11yStatus, notifyStatus, batteryStatus, packStatus;
    private MaterialButton notifyButton, batteryButton;
    /** The "Allow" windows of the last step come up by themselves once; after that there are buttons for them. */
    private boolean asked;
    /** True while the user is in the accessibility settings, sent there by this setup. */
    private static volatile boolean awaitingService;
    private TextInputEditText projectName;
    private Translator packTranslator;

    @Override
    protected void onCreate(Bundle state) {
        Ui.prepare(this);
        super.onCreate(state);
        if (state != null) {
            step = state.getInt("step", 0);
            asked = state.getBoolean("asked");
        } else if (!Store.setupDone(this)) {
            step = Math.max(0, Math.min(STEPS - 1, Store.setupStep(this))); // left halfway: go on from there
        }

        LinearLayout root = Ui.column(this);
        root.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 12));

        // Progress through the steps, instead of a "Step 4 of 8" label above the title.
        FrameLayout top = new FrameLayout(this);
        LinearLayout topCol = Ui.readableColumn(this, MAX_WIDTH_DP);
        progress = new LinearProgressIndicator(this);
        progress.setMax(STEPS);
        progress.setTrackCornerRadius(Ui.dp(this, 4));
        progress.setTrackThickness(Ui.dp(this, 4));
        topCol.addView(progress);
        top.addView(topCol, Ui.centred());
        root.addView(top);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        FrameLayout holder = new FrameLayout(this);
        content = Ui.readableColumn(this, MAX_WIDTH_DP);
        content.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 24));
        holder.addView(content, Ui.centred());
        scroll.addView(holder);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout bottom = new FrameLayout(this);
        LinearLayout nav = Ui.readableColumn(this, MAX_WIDTH_DP);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        back = Ui.button(this, Ui.PLAIN, getString(R.string.setup_back), v -> go(step - 1));
        next = Ui.button(this, Ui.FILLED, "", v -> onNext());
        nav.addView(back, Ui.wrap());
        nav.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        nav.addView(next, Ui.wrap());
        bottom.addView(nav, Ui.centred());
        root.addView(bottom);

        Ui.padForBars(root);
        setContentView(root);
        Ui.styleWindow(this);
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", step);
        out.putBoolean("asked", asked);
    }

    @Override
    protected void onResume() {
        super.onResume();
        awaitingService = false;
        if (a11yStatus != null) updateA11yStatus();
        if (batteryStatus != null) updatePermissions();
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

    /** The device's own Back goes one page back, like the button on the page; it leaves only from the first one. */
    @Override
    public void onBackPressed() {
        if (step > 0) go(step - 1);
        else super.onBackPressed();
    }

    private void go(int s) {
        saveProject();
        step = Math.max(0, Math.min(STEPS - 1, s));
        Store.setSetupStep(this, step);
        show();
    }

    private void show() {
        content.removeAllViews();
        aiList = null;
        a11yStatus = notifyStatus = batteryStatus = packStatus = null;
        notifyButton = batteryButton = null;
        projectName = null;
        progress.setProgressCompat(step + 1, true);
        progress.setContentDescription(getString(R.string.setup_step, step + 1, STEPS));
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
                showGuide();
                break;
            case 6:
                showTranslation();
                break;
            case 7:
                showAccessibility();
                break;
            default:
                showDone();
                break;
        }
        scroll.scrollTo(0, 0);
    }

    private void add(View v) {
        content.addView(v);
    }

    // Step 1: welcome and language
    private void showWelcome() {
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
        llp.bottomMargin = Ui.dp(this, 16);
        content.addView(logo, llp);
        add(Ui.headline(this, getString(R.string.setup_welcome_title)));
        add(Ui.body(this, getString(R.string.setup_welcome_body)));
        if (Build.VERSION.SDK_INT >= 33) {
            add(Ui.section(this, getString(R.string.language)));
            MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            String current = getResources().getConfiguration().getLocales().get(0).getLanguage();
            MaterialButton en = Ui.button(this, Ui.OUTLINED, getString(R.string.lang_en), null);
            MaterialButton ar = Ui.button(this, Ui.OUTLINED, getString(R.string.lang_ar), null);
            en.setId(View.generateViewId());
            ar.setId(View.generateViewId());
            group.addView(en);
            group.addView(ar);
            group.check(current.equals("ar") ? ar.getId() : en.getId());
            group.addOnButtonCheckedListener((g, id, checked) -> {
                if (!checked) return;
                LocaleManager lm = getSystemService(LocaleManager.class);
                if (lm != null) lm.setApplicationLocales(new LocaleList(Locale.forLanguageTag(id == ar.getId() ? "ar" : "en")));
            });
            add(group);
        }
    }

    // Step 2: which AI apps
    private void showAis() {
        add(Ui.headline(this, getString(R.string.setup_ai_title)));
        add(Ui.body(this, getString(R.string.setup_ai_body)));
        aiList = new Ui.Options(this, true);
        for (AiTarget t : AiTarget.values()) {
            boolean installed = Dispatcher.isInstalled(this, t);
            aiList.add(t.ordinal(), t.label, installed ? null : getString(R.string.chat_not_installed),
                    Ui.appIcon(this, t), installed);
            aiList.check(t.ordinal(), installed && Store.aiEnabled(this, t));
        }
        add(aiList);
        if (BuildConfig.HAS_CALCULATOR) {
            // The calculator is optional too: on by default on a tablet, off on a phone.
            Ui.switchRow(content, getString(R.string.calc_on), getString(R.string.calc_on_desc),
                    (b, on) -> Store.setCalculator(this, on)).setChecked(Store.calculator(this));
        }
    }

    // Step 3: how the AI opens
    private void showMode() {
        add(Ui.headline(this, getString(R.string.setup_mode_title)));
        add(Ui.body(this, getString(R.string.setup_mode_body)));
        View side = sidePicker(this);
        side.setVisibility(Dispatcher.sideChoice(this) ? View.VISIBLE : View.GONE);
        add(new Ui.Options(this, false)
                .add(1, getString(R.string.setup_mode_popup), getString(R.string.setup_mode_popup_desc))
                .add(0, getString(R.string.setup_mode_full), getString(R.string.setup_mode_full_desc))
                .add(2, getString(R.string.setup_mode_split), getString(R.string.setup_mode_split_desc))
                .value(Store.openMode(this))
                .onPick(m -> {
                    Store.setOpenMode(this, m);
                    side.setVisibility(Dispatcher.sideChoice(this) ? View.VISIBLE : View.GONE);
                }));
        add(side);
    }

    /** Which half the AI app takes in split screen. Shown only while split screen is chosen. */
    static View sidePicker(Activity a) {
        LinearLayout box = Ui.column(a);
        box.setPadding(0, Ui.dp(a, 16), 0, 0);
        box.addView(Ui.text(a, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
                a.getString(R.string.split_side), Ui.onSurface(a)));
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(a);
        group.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // "Left" is on the left in Arabic too
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        MaterialButton left = Ui.button(a, Ui.OUTLINED, a.getString(R.string.split_left), null);
        MaterialButton right = Ui.button(a, Ui.OUTLINED, a.getString(R.string.split_right), null);
        left.setId(View.generateViewId());
        right.setId(View.generateViewId());
        group.addView(left);
        group.addView(right);
        group.check(Store.aiOnRight(a) ? right.getId() : left.getId());
        group.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) Store.setAiOnRight(a, id == right.getId());
        });
        box.addView(group, Ui.wrap()); // under its title, on the right in Arabic
        return box;
    }

    // Step 4: sending — auto-send, same chat, and Claude's "Send to" choice
    private void showSending() {
        add(Ui.headline(this, getString(R.string.setup_send_title)));
        add(Ui.section(this, getString(R.string.setup_send_auto)));
        add(new Ui.Options(this, false)
                .add(1, getString(R.string.setup_send_auto_on), getString(R.string.setup_send_auto_on_desc))
                .add(0, getString(R.string.setup_send_auto_off), getString(R.string.setup_send_auto_off_desc))
                .value(Store.autoSend(this) ? 1 : 0)
                .onPick(v -> Store.setAutoSend(this, v == 1)));

        add(Ui.section(this, getString(R.string.setup_send_chat)));
        add(new Ui.Options(this, false)
                .add(1, getString(R.string.setup_send_same), getString(R.string.setup_send_same_desc))
                .add(0, getString(R.string.setup_send_new), getString(R.string.setup_send_new_desc))
                .value(Store.keepSameChat(this) ? 1 : 0)
                .onPick(v -> Store.setKeepSameChat(this, v == 1)));

        if (Store.aiEnabled(this, AiTarget.CLAUDE) && Dispatcher.isInstalled(this, AiTarget.CLAUDE)) {
            add(Ui.section(this, getString(R.string.claude_title)));
            add(Ui.note(this, getString(R.string.setup_send_claude)));
            final TextInputLayout field = projectField(this);
            projectName = (TextInputEditText) field.getEditText();
            field.setEnabled(Store.claudeMode(this) == Store.CLAUDE_PROJECT);
            add(new Ui.Options(this, false)
                    .add(Store.CLAUDE_NEW, getString(R.string.claude_new), null)
                    .add(Store.CLAUDE_PROJECT, getString(R.string.claude_project), null)
                    .add(Store.CLAUDE_ASK, getString(R.string.claude_ask), null)
                    .value(Store.claudeMode(this))
                    .onPick(m -> {
                        Store.setClaudeMode(this, m);
                        field.setEnabled(m == Store.CLAUDE_PROJECT);
                    }));
            add(field);
        }
    }

    /** The outlined text field for the name of the Claude project. */
    static TextInputLayout projectField(Context c) {
        TextInputLayout til = new TextInputLayout(c, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        til.setHint(c.getString(R.string.claude_project_hint));
        TextInputEditText et = new TextInputEditText(til.getContext());
        et.setSingleLine(true);
        et.setText(Store.claudeProject(c));
        til.addView(et);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 4);
        til.setLayoutParams(lp);
        return til;
    }

    private void saveProject() {
        if (projectName != null && projectName.getText() != null) {
            Store.setClaudeProject(this, projectName.getText().toString().trim());
        }
    }

    // Step 5: where the "Ask AI" tab sits
    private void showHandle() {
        add(Ui.headline(this, getString(R.string.setup_handle_title)));
        add(Ui.body(this, getString(R.string.setup_handle_body)));
        final HandlePreview preview = new HandlePreview(this, Store.handlePos(this));
        add(new Ui.Options(this, false)
                .add(QuickHandle.POS_LEFT, getString(R.string.handle_left), null)
                .add(QuickHandle.POS_RIGHT, getString(R.string.handle_right), null)
                .add(QuickHandle.POS_BOTTOM, getString(R.string.handle_bottom), null)
                .value(Store.handlePos(this))
                .onPick(p -> {
                    Store.setHandlePos(this, p);
                    AutoSendService.refreshHandle();
                    preview.setPos(p);
                }));
        // Drawn with this device's own shape: a wide tablet, or a tall phone.
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float ratio = Math.max(dm.widthPixels, 1) / (float) Math.max(dm.heightPixels, 1);
        int pw = ratio >= 1 ? 280 : Math.round(Math.max(96, 190 * ratio));
        int ph = ratio >= 1 ? Math.round(Math.max(150, 280 / ratio)) : 190;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, pw), Ui.dp(this, ph));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(this, 16);
        content.addView(preview, lp);
        add(Ui.note(this, getString(R.string.handle_tips)));
    }

    /** A small drawing of the device with the "Ask AI" tab where it will sit. */
    static final class HandlePreview extends View {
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
            frame.setColor(Ui.color(c, com.google.android.material.R.attr.colorOutline));
            screen.setColor(Ui.color(c, com.google.android.material.R.attr.colorSurfaceContainerHighest));
            tab.setColor(0xF2202124);
            ink.setColor(Color.WHITE);
            ink.setTextSize(7 * d);
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            ink.setTextAlign(Paint.Align.CENTER);
            setContentDescription(c.getString(R.string.setup_handle_title));
        }

        void setPos(int p) {
            pos = p;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), b = 7 * d;
            c.drawRoundRect(new RectF(0, 0, w, h), 18 * d, 18 * d, frame);
            RectF s = new RectF(b, b, w - b, h - b);
            c.drawRoundRect(s, 11 * d, 11 * d, screen);
            float len = 52 * d, dep = 17 * d, st = 2 * d;
            int[] cols = {AiTarget.CLAUDE.color, AiTarget.GEMINI.color, AiTarget.CHATGPT.color};
            RectF t;
            if (pos == QuickHandle.POS_BOTTOM) {
                t = new RectF(s.centerX() - len / 2, s.bottom - dep - 6 * d, s.centerX() + len / 2, s.bottom - 6 * d);
                c.drawRoundRect(t, 6 * d, 6 * d, tab);
                stripe.setShader(new LinearGradient(t.left, 0, t.right, 0, cols, null, Shader.TileMode.CLAMP));
                c.drawRect(t.left + 6 * d, t.top, t.right - 6 * d, t.top + st, stripe);
                c.drawText("Ask AI", t.centerX(), t.centerY() + 3 * d, ink);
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
                c.drawText("Ask AI", t.centerX(), t.centerY() + 3 * d, ink);
                c.restore();
            }
        }
    }

    // Step 6: the tab's shortcuts, on a small moving device
    private void showGuide() {
        add(Ui.headline(this, getString(R.string.guide_title)));
        add(new GuideView(this));
    }

    // Step 7: translation
    private void showTranslation() {
        add(Ui.headline(this, getString(R.string.setup_tr_title)));
        add(Ui.section(this, getString(R.string.tr_mode)));
        add(new Ui.Options(this, false)
                .add(0, getString(R.string.setup_tr_device), getString(R.string.setup_tr_device_desc))
                .add(1, getString(R.string.setup_tr_ai), getString(R.string.setup_tr_ai_desc))
                .value(Store.translateMode(this).equals("ai") ? 1 : 0)
                .onPick(m -> Store.setTranslateMode(this, m == 1 ? "ai" : "device")));

        add(Ui.section(this, getString(R.string.tr_lang)));
        pickTargetRow(this, content, () -> {
            if (packStatus != null) packStatus.setVisibility(View.GONE);
        });

        add(Ui.section(this, getString(R.string.setup_tr_pack)));
        add(Ui.note(this, getString(R.string.setup_tr_pack_desc)));
        add(Ui.button(this, Ui.TONAL, getString(R.string.setup_tr_pack_btn), v -> downloadPack()));
        packStatus = new Ui.Status(this);
        packStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 8);
        content.addView(packStatus, slp);
    }

    /** The "Translate into" row: shows the language, and opens the list of languages. */
    static void pickTargetRow(Activity a, LinearLayout parent, Runnable changed) {
        final List<String> codes = TranslateActivity.sortedLanguages(false);
        final android.widget.TextView[] row = new android.widget.TextView[1];
        row[0] = Ui.pickerRow(parent, a.getString(R.string.tl_to),
                TranslateActivity.langName(Store.translateTarget(a)), v -> {
                    String[] names = new String[codes.size()];
                    int checked = 0;
                    for (int k = 0; k < codes.size(); k++) {
                        names[k] = TranslateActivity.langName(codes.get(k));
                        if (codes.get(k).equals(Store.translateTarget(a))) checked = k;
                    }
                    new MaterialAlertDialogBuilder(a)
                            .setTitle(R.string.tl_to)
                            .setSingleChoiceItems(names, checked, (dlg, which) -> {
                                dlg.dismiss();
                                String code = codes.get(which);
                                Store.setTranslateTarget(a, code);
                                // The AI method only knows Arabic and English.
                                if (code.equals("ar") || code.equals("en")) Store.setTranslateLang(a, code);
                                row[0].setText(TranslateActivity.langName(code));
                                if (changed != null) changed.run();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                })[1];
    }

    /** Downloads the English ↔ chosen language pack now, so the first translation is instant and works offline. */
    private void downloadPack() {
        String target = TranslateLanguage.fromLanguageTag(Store.translateTarget(this));
        if (target == null) target = TranslateLanguage.ARABIC;
        final Ui.Status st = packStatus;
        if (target.equals(TranslateLanguage.ENGLISH)) {
            st.set(true, getString(R.string.setup_tr_pack_ready));
            return;
        }
        if (packTranslator != null) packTranslator.close();
        final Translator tr = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(target)
                .build());
        packTranslator = tr;
        st.neutral(getString(R.string.setup_tr_pack_busy));
        if (TranslateActivity.offline(this)) TranslateActivity.ifMissing(target, () -> { // it waits for a connection without a word
            if (tr == packTranslator) st.set(false, getString(R.string.tl_no_pack));
        });
        tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(x -> {
                    if (tr == packTranslator) st.set(true, getString(R.string.setup_tr_pack_ready));
                })
                .addOnFailureListener(e -> {
                    if (tr == packTranslator) st.set(false, getString(R.string.tl_no_pack)); // not for one given up for another
                });
    }

    // Step 7: accessibility, with the prominent disclosure and consent
    private void showAccessibility() {
        add(Ui.headline(this, getString(R.string.setup_a11y_title)));
        add(Ui.body(this, getString(R.string.setup_a11y_disclosure)));
        a11yStatus = new Ui.Status(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = Ui.dp(this, 12);
        content.addView(a11yStatus, slp);
        add(Ui.button(this, Ui.FILLED, getString(R.string.setup_a11y_agree),
                v -> {
                    awaitingService = true;
                    open(accessibilitySettings(this));
                }));
        add(Ui.section(this, getString(R.string.setup_a11y_greyed)));
        add(Ui.note(this, getString(R.string.setup_a11y_restricted)));
        add(Ui.button(this, Ui.OUTLINED, getString(R.string.btn_app_info), v -> openAppInfo()));
        updateA11yStatus();
    }

    /**
     * The accessibility settings, pointing at ScreenAsk where the device supports it. Android keeps the page of
     * a single service, and turning a service on, for the user and the system: no app may ask with a window.
     */
    static Intent accessibilitySettings(Context c) {
        String key = new ComponentName(c, AutoSendService.class).flattenToString();
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", key);
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", key)
                .putExtra(":settings:show_fragment_args", args);
    }

    /** Called when the accessibility service starts: brings the user straight back from the settings. */
    static void serviceStarted(Context c) {
        if (!awaitingService) return;
        awaitingService = false;
        c.startActivity(new Intent(c, SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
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
        boolean on = isAccessibilityOn(this);
        a11yStatus.set(on, getString(on ? R.string.setup_a11y_on : R.string.setup_a11y_off));
    }

    static boolean isAccessibilityOn(Context c) {
        String enabled = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName cn = new ComponentName(c, AutoSendService.class);
        String all = enabled.toLowerCase(Locale.ROOT);
        return all.contains(cn.flattenToString().toLowerCase(Locale.ROOT))
                || all.contains(cn.flattenToShortString().toLowerCase(Locale.ROOT));
    }

    // Step 9: notifications, battery, and how to use it
    private void showDone() {
        add(Ui.headline(this, getString(R.string.setup_done_title)));
        int where = Store.handlePos(this) == QuickHandle.POS_LEFT ? R.string.setup_done_left
                : Store.handlePos(this) == QuickHandle.POS_RIGHT ? R.string.setup_done_right : R.string.setup_done_bottom;
        add(Ui.body(this, getString(R.string.setup_done_body, getString(where))));
        Ui.howRow(content, R.drawable.ic_send, getString(R.string.setup_how_send_t), getString(R.string.setup_how_send_d));
        Ui.howRow(content, R.drawable.ic_translate, getString(R.string.setup_how_tr_t),
                getString(Store.calculator(this) ? R.string.setup_how_tr_d_calc : R.string.setup_how_tr_d));
        Ui.howRow(content, R.drawable.ic_touch_app, getString(R.string.setup_how_tap_t), getString(R.string.setup_how_tap_d));
        Ui.howRow(content, R.drawable.ic_open_with, getString(R.string.guide_move_t), getString(R.string.guide_move_d));
        add(Ui.note(this, getString(R.string.setup_done_later)));

        batteryStatus = new Ui.Status(this);
        batteryButton = Ui.button(this, Ui.TONAL, getString(R.string.setup_allow), v -> askBattery());
        permission(R.string.setup_battery_title, R.string.setup_battery_body, batteryStatus, batteryButton);
        if (Build.VERSION.SDK_INT >= 33) {
            notifyStatus = new Ui.Status(this);
            notifyButton = Ui.button(this, Ui.TONAL, getString(R.string.setup_allow), v -> askNotifications());
            permission(R.string.setup_notify_title, R.string.setup_notify_body, notifyStatus, notifyButton);
        }
        updatePermissions();

        if (asked) return;
        asked = true;
        if (UpdateCheck.canNotify(this)) askBattery();
        else askNotifications(); // the battery window follows the answer
    }

    /** One permission: what it is for, whether it is allowed, and the button that asks for it. */
    private void permission(int title, int body, Ui.Status status, MaterialButton button) {
        add(Ui.section(this, getString(title)));
        add(Ui.note(this, getString(body)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 4);
        slp.bottomMargin = Ui.dp(this, 12);
        content.addView(status, slp);
        add(button);
    }

    private boolean batteryFree() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void updatePermissions() {
        boolean free = batteryFree();
        batteryStatus.set(free, getString(free ? R.string.setup_battery_ok : R.string.setup_battery_no));
        batteryButton.setVisibility(free ? View.GONE : View.VISIBLE);
        if (notifyStatus == null) return;
        boolean notify = UpdateCheck.canNotify(this);
        notifyStatus.set(notify, getString(notify ? R.string.setup_notify_ok : R.string.setup_notify_no));
        notifyButton.setVisibility(notify ? View.GONE : View.VISIBLE);
    }

    /** Android's own window: "Let app always run in background?" */
    private void askBattery() {
        if (batteryFree()) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (RuntimeException e) {
            openAppInfo(); // a device without that window
        }
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33) return;
        String p = android.Manifest.permission.POST_NOTIFICATIONS;
        if (Store.askedNotifications(this) && !shouldShowRequestPermissionRationale(p)) {
            // Refused for good: Android no longer shows its window, only the settings can allow it.
            open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        requestPermissions(new String[]{p}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (results.length == 0) return; // interrupted, not answered
        boolean first = !Store.askedNotifications(this);
        Store.setAskedNotifications(this);
        if (batteryStatus == null) return;
        updatePermissions();
        if (first) askBattery();
    }

    private void onNext() {
        if (step == 1 && aiList != null) {
            List<AiTarget> chosen = new ArrayList<>();
            boolean any = false; // without any of the apps there is still the translation, and they can be installed later
            for (AiTarget t : AiTarget.values()) {
                any |= Dispatcher.isInstalled(this, t);
                if (aiList.isChecked(t.ordinal())) chosen.add(t);
            }
            if (any && chosen.isEmpty()) {
                Toast.makeText(this, R.string.setup_ai_none, Toast.LENGTH_LONG).show();
                return;
            }
            if (any) Store.setEnabledAis(this, chosen);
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
