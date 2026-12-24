package com.darkachli.screenask;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings, and the "daily chat" of each AI app: the first send starts a new chat,
 * and later sends go to that same chat until it is 24 hours old (if that option is on).
 */
public final class Store {

    public static final long SESSION_MS = 24L * 60 * 60 * 1000;

    /** What to choose in Claude's "Send to" sheet on the first send of a day. */
    public static final int CLAUDE_NEW = 0;
    public static final int CLAUDE_PROJECT = 1;
    public static final int CLAUDE_ASK = 2;

    private static final String PREFS = "screenask";
    private static final String KEY_AUTO = "auto_send";
    private static final String KEY_KEEP = "keep_same_chat";
    private static final String KEY_SESSION = "session_start_";
    private static final String KEY_CHAT = "session_chat_";
    private static final String KEY_CLAUDE_MODE = "claude_mode";
    private static final String KEY_CLAUDE_PROJECT = "claude_project";
    private static final String KEY_DIAG = "autosend_diag";
    private static final String KEY_POPUP = "popup_window";
    private static final String KEY_HANDLE = "quick_handle";
    private static final String KEY_CALC = "calculator";
    private static final String KEY_SPLIT = "split_screen";
    private static final String KEY_AI_RIGHT = "split_ai_right";
    private static final String KEY_SETUP = "setup_done";
    private static final String KEY_AIS = "enabled_ais";
    private static final String KEY_TR_AI = "translate_ai";
    private static final String KEY_TR_LANG = "translate_lang";
    private static final String KEY_TR_MODE = "translate_mode";
    private static final String KEY_TR_TARGET = "translate_target";
    private static final String KEY_HANDLE_POS = "quick_handle_pos";
    private static final String KEY_UPDATE = "update_code";
    private static final String KEY_UPDATE_URL = "update_url";
    private static final String KEY_UPDATE_SAID = "update_announced";
    private static final String KEY_ASKED_NOTIFY = "asked_notifications";

    private Store() {
    }

    /** Told of every change of a setting; keep a reference to the listener. */
    static void watch(Context c, SharedPreferences.OnSharedPreferenceChangeListener l) {
        prefs(c).registerOnSharedPreferenceChangeListener(l);
    }

    static void unwatch(Context c, SharedPreferences.OnSharedPreferenceChangeListener l) {
        prefs(c).unregisterOnSharedPreferenceChangeListener(l);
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

    /** Keep sending to the same chat for 24 hours (on by default). */
    public static boolean keepSameChat(Context c) {
        return prefs(c).getBoolean(KEY_KEEP, true);
    }

    public static void setKeepSameChat(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_KEEP, on).apply();
    }

    public static int claudeMode(Context c) {
        return prefs(c).getInt(KEY_CLAUDE_MODE, CLAUDE_NEW);
    }

    public static void setClaudeMode(Context c, int mode) {
        prefs(c).edit().putInt(KEY_CLAUDE_MODE, mode).apply();
    }

    public static String claudeProject(Context c) {
        return prefs(c).getString(KEY_CLAUDE_PROJECT, "");
    }

    public static void setClaudeProject(Context c, String name) {
        prefs(c).edit().putString(KEY_CLAUDE_PROJECT, name == null ? "" : name.trim()).apply();
    }

    /** Open the AI app in a floating (pop-up) window instead of full screen. */
    public static boolean popup(Context c) {
        return prefs(c).getBoolean(KEY_POPUP, false);
    }

