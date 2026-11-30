package com.darkachli.screenask;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.voice.VoiceInteractionSession;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/** The overlay that opens when the user long-presses the home button. */
public class AssistSession extends VoiceInteractionSession {

    private static final long SCREENSHOT_WAIT_MS = 3000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private DrawView draw;
    private TextView hint;
    private LinearLayout chips;
    private Bitmap shot;
    private boolean gotScreenshot;
    private boolean busy;

    private final Runnable noScreenshot = () -> {
        if (!gotScreenshot) setHint(R.string.s_no_shot);
    };

    public AssistSession(Context c) {
        super(c);
    }

    private int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }

    @Override
    public View onCreateContentView() {
        Context c = getContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xF0000000);

        draw = new DrawView(c);
        draw.setListener(sel -> setHint(sel ? R.string.s_hint_selected : R.string.s_hint));
        LinearLayout.LayoutParams drawLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        drawLp.setMargins(dp(12), dp(24), dp(12), dp(8));
        root.addView(draw, drawLp);

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xFF161616);
        panel.setPadding(dp(16), dp(12), dp(16), dp(20));

        hint = new TextView(c);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setText(R.string.s_loading);
        panel.addView(hint);

        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(chips);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(10);
        panel.addView(scroll, scrollLp);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.addView(action(R.string.s_clear, v -> {
            if (draw != null) draw.clearSelection();
        }));
        actions.addView(action(R.string.s_settings, v -> {
            Intent i = new Intent(getContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            hide();
        }));
        actions.addView(action(R.string.s_cancel, v -> hide()));
        panel.addView(actions);

        root.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (shot != null) draw.setBitmap(shot);
        return root;
    }

    private Button action(int text, View.OnClickListener l) {
        Button b = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private void buildChips() {
        if (chips == null) return;
        chips.removeAllViews();
        List<Store.Destination> list = Store.load(getContext());
        if (list.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setTextColor(Color.LTGRAY);
            empty.setText(R.string.s_no_destinations);
            chips.addView(empty);
            return;
        }
        for (Store.Destination d : list) {
            Button b = new Button(getContext());
            b.setAllCaps(false);
            b.setText(d.name + "\n" + AiTarget.fromKey(d.ai).label);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            b.setMinWidth(dp(120));
            b.setOnClickListener(v -> send(d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(64));
            lp.setMarginEnd(dp(8));
            chips.addView(b, lp);
        }
    }

    private void setHint(int res) {
        if (hint != null) hint.setText(res);
    }

    @Override
    public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        busy = false;
        buildChips();
        if (gotScreenshot) return;
        if ((showFlags & SHOW_WITH_SCREENSHOT) == 0) {
            setHint(R.string.s_no_shot);
        } else {
            setHint(R.string.s_loading);
            main.postDelayed(noScreenshot, SCREENSHOT_WAIT_MS);
        }
    }

    @Override
    public void onHandleScreenshot(Bitmap screenshot) {
        main.removeCallbacks(noScreenshot);
        gotScreenshot = true;
        if (screenshot == null) {
            setHint(R.string.s_no_shot);
            return;
        }
        shot = screenshot;
        if (draw != null) draw.setBitmap(screenshot);
        setHint(R.string.s_hint);
    }

    @Override
    public void onHide() {
        super.onHide();
        main.removeCallbacks(noScreenshot);
        shot = null;
        gotScreenshot = false;
        if (draw != null) draw.setBitmap(null);
    }

    private void send(Store.Destination d) {
        if (busy) return;
        if (shot == null) {
            toast(getContext().getString(R.string.s_no_shot));
            return;
        }
        busy = true;
        final Bitmap src = shot;
        final Rect crop = draw != null ? draw.getCropRect() : null;
        final Context app = getContext().getApplicationContext();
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
            main.post(() -> deliver(d, result));
        }).start();
    }

    private void deliver(Store.Destination d, Uri uri) {
        if (uri == null) {
            busy = false;
            toast(getContext().getString(R.string.t_error));
            return;
        }
        String label = AiTarget.fromKey(d.ai).label;
        switch (Dispatcher.send(getContext(), d, uri)) {
            case Dispatcher.COPIED:
                toast(getContext().getString(R.string.t_copied));
                break;
            case Dispatcher.LINK_FAILED:
                toast(getContext().getString(R.string.t_link_failed));
                break;
            case Dispatcher.APP_MISSING:
                busy = false;
                toast(getContext().getString(R.string.t_app_missing, label));
                return;
            default:
                break;
        }
        hide();
    }

    private void toast(String s) {
        Toast.makeText(getContext(), s, Toast.LENGTH_LONG).show();
    }
}
