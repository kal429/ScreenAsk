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
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * The full-screen ScreenAsk screen, opened from the tab or the tile: the screenshot, on which a box can be drawn,
 * one button per AI app, and a "new chat" option.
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
    private Bitmap shot;
    private boolean busy;
    private final boolean narrow, low; // what the buttons were laid out for

    OverlayUi(Context c, Host host) {
        this.ctx = c;
        this.host = host;
        narrow = isNarrow(c);
        low = isLow(c);

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xF0000000);
        root = box;

        draw = new DrawView(c);
        draw.setListener(sel -> setHint(sel ? R.string.s_hint_selected : R.string.s_hint));
        LinearLayout.LayoutParams drawLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        drawLp.setMargins(dp(12), dp(low ? 8 : 28), dp(12), dp(8));
        box.addView(draw, drawLp);

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xFF161616);
        panel.setPadding(dp(16), dp(low ? 6 : 12), dp(16), dp(low ? 4 : 24));

        hint = new TextView(c);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, low ? 13 : 15);
        hint.setText(R.string.s_loading);
        panel.addView(hint);

        aiRow = new LinearLayout(c);
        aiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(low ? 4 : 10);
        panel.addView(aiRow, rowLp);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        newChat = new CheckBox(c);
        newChat.setText(R.string.s_new_chat);
        newChat.setTextColor(Color.WHITE);
        // The device's own colour for a tick can be dark, and is not to be seen on this panel.
        newChat.setButtonTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFF8AB4F8, 0xFFC8C8C8}));
        // On a phone the buttons need the whole width: "New chat" gets its own line above them.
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
        if (narrow) fitWords(actions);
        panel.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        box.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh();
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static boolean isNarrow(Context c) {
        return c.getResources().getConfiguration().screenWidthDp < 600;
    }

    /** A phone lying on its side: the picture needs all the height it can get. */
    private static boolean isLow(Context c) {
        return c.getResources().getConfiguration().screenHeightDp < 480;
    }

    /** False after the screen was turned, when the buttons would no longer fit: then it has to be built again. */
    boolean stillFits() {
        return narrow == isNarrow(ctx) && low == isLow(ctx);
    }

    /** Goes on where the one laid out for the other way round was: the same picture, box and choice. */
    void takeOver(OverlayUi old) {
        setBitmap(old.shot);
        Rect area = old.draw.getCropRect();
        if (area != null) draw.select(area);
        newChat.setChecked(old.newChat.isChecked());
    }

    private Button action(int text, View.OnClickListener l) {
        Button b = new Button(ctx, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        if (narrow) {
            // Equal shares of the width; a long word may take two lines rather than be cut off.
            b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            b.setMaxLines(2);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(2), b.getPaddingTop(), dp(2), b.getPaddingBottom());
        }
        return b;
    }

    /** Makes the letters of the buttons in a row smaller, all alike, until no word has to be broken in two. */
    private void fitWords(LinearLayout row) {
        float room = (ctx.getResources().getConfiguration().screenWidthDp - 32) * ctx.getResources().getDisplayMetrics().density
                / row.getChildCount() - dp(6), widest = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            Button b = (Button) row.getChildAt(i);
            for (String word : b.getText().toString().split(" ")) widest = Math.max(widest, b.getPaint().measureText(word));
        }
        if (widest <= room) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            Button b = (Button) row.getChildAt(i);
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, b.getTextSize() * room / widest);
        }
    }

    /** Called each time the overlay is shown. */
    void refresh() {
        busy = false;
        newChat.setChecked(false);
        aiRow.removeAllViews();
        int shown = 0;
        for (AiTarget t : Store.activeAis(ctx)) {
            Button b = new Button(ctx);
            b.setAllCaps(false);
            String sub = ctx.getString(Store.sessionActive(ctx, t) ? R.string.s_same_chat : R.string.s_next_new);
            b.setText(t.label + (low ? " · " : "\n") + sub);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            b.setTextColor(Color.WHITE);
            b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(t.color));
            b.setOnClickListener(v -> send(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(low ? 52 : 72), 1f);
            if (shown > 0) lp.setMarginStart(dp(8));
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
                else deliver(t, result, forceNew);
            });
        }).start();
    }

    private void deliver(AiTarget t, Uri uri, boolean forceNew) {
        if (uri == null) {
            busy = false;
            toast(ctx.getString(R.string.t_error));
            return;
        }
        switch (Dispatcher.send(ctx, t, uri, forceNew, "")) {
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
