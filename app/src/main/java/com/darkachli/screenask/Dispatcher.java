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

    static final int SENT = 0;          // opened, auto-send will finish it (or a new chat got the image)
    static final int COPIED = 1;        // conversation opened, user pastes the image
    static final int LINK_FAILED = 2;   // app opened without the conversation, image copied
    static final int APP_MISSING = 3;

    private static final long KEEP_MS = 60 * 60 * 1000L;

    private Dispatcher() {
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

    static int send(Context c, Store.Destination d, Uri image) {
        AiTarget t = AiTarget.fromKey(d.ai);
        boolean auto = Store.autoSend(c) && AutoSendService.isRunning();
        ClipData clip = ClipData.newUri(c.getContentResolver(), "Screenshot", image);

        if (d.isNewChat()) {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, image)
                    .setPackage(t.pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(clip);
            try {
                c.startActivity(share);
            } catch (ActivityNotFoundException e) {
                return APP_MISSING;
            }
            if (auto) Pending.set(t.pkg, false);
            return SENT;
        }

        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(clip);

        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(d.link))
                .setPackage(t.pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int result = auto ? SENT : COPIED;
        try {
            c.startActivity(open);
        } catch (ActivityNotFoundException e) {
            Intent launch = c.getPackageManager().getLaunchIntentForPackage(t.pkg);
            if (launch == null) return APP_MISSING;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(launch);
            result = LINK_FAILED;
        }
        if (auto) Pending.set(t.pkg, true);
        return result;
    }
}
