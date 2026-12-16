package com.darkachli.screenask;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;
import android.view.View;

/** Trigger 2: the home-button long-press, when the device sends it to the assistant app. */
public class AssistSessionService extends VoiceInteractionSessionService {

    @Override
    public VoiceInteractionSession onNewSession(Bundle args) {
        return new Session(this);
    }

    static final class Session extends VoiceInteractionSession {
        private static final long SCREENSHOT_WAIT_MS = 3000;
        private final Handler main = new Handler(Looper.getMainLooper());
        private OverlayUi ui;
        private boolean gotScreenshot;
        private final Runnable noScreenshot = () -> {
            if (!gotScreenshot && ui != null) ui.setHint(R.string.s_no_shot);
        };

        Session(Context c) {
            super(c);
        }

        @Override
        public View onCreateContentView() {
            ui = new OverlayUi(getContext(), this::hide);
            return ui.root;
        }

        @Override
        public void onShow(Bundle args, int showFlags) {
            super.onShow(args, showFlags);
            if (ui == null) return;
            ui.refresh();
            if (gotScreenshot) return;
            if ((showFlags & SHOW_WITH_SCREENSHOT) == 0) {
                ui.setHint(R.string.s_no_shot);
            } else {
                main.postDelayed(noScreenshot, SCREENSHOT_WAIT_MS);
            }
        }

        @Override
        public void onHandleScreenshot(Bitmap screenshot) {
            main.removeCallbacks(noScreenshot);
            gotScreenshot = true;
            if (screenshot == null) {
                if (ui != null) ui.setBitmap(null);
                return;
            }
            // Show it in the same screen as the other triggers: a real activity handles the keyboard properly.
            Bitmap copy = screenshot.getConfig() == Bitmap.Config.HARDWARE
                    ? screenshot.copy(Bitmap.Config.ARGB_8888, false) : screenshot;
            CaptureActivity.put(copy);
            android.content.Intent i = new android.content.Intent(getContext(), CaptureActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION);
            Bundle opts = CaptureActivity.launchOptions(getContext());
            try {
                // With options it opens above an open AI pop-up window.
                if (opts != null && android.os.Build.VERSION.SDK_INT >= 34) startAssistantActivity(i, opts);
                else startAssistantActivity(i);
            } catch (RuntimeException e) {
                getContext().startActivity(i);
            }
            hide();
        }

        @Override
        public void onHide() {
            super.onHide();
            main.removeCallbacks(noScreenshot);
            gotScreenshot = false;
            if (ui != null) ui.clear();
        }
    }
}
