package com.darkachli.screenask;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings, and the "daily chat" of each AI app: the first send starts a new chat,
 * and later sends go to that same chat until it is 24 hours old.
 */
public final class Store {

    public static final long SESSION_MS = 24L * 60 * 60 * 1000;

    private static final String PREFS = "screenask";
    private static final String KEY_AUTO = "auto_send";
    private static final String KEY_SESSION = "session_start_";

    private Store() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean autoSend(Context c) {
        return prefs(c).getBoolean(KEY_AUTO, false);
    }

    public static void setAutoSend(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_AUTO, on).apply();
    }

    /** When the current chat with this AI started, or 0 if there is none. */
    public static long sessionStart(Context c, AiTarget t) {
        return prefs(c).getLong(KEY_SESSION + t.key, 0);
    }

    public static boolean sessionActive(Context c, AiTarget t) {
        long start = sessionStart(c, t);
        return start > 0 && System.currentTimeMillis() - start < SESSION_MS;
    }

    public static void startSession(Context c, AiTarget t) {
        prefs(c).edit().putLong(KEY_SESSION + t.key, System.currentTimeMillis()).apply();
    }

    public static void endSession(Context c, AiTarget t) {
        prefs(c).edit().remove(KEY_SESSION + t.key).apply();
    }
}
