package com.darkachli.screenask;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Setup steps, destinations and settings. */
public class MainActivity extends Activity {

    private static final Pattern URL = Pattern.compile("https?://\\S+");

    private TextView assistStatus;
    private TextView a11yStatus;
    private Switch autoSwitch;
    private LinearLayout destList;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(buildUi());
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    // ---------- UI building ----------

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

        root.addView(header(R.string.how_title));
        root.addView(text(getString(R.string.how_desc), 15, false));

        root.addView(header(R.string.setup_title));
        root.addView(text(getString(R.string.step_assistant), 15, true));
        root.addView(text(getString(R.string.step_assistant_desc), 14, false));
        assistStatus = text("", 14, true);
        root.addView(assistStatus);
        root.addView(button(R.string.btn_open_assistant, v -> openDefaultApps()));

        root.addView(text(getString(R.string.step_screenshot), 15, true));
        root.addView(text(getString(R.string.step_cts), 15, true));

        root.addView(text(getString(R.string.step_a11y), 15, true));
        root.addView(text(getString(R.string.step_a11y_desc), 14, false));
        a11yStatus = text("", 14, true);
        root.addView(a11yStatus);
        root.addView(row(
                button(R.string.btn_open_a11y, v -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),
                button(R.string.btn_app_info, v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))));

        autoSwitch = new Switch(this);
        autoSwitch.setText(R.string.auto_send);
        autoSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        autoSwitch.setPadding(0, dp(12), 0, dp(4));
        autoSwitch.setOnCheckedChangeListener((b, on) -> Store.setAutoSend(this, on));
        root.addView(autoSwitch);
        root.addView(text(getString(R.string.auto_send_hint), 14, false));

        root.addView(header(R.string.dest_title));
        root.addView(text(getString(R.string.dest_desc), 14, false));
        destList = vertical();
        root.addView(destList);
        root.addView(button(R.string.add_dest, v -> editDialog(null, null)));

        if (Build.VERSION.SDK_INT >= 33) {
            root.addView(header(R.string.language));
            root.addView(row(
                    button(R.string.lang_en, v -> setLanguage("en")),
                    button(R.string.lang_ar, v -> setLanguage("ar"))));
        }
        return sv;
    }

    private void refresh() {
        assistStatus.setText(isAssistant() ? R.string.status_ok : R.string.status_no);
        boolean a11y = isAccessibilityOn();
        a11yStatus.setText(a11y ? R.string.status_ok : R.string.status_no);
        autoSwitch.setChecked(Store.autoSend(this));
        renderDestinations();
    }

    private void renderDestinations() {
        destList.removeAllViews();
        for (Store.Destination d : Store.load(this)) {
            String where = d.isNewChat() ? getString(R.string.new_chat) : d.link;
            TextView info = text(d.name + "\n" + AiTarget.fromKey(d.ai).label + "  •  " + where, 15, false);
            info.setSingleLine(false);
            info.setMaxLines(3);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            info.setLayoutParams(lp);
            LinearLayout r = row(info, button(R.string.edit, v -> editDialog(d, null)));
            r.setPadding(0, dp(6), 0, dp(6));
            destList.addView(r);
        }
    }

    // ---------- Destinations ----------

    private void editDialog(Store.Destination existing, String presetLink) {
        LinearLayout box = vertical();
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        EditText name = new EditText(this);
        name.setHint(R.string.dest_name);
        name.setSingleLine();
        box.addView(name);

        RadioGroup group = new RadioGroup(this);
        Map<AiTarget, RadioButton> radios = new EnumMap<>(AiTarget.class);
        for (AiTarget t : AiTarget.values()) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(t.label);
            group.addView(rb);
            radios.put(t, rb);
        }
        box.addView(group);

        EditText link = new EditText(this);
        link.setHint(R.string.dest_link);
        link.setSingleLine();
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        link.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                AiTarget t = AiTarget.fromLink(s.toString());
                if (t != null) group.check(radios.get(t).getId());
            }
        });
        box.addView(link);
        box.addView(button(R.string.paste_link, v -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                String u = extractUrl(clip.getItemAt(0).coerceToText(this));
                if (u != null) link.setText(u);
            }
        }));

        AiTarget selected = existing != null ? AiTarget.fromKey(existing.ai) : AiTarget.CLAUDE;
        group.check(radios.get(selected).getId());
        if (existing != null) {
            name.setText(existing.name);
            link.setText(existing.link);
        }
        if (presetLink != null) link.setText(presetLink);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.add_dest : R.string.edit)
                .setView(sv)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null);
        if (existing != null) {
            b.setNeutralButton(R.string.delete, (dlg, w) -> {
                List<Store.Destination> list = Store.load(this);
                list.removeIf(x -> x.id.equals(existing.id));
                Store.save(this, list);
                renderDestinations();
            });
        }
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            String l = link.getText().toString().trim();
            if (n.isEmpty()) {
                name.setError(getString(R.string.err_name));
                return;
            }
            if (!l.isEmpty() && !l.startsWith("https://")) {
                link.setError(getString(R.string.err_link));
                return;
            }
            String ai = AiTarget.CLAUDE.key;
            for (Map.Entry<AiTarget, RadioButton> e : radios.entrySet())
                if (e.getValue().isChecked()) ai = e.getKey().key;

            List<Store.Destination> list = Store.load(this);
            if (existing == null) {
                list.add(new Store.Destination(Store.newId(), n, ai, l));
            } else {
                for (Store.Destination d : list) {
                    if (d.id.equals(existing.id)) {
                        d.name = n;
                        d.ai = ai;
                        d.link = l;
                    }
                }
            }
            Store.save(this, list);
            renderDestinations();
            dialog.dismiss();
        }));
        dialog.show();
    }

    /** A conversation link shared from Claude, Gemini or ChatGPT opens the add dialog. */
    private void handleShare(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String u = extractUrl(intent.getStringExtra(Intent.EXTRA_TEXT));
        setIntent(new Intent(this, MainActivity.class));
        if (u != null) editDialog(null, u);
    }

    private static String extractUrl(CharSequence s) {
        if (s == null) return null;
        Matcher m = URL.matcher(s);
        return m.find() ? m.group() : null;
    }

    // ---------- System checks ----------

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
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }

    private void setLanguage(String tag) {
        if (Build.VERSION.SDK_INT < 33) return;
        LocaleManager lm = getSystemService(LocaleManager.class);
        if (lm != null) lm.setApplicationLocales(new LocaleList(Locale.forLanguageTag(tag)));
    }
}
