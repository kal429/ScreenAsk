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
    static final int SAME_COPIED = 2;  // app reopened, user pastes the image
    static final int APP_MISSING = 3;

    private static final long KEEP_MS = 60 * 60 * 1000L;

    private Dispatcher() {
    }

    static boolean isInstalled(Context c, AiTarget t) {
        return c.getPackageManager().getLaunchIntentForPackage(t.pkg) != null;
    }

    static File save(Context c, Bitmap b) throws IOException {
        File dir = ShotProvider.dir(c);
        long now = System.currentTimeMillis();
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                //noinspection ResultOfMethodCallIgnored
                if (now - f.lastModified() > KEEP_MS) f.delete();
            }
        }
        File f = new File(dir, "screen_" + now + ".png");
        try (FileOutputStream out = new FileOutputStream(f)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("compress failed");
        }
        return f;
    }

    static int send(Context c, AiTarget t, Uri image, boolean forceNewChat, String caption) {
        boolean service = AutoSendService.isRunning();
        boolean auto = Store.autoSend(c) && service;
        String text = caption == null ? "" : caption.trim();
        android.util.Log.d("ScreenAsk", "send " + t.key + " service=" + service + " auto=" + auto
                + " force=" + forceNewChat + " session=" + Store.sessionActive(c, t));
        ClipData clip = ClipData.newUri(c.getContentResolver(), "Screenshot", image);

        if (forceNewChat || !Store.sessionActive(c, t)) {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, image)
                    .setPackage(t.pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!text.isEmpty()) share.putExtra(Intent.EXTRA_TEXT, text);
            share.setClipData(clip);
            try {
                c.startActivity(share);
            } catch (ActivityNotFoundException e) {
                return APP_MISSING;
            }
            if (Store.keepSameChat(c)) Store.startSession(c, t);

            // Claude shows its own "Send to" sheet: pick New session or a chat in the chosen project.
            int pick = 0;
            long life = Pending.LIFETIME_MS;
            if (t == AiTarget.CLAUDE) {
                int mode = Store.claudeMode(c);
                if (mode == Store.CLAUDE_NEW) pick = 1;
                else if (mode == Store.CLAUDE_PROJECT && !Store.claudeProject(c).isEmpty()) pick = 2;
                else life = Pending.ASK_LIFETIME_MS;
            }
            if (service && (auto || !text.isEmpty() || pick != 0)) {
                Pending.set(t, false, auto, text, pick, Store.claudeProject(c), life);
            }
            return NEW_CHAT;
        }

        // Same chat: reopen the app where it was left and paste the image there.
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(t.pkg);
        if (launch == null) return APP_MISSING;
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(clip);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(launch);
        boolean openLatest = service && t == AiTarget.GEMINI;
        if (auto) {
            Pending.set(t, true, true, text, 0, "", Pending.LIFETIME_MS, openLatest);
            return SAME_AUTO;
        }
        if (service && (!text.isEmpty() || openLatest)) {
            Pending.set(t, false, false, text, 0, "", Pending.LIFETIME_MS, openLatest);
        }
        return SAME_COPIED;
    }
}
