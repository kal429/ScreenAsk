package com.darkachli.screenask;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;

/**
 * The ScreenAsk screen (screenshot, selection box, AI buttons) as a normal, transparent activity.
 * A real activity handles the keyboard properly; the older system overlay window could freeze
 * touch input when the keyboard opened.
 */
public class CaptureActivity extends Activity {

    private static volatile Bitmap pending;
    private static volatile CaptureActivity current;

    private OverlayUi ui;

    /**
     * With pop-up mode on, an AI pop-up window may be open; pop-ups stay above full-screen apps,
     * so ScreenAsk opens as a window covering the whole screen to stay on top of it.
     */
    static Bundle launchOptions(android.content.Context c) {
        if (!Store.popup(c) && !Store.split(c)) return null;
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(new android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels));
        try {
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
        } catch (Throwable ignored) {
        }
        return o.toBundle();
    }

    /** Hands over the screenshot to show next. */
    static void put(Bitmap b) {
        pending = b;
    }

    static boolean isShowing() {
        return current != null;
    }

    static void closeIfShowing() {
        CaptureActivity a = current;
        if (a != null) a.finish();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new OverlayUi(this, this::finish);
        setContentView(ui.root);
        // Android 15+ draws apps edge to edge: make room for the status bar, navigation bar and keyboard.
        ui.root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, b;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets in = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.ime() | android.view.WindowInsets.Type.displayCutout());
                l = in.left; t = in.top; r = in.right; b = in.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, b);
            return insets;
        });
        load();
        ui.root.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        load();
    }

    private void load() {
        Bitmap b = pending;
        pending = null;
        ui.refresh();
        if (b != null) ui.setBitmap(b);
        else finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = this;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (current == this) current = null;
        // Leaving the screen (Home, another app) closes it, like Google's version.
        if (!isChangingConfigurations()) finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
