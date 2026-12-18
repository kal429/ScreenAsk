package com.darkachli.screenask;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * The screen shown after a trigger: the screenshot (draw a circle to crop),
 * one button per AI app, and a "new chat" option.
 * The full-screen ScreenAsk screen (box selection and message box), opened from the tab, the floating button or the tile.
 */
final class OverlayUi {

    interface Host {
        void close();
    }

    private final Context ctx;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());

    final View root;
    private final DrawView draw;
    private final TextView hint;
    private final LinearLayout aiRow;
    private final CheckBox newChat;
    private final EditText caption;
    private Bitmap shot;
    private boolean busy;

    OverlayUi(Context c, Host host) {
        this.ctx = c;
        this.host = host;

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xF0000000);
        root = box;

        draw = new DrawView(c);
        draw.setListener(sel -> setHint(sel ? R.string.s_hint_selected : R.string.s_hint));
        LinearLayout.LayoutParams drawLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        drawLp.setMargins(dp(12), dp(28), dp(12), dp(8));
        box.addView(draw, drawLp);

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xFF161616);
        panel.setPadding(dp(16), dp(12), dp(16), dp(24));

        hint = new TextView(c);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setText(R.string.s_loading);
        panel.addView(hint);

        caption = new EditText(c);
        caption.setHint(R.string.s_caption_hint);
        caption.setTextColor(Color.WHITE);
        caption.setHintTextColor(0xFF9A9A9A);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        caption.setMaxLines(4);
        caption.setBackgroundColor(0xFF262626);
        caption.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.topMargin = dp(10);
        panel.addView(caption, capLp);

        aiRow = new LinearLayout(c);
        aiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(10);
        panel.addView(aiRow, rowLp);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        newChat = new CheckBox(c);
        newChat.setText(R.string.s_new_chat);
        newChat.setTextColor(Color.WHITE);
        // On a phone the buttons need the whole width: "New chat" gets its own line above them.
        narrow = c.getResources().getConfiguration().screenWidthDp < 600;
        if (narrow) {
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = dp(6);
            panel.addView(newChat, nlp);
        } else {
            actions.addView(newChat, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        actions.addView(action(R.string.s_translate, v -> send(null, true)));
        if (Store.calculator(ctx)) {
            actions.addView(action(R.string.s_calc, v -> {
                CalculatorActivity.open(ctx);
                host.close();
            }));
        }
        actions.addView(action(R.string.s_clear, v -> draw.clearSelection()));
        actions.addView(action(R.string.s_settings, v -> {
            ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            host.close();
        }));
        actions.addView(action(R.string.s_cancel, v -> host.close()));
        panel.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        box.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh();
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private boolean narrow;

    private Button action(int text, View.OnClickListener l) {
        Button b = new Button(ctx, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        if (narrow) {
            // Equal shares of the width; a long word may take two lines rather than be cut off.
            b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
            b.setMaxLines(2);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(2), b.getPaddingTop(), dp(2), b.getPaddingBottom());
        }
        return b;
    }

    /** Called each time the overlay is shown. */
    void refresh() {
        busy = false;
        newChat.setChecked(false);
        caption.setText("");
        aiRow.removeAllViews();
        int shown = 0;
        for (AiTarget t : Store.activeAis(ctx)) {
            Button b = new Button(ctx);
            b.setAllCaps(false);
            String sub = ctx.getString(Store.sessionActive(ctx, t) ? R.string.s_same_chat : R.string.s_next_new);
            b.setText(t.label + "\n" + sub);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            b.setTextColor(Color.WHITE);
            b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(t.color));
            b.setOnClickListener(v -> send(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(72), 1f);
            lp.setMarginEnd(dp(8));
            aiRow.addView(b, lp);
            shown++;
        }
        if (shown == 0) {
            TextView none = new TextView(ctx);
            none.setTextColor(Color.LTGRAY);
            none.setText(R.string.s_no_apps);
            aiRow.addView(none);
        }
    }

    void setBitmap(Bitmap b) {
        shot = b;
        draw.setBitmap(b);
        setHint(b == null ? R.string.s_no_shot : R.string.s_hint);
    }

    void setHint(int res) {
        hint.setText(res);
    }

    void clear() {
        shot = null;
        draw.setBitmap(null);
        setHint(R.string.s_loading);
    }

    private void send(AiTarget t) {
        send(t, false);
    }

    /** Sends the screen (or the selected box) to an AI, or to the translation AI when translate is true. */
    private void send(AiTarget t, boolean translate) {
        if (busy) return;
        if (shot == null) {
            toast(ctx.getString(R.string.s_no_shot));
            return;
        }
        if (translate && Store.translateMode(ctx).equals("device")) {
            // Translate in place, inside the selected box if there is one.
            TranslateActivity.open(ctx, shot, draw.getCropRect());
            host.close();
            return;
        }
        busy = true;
        final Bitmap src = shot;
        final Rect crop = draw.getCropRect();
        final boolean forceNew = newChat.isChecked();
        final String text = caption.getText() == null ? "" : caption.getText().toString();
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            Uri uri = null;
            try {
                Bitmap b = src.getConfig() == Bitmap.Config.HARDWARE ? src.copy(Bitmap.Config.ARGB_8888, false) : src;
                if (crop != null) b = Bitmap.createBitmap(b, crop.left, crop.top, crop.width(), crop.height());
                File f = Dispatcher.save(app, b);
                uri = ShotProvider.uriFor(f);
            } catch (Exception ignored) {
            }
            final Uri result = uri;
            main.post(() -> {
                if (translate) deliverTranslation(result);
                else deliver(t, result, forceNew, text);
            });
        }).start();
    }

    private void deliver(AiTarget t, Uri uri, boolean forceNew, String text) {
        if (uri == null) {
            busy = false;
            toast(ctx.getString(R.string.t_error));
            return;
        }
        switch (Dispatcher.send(ctx, t, uri, forceNew, text)) {
            case Dispatcher.NEW_CHAT:
                toast(ctx.getString(Store.keepSameChat(ctx) ? R.string.t_new_chat : R.string.t_new_chat_once));
                break;
            case Dispatcher.SAME_COPIED:
                toast(ctx.getString(R.string.t_copied));
                break;
            case Dispatcher.APP_MISSING:
                busy = false;
                toast(ctx.getString(R.string.t_app_missing, t.label));
                return;
            default:
                break;
        }
        host.close();
    }

    private void deliverTranslation(Uri uri) {
        if (uri == null) {
            busy = false;
            toast(ctx.getString(R.string.t_error));
            return;
        }
        AiTarget t = AiTarget.fromKey(Store.translateAi(ctx));
        if (Dispatcher.translate(ctx, uri) == Dispatcher.APP_MISSING) {
            busy = false;
            toast(ctx.getString(R.string.t_app_missing, t.label));
            return;
        }
        toast(ctx.getString(R.string.t_translating, t.label));
        host.close();
    }

    private void toast(String s) {
        Toast.makeText(ctx, s, Toast.LENGTH_LONG).show();
    }
}
