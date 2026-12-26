package com.darkachli.screenask;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Tells the user when a newer version is out. ScreenAsk is not in a store, so twice a day it asks GitHub
 * for the latest release ("build-70") and compares it with its own version code. Each new version is
 * announced once; tapping the notification downloads the APK in the browser. Nothing about the user is sent.
 */
public class UpdateCheck extends JobService {

    private static final String TAG = "ScreenAsk";
    private static final String LATEST = "https://api.github.com/repos/kal429/ScreenAsk/releases/latest";
    private static final String DOWNLOADS = "https://github.com/kal429/ScreenAsk/releases/download/";
    private static final String CHANNEL = "updates";
    private static final int JOB = 1, NOTIFICATION = 1;
    private static final long EVERY_MS = 12L * 60 * 60 * 1000;
    private static final int MAX_BYTES = 1 << 20;

    private volatile Thread worker;

    /** Starts the regular check if it is not running yet. */
    static void schedule(Context c) {
        // Just updated: the old announcement is no longer news.
        if (!available(c)) c.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(JOB) != null) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateCheck.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(EVERY_MS)
                .build());
    }

    /** True when the last check found a version newer than this one. */
    static boolean available(Context c) {
        return Store.updateCode(c) > BuildConfig.VERSION_CODE;
    }

    static Intent download(Context c) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(Store.updateUrl(c))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static boolean canNotify(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        worker = new Thread(() -> {
            Dispatcher.deleteOld(this); // in case the tab, which does this otherwise, is off
            try {
                check();
            } catch (Exception e) {
                Log.d(TAG, "update check failed: " + e); // no connection, or GitHub is busy: the next check will do
            }
            jobFinished(params, false);
        });
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return false; // the next regular check is soon enough
    }

    private void check() throws Exception {
        JSONObject release = new JSONObject(fetch());
        String tag = release.getString("tag_name");
        if (!tag.matches("build-\\d{1,9}")) return;
        int code = Integer.parseInt(tag.substring("build-".length()));
        String url = null, name = "ScreenAsk-" + BuildConfig.FLAVOR + "-" + code + ".apk";
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.getString("name").equals(name)) url = a.getString("browser_download_url");
        }
        Log.d(TAG, "latest version " + code + ", this one " + BuildConfig.VERSION_CODE);
        // No file yet: the release is still being uploaded.
        if (url == null || !url.startsWith(DOWNLOADS)) return;
        Store.setUpdate(this, code, url);
        if (available(this) && Store.updateAnnounced(this) < code && announce(code)) Store.setUpdateAnnounced(this, code);
    }

    private static String fetch() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(LATEST).openConnection();
        try {
            con.setConnectTimeout(15000);
            con.setReadTimeout(15000);
            con.setRequestProperty("Accept", "application/vnd.github+json");
            con.setRequestProperty("User-Agent", "ScreenAsk"); // instead of the default, which names the device
            if (con.getResponseCode() != 200) throw new java.io.IOException("HTTP " + con.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            try (InputStream in = con.getInputStream()) {
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_BYTES) throw new java.io.IOException("too long");
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            con.disconnect();
        }
    }

    /** False when notifications are off: then it is announced by the first check after they are allowed. */
    private boolean announce(int code) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.update_channel),
                NotificationManager.IMPORTANCE_DEFAULT));
        if (!canNotify(this) || !nm.areNotificationsEnabled()) return false;
        PendingIntent tap = PendingIntent.getActivity(this, code, download(this),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(NOTIFICATION, new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(getString(R.string.update_title))
                .setContentText(getString(R.string.update_text, "1.0." + code))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build());
        return true;
    }
}
