package com.darkachli.screenask;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Saves the screenshot and hands it to the chosen AI app. */
final class Dispatcher {

    static final int NEW_CHAT = 0;     // shared into a new chat
    static final int SAME_AUTO = 1;    // app reopened, auto-send pastes and sends
    static final int SAME_COPIED = 2;  // app reopened, user pastes the image (the service is off)
    static final int SAME_PASTED = 4;  // app reopened, the service pastes the image and the user sends it
    static final int APP_MISSING = 3;

    /** A screenshot is kept this long for the AI app to fetch. With the regular check it is gone within the hour. */
    private static final long KEEP_MS = 45 * 60 * 1000L;

    private Dispatcher() {
    }

    /**
     * Takes the screenshot off the clipboard once auto-send has pasted it, so the next app the user
     * pastes into cannot read it. Called a few seconds after ScreenAsk put it there.
     */
    static void clearClipboard(Context c) {
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm == null) return;
        try {
            cm.clearPrimaryClip();
        } catch (RuntimeException ignored) {
            // The clipboard service refused; the file itself is deleted within the hour anyway.
        }
    }

    static boolean isInstalled(Context c, AiTarget t) {
        return c.getPackageManager().getLaunchIntentForPackage(t.pkg) != null;
    }

    /** Deletes the screenshots whose time is over. Not to be called on the main thread. */
    static void deleteOld(Context c) {
        long now = System.currentTimeMillis();
        File[] old = ShotProvider.dir(c).listFiles();
        if (old == null) return;
        for (File f : old) {
            //noinspection ResultOfMethodCallIgnored
            if (now - f.lastModified() > KEEP_MS || f.lastModified() > now) f.delete(); // or the clock was set back
        }
    }

    static File save(Context c, Bitmap b) throws IOException {
        deleteOld(c);
        File f = new File(ShotProvider.dir(c), "screen_" + System.currentTimeMillis() + ".png");
        try (FileOutputStream out = new FileOutputStream(f)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("compress failed");
        }
        return f;
    }

    /**
     * Honor and Huawei (MagicOS / EMUI) ignore Android's own window modes 5 (floating) and 6 (split)
     * and use their own numbers instead: 102 for a floating window, 100 / 101 for the top / bottom
     * (or left / right) half of split screen.
     */
    static boolean honorStyle() {
        String m = android.os.Build.MANUFACTURER;
        return m != null && (m.equalsIgnoreCase("HONOR") || m.equalsIgnoreCase("HUAWEI"));
    }

    /** Whether the user can choose the half for the AI app: Honor and Huawei place it by themselves. */
    static boolean sideChoice(Context c) {
        return Store.split(c) && !honorStyle();
    }

    static int floatingMode() {
        return honorStyle() ? 102 : 5;
    }

    /**
     * The launch options with a window mode. Android has no public call for it, and Android 17 blocks
     * the hidden setLaunchWindowingMode(), so the mode is written straight into the options bundle under
     * the key the system reads it from. A device that does not support the mode opens full screen.
     */
    static android.os.Bundle withWindowingMode(android.app.ActivityOptions o, int mode) {
        android.os.Bundle b = o.toBundle();
        b.putInt("android.activity.windowingMode", mode);
        return b;
    }

    /**
     * How the AI app opens. In pop-up mode it is a floating window on the right side of the screen (Samsung
     * pop-up view); devices without that just open it full screen.
     */
    static android.os.Bundle launchOptions(Context c) {
        if (Store.split(c)) return splitOptions(c);
        // Full screen: ask for it outright (mode 1), or an AI app left in a pop-up or split screen
        // earlier comes back the same way.
        if (!Store.popup(c)) return withWindowingMode(android.app.ActivityOptions.makeBasic(), 1);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        boolean landscape = w > h;
        int pw = Math.round(w * (landscape ? 0.42f : 0.85f));
        int ph = Math.round(h * (landscape ? 0.86f : 0.6f));
        int margin = Math.round(16 * dm.density);
        int left = landscape ? w - pw - margin : (w - pw) / 2;
        int top = landscape ? (h - ph) / 2 : h - ph - margin * 4;
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(new android.graphics.Rect(left, top, left + pw, top + ph));
        return withWindowingMode(o, floatingMode());
    }

    /**
     * Split screen when ScreenAsk does not know which app is on the screen (otherwise SplitActivity does it):
     * the AI app takes the right half (landscape) or the bottom half (portrait).
     */
    static android.os.Bundle splitOptions(Context c) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        android.graphics.Rect half = w > h ? new android.graphics.Rect(w / 2, 0, w, h)
                : new android.graphics.Rect(0, h / 2, w, h);
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        o.setLaunchBounds(half);
        // Honor: 101 puts the AI app in the second half and moves the current app to the first.
        return withWindowingMode(o, honorStyle() ? 101 : 6);
    }

    static int send(Context c, AiTarget t, Uri image, boolean forceNewChat, String caption) {
        return send(c, t, image, forceNewChat, caption, false);
    }

    /** Translation: a one-off new chat that does not replace the daily chat. */
    static int translate(Context c, Uri image) {
        AiTarget t = AiTarget.fromKey(Store.translateAi(c));
        String prompt = c.getString(Store.translateLang(c).equals("en") ? R.string.translate_prompt_en : R.string.translate_prompt_ar);
        return send(c, t, image, true, prompt, true);
    }

    /**
     * Opens an AI app: next to the current app in split screen, in a pop-up window, or full screen,
     * as set in the settings. Returns false if the app cannot open the intent.
     */
    private static boolean launch(Context c, Intent i) {
        if (i.resolveActivity(c.getPackageManager()) == null) return false;
        try {
            // Honor and Huawei split the screen by themselves with their own window mode.
            boolean split = Store.split(c) && !honorStyle();
            String ai = i.getPackage() != null ? i.getPackage() : i.getComponent() == null ? "" : i.getComponent().getPackageName();
            String app = split ? AutoSendService.appInFront() : null;
            if (split && AutoSendService.onScreen(ai)) c.startActivity(i); // already there, on its half
            else if (app != null) SplitActivity.open(c, i, app);
            else if (split && AutoSendService.isRunning()) c.startActivity(i, withWindowingMode( // home screen: nothing to share it with
                    android.app.ActivityOptions.makeBasic(), 1));
            else c.startActivity(i, launchOptions(c));
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }

    static int send(Context c, AiTarget t, Uri image, boolean forceNewChat, String caption, boolean oneOff) {
        boolean service = AutoSendService.isRunning();
        boolean auto = Store.autoSend(c) && service;
        String text = caption == null ? "" : caption.trim();
        android.util.Log.d("ScreenAsk", "send " + t.key + " service=" + service + " auto=" + auto
                + " force=" + forceNewChat + " session=" + Store.sessionActive(c, t));
        ClipData clip = ClipData.newUri(c.getContentResolver(), "Screenshot", image);
        // The screenshot may show private things: keep it out of the clipboard preview and history.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.os.PersistableBundle extras = new android.os.PersistableBundle();
            extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }

        if (oneOff || forceNewChat || !Store.sessionActive(c, t)) {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, image)
                    .setPackage(t.pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!text.isEmpty()) share.putExtra(Intent.EXTRA_TEXT, text);
            share.setClipData(clip);
            if (!launch(c, share)) return APP_MISSING;
            boolean session = Store.keepSameChat(c) && !oneOff;
            if (session) {
                Store.startSession(c, t);
                Store.setChatState(c, t, Store.CHAT_WAITING);
            }

            // Claude shows its own "Send to" sheet: pick New session or a chat in the chosen project.
            int pick = 0;
            long life = Pending.LIFETIME_MS;
            if (t == AiTarget.CLAUDE && oneOff) {
                pick = 1; // translation: always a new session in Claude's "Send to" sheet
            } else if (t == AiTarget.CLAUDE) {
                int mode = Store.claudeMode(c);
                if (mode == Store.CLAUDE_NEW) pick = 1;
                else if (mode == Store.CLAUDE_PROJECT && !Store.claudeProject(c).isEmpty()) {
                    pick = 2;
                    if (session) Store.setChatState(c, t, Store.CHAT_USED); // it goes into a chat that exists
                } else life = Pending.ASK_LIFETIME_MS;
            }
            if (service && (auto || !text.isEmpty() || pick != 0)) {
                Pending.set(t, false, auto, text, pick, Store.claudeProject(c), life);
                AutoSendService.beginAutoSend();
            }
            return NEW_CHAT;
        }

        // Same chat: reopen the app where it was left and paste the image there.
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(t.pkg);
        if (launch == null) return APP_MISSING;
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(clip);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!launch(c, launch)) return APP_MISSING;
        // Gemini always opens on a new chat; Claude and ChatGPT do once their window has been closed.
        boolean openLatest = service && (t == AiTarget.GEMINI || Store.chatState(c, t) == Store.CHAT_USED);
        if (auto) {
            Pending.set(t, true, true, text, 0, "", Pending.LIFETIME_MS, openLatest);
            AutoSendService.beginAutoSend();
            return SAME_AUTO;
        }
        if (!service) return SAME_COPIED;
        // Not sent for the user, but put into the message box all the same: they add their words and press Send.
        Pending.set(t, true, false, text, 0, "", Pending.LIFETIME_MS, openLatest);
        AutoSendService.beginAutoSend();
        return SAME_PASTED;
    }
}