    public static void setPopup(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_POPUP, on).apply();
    }

    /** True once the first-run setup has been completed. */
    public static boolean setupDone(Context c) {
        return prefs(c).getBoolean(KEY_SETUP, false);
    }

    /** The page of the setup the user was on, to go on from there after leaving it halfway. */
    static int setupStep(Context c) {
        return prefs(c).getInt("setup_step", 0);
    }

    static void setSetupStep(Context c, int step) {
        prefs(c).edit().putInt("setup_step", step).apply();
    }

    public static void setSetupDone(Context c, boolean done) {
        prefs(c).edit().putBoolean(KEY_SETUP, done).apply();
    }

    /** Whether the user chose to use this AI app (all three by default). */
    public static boolean aiEnabled(Context c, AiTarget t) {
        String s = prefs(c).getString(KEY_AIS, null);
        return s == null || ("," + s + ",").contains("," + t.key + ",");
    }

    public static void setEnabledAis(Context c, java.util.List<AiTarget> list) {
        StringBuilder sb = new StringBuilder();
        for (AiTarget t : list) {
            if (sb.length() > 0) sb.append(',');
            sb.append(t.key);
        }
        prefs(c).edit().putString(KEY_AIS, sb.toString()).apply();
    }

    /** The AI apps to offer: chosen in setup and installed. */
    public static java.util.List<AiTarget> activeAis(Context c) {
        java.util.List<AiTarget> out = new java.util.ArrayList<>();
        for (AiTarget t : AiTarget.values()) if (aiEnabled(c, t) && Dispatcher.isInstalled(c, t)) out.add(t);
        return out;
    }

    /** How the AI app opens: 0 full screen, 1 pop-up window, 2 split screen. */
    public static int openMode(Context c) {
        return split(c) ? 2 : popup(c) ? 1 : 0;
    }

    public static void setOpenMode(Context c, int mode) {
        prefs(c).edit().putBoolean(KEY_SPLIT, mode == 2).putBoolean("popup_window", mode == 1).apply();
    }

    /** Open the AI app next to the current app (split screen) instead of over it. */
    public static boolean split(Context c) {
        return prefs(c).getBoolean(KEY_SPLIT, false);
    }

    public static void setSplit(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_SPLIT, on).apply();
    }

    /** Which AI translates (AiTarget key). */
    public static String translateAi(Context c) {
        String key = prefs(c).getString(KEY_TR_AI, AiTarget.CLAUDE.key);
        // If that app was turned off in setup, use the first app that is still on.
        if (!aiEnabled(c, AiTarget.fromKey(key))) {
            java.util.List<AiTarget> on = activeAis(c);
            if (!on.isEmpty()) return on.get(0).key;
        }
        return key;
    }

    public static void setTranslateAi(Context c, String key) {
        prefs(c).edit().putString(KEY_TR_AI, key).apply();
    }

    /** Translation target language: "ar" or "en". */
    public static String translateLang(Context c) {
        return prefs(c).getString(KEY_TR_LANG, "ar");
    }

    public static void setTranslateLang(Context c, String lang) {
        prefs(c).edit().putString(KEY_TR_LANG, lang).apply();
    }

    /** The language on-device translation writes in (an ML Kit language code). Arabic unless the user picks another. */
    public static String translateTarget(Context c) {
        return prefs(c).getString(KEY_TR_TARGET, "ar");
    }

    public static void setTranslateTarget(Context c, String lang) {
        prefs(c).edit().putString(KEY_TR_TARGET, lang).apply();
    }

    /** How Translate works: "device" (in place, on the device; the default) or "ai" (sent to the AI app). */
    public static String translateMode(Context c) {
        return prefs(c).getString(KEY_TR_MODE, "device");
    }

    public static void setTranslateMode(Context c, String mode) {
        prefs(c).edit().putString(KEY_TR_MODE, mode).apply();
    }

    /** Show ScreenAsk's own handle (tap: full screen; drag: quick send; long-press: move or hide). On by default. */
    public static boolean handleEnabled(Context c) {
        return prefs(c).getBoolean(KEY_HANDLE, true);
    }

    public static void setHandleEnabled(Context c, boolean on) {
        // Whole again when it comes back, not as the thin line.
        prefs(c).edit().putBoolean(KEY_HANDLE, on).putBoolean("quick_handle_hidden", false).apply();
    }

    /**
     * Offer the calculator (in the "Ask AI" tab and the full-screen menu). On by default on a tablet,
     * off on a phone; the user can change it in setup and in settings.
     */
    public static boolean calculator(Context c) {
        if (!BuildConfig.HAS_CALCULATOR) return false;
        boolean tablet = c.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        return prefs(c).getBoolean(KEY_CALC, tablet);
    }

    public static void setCalculator(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_CALC, on).apply();
    }

    /** Where along its edge the handle sits, from 0 (left / top) to 1 (right / bottom). Kept for each edge. */
    public static float handleOffset(Context c, int pos) {
        return prefs(c).getFloat("quick_handle_off_" + pos, 0.5f);
    }

    public static void setHandleOffset(Context c, int pos, float off) {
        prefs(c).edit().putFloat("quick_handle_off_" + pos, Math.max(0f, Math.min(1f, off))).apply();
    }

    /** The user tucked the handle away: only a thin line shows until it is tapped. */
    public static boolean handleHidden(Context c) {
        return prefs(c).getBoolean("quick_handle_hidden", false);
    }

    public static void setHandleHidden(Context c, boolean hidden) {
        prefs(c).edit().putBoolean("quick_handle_hidden", hidden).apply();
    }

    /** Where the handle sits: QuickHandle.POS_BOTTOM, POS_RIGHT or POS_LEFT. */
    public static int handlePos(Context c) {
        return prefs(c).getInt(KEY_HANDLE_POS, QuickHandle.POS_BOTTOM);
    }

    public static void setHandlePos(Context c, int pos) {
        prefs(c).edit().putInt(KEY_HANDLE_POS, pos).apply();
    }

    /** Split screen: the AI app takes the right half (the default) or the left one. */
    public static boolean aiOnRight(Context c) {
        return prefs(c).getBoolean(KEY_AI_RIGHT, true);
    }

    public static void setAiOnRight(Context c, boolean right) {
        prefs(c).edit().putBoolean(KEY_AI_RIGHT, right).apply();
    }

    /** The latest released version (its number) and where to download it, from the last update check. */
    public static int updateCode(Context c) {
        return prefs(c).getInt(KEY_UPDATE, 0);
    }

    public static String updateUrl(Context c) {
        return prefs(c).getString(KEY_UPDATE_URL, "");
    }

    public static void setUpdate(Context c, int code, String url) {
        prefs(c).edit().putInt(KEY_UPDATE, code).putString(KEY_UPDATE_URL, url).apply();
    }

    /** The last version the user was notified about. */
    public static int updateAnnounced(Context c) {
        return prefs(c).getInt(KEY_UPDATE_SAID, 0);
    }

    public static void setUpdateAnnounced(Context c, int code) {
        prefs(c).edit().putInt(KEY_UPDATE_SAID, code).apply();
    }

    /** True once ScreenAsk has asked to send notifications: it asks only once. */
    public static boolean askedNotifications(Context c) {
        return prefs(c).getBoolean(KEY_ASKED_NOTIFY, false);
    }

    public static void setAskedNotifications(Context c) {
        prefs(c).edit().putBoolean(KEY_ASKED_NOTIFY, true).apply();
    }

    /** What the auto-send saw the last time it could not finish (to help fix it). */
    public static String diagnostics(Context c) {
        return prefs(c).getString(KEY_DIAG, "");
    }

    public static void setDiagnostics(Context c, String s) {
        prefs(c).edit().putString(KEY_DIAG, s).apply();
    }

    /** When the current chat with this AI started, or 0 if there is none. */
    public static long sessionStart(Context c, AiTarget t) {
        return prefs(c).getLong(KEY_SESSION + t.key, 0);
    }

    public static boolean sessionActive(Context c, AiTarget t) {
        if (!keepSameChat(c)) return false;
        long start = sessionStart(c, t);
        return start > 0 && System.currentTimeMillis() - start < SESSION_MS;
    }

    public static void startSession(Context c, AiTarget t) {
        prefs(c).edit().putLong(KEY_SESSION + t.key, System.currentTimeMillis())
                .putInt(KEY_CHAT + t.key, CHAT_USED).apply();
    }

    /**
     * How far the chat of this session has come. Only a chat that was really used is looked for in the AI
     * app's list later: if the image never went out, the newest chat there is an older one of the user's.
     */
    public static final int CHAT_WAITING = 0, CHAT_EMPTY = 1, CHAT_USED = 2;

    public static int chatState(Context c, AiTarget t) {
        return prefs(c).getInt(KEY_CHAT + t.key, CHAT_USED);
    }

    public static void setChatState(Context c, AiTarget t, int state) {
        prefs(c).edit().putInt(KEY_CHAT + t.key, state).apply();
    }

    public static void endSession(Context c, AiTarget t) {
        prefs(c).edit().remove(KEY_SESSION + t.key).apply();
    }
}
