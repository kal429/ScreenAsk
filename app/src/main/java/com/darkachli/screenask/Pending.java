package com.darkachli.screenask;

import android.os.SystemClock;

/**
 * One send that the accessibility service should finish inside the AI app:
 * pick the destination in Claude's "Send to" sheet, paste the image, type the caption, press Send.
 * It expires after a short time so the service never acts later by surprise.
 */
final class Pending {
    static final long LIFETIME_MS = 40_000;
    static final long ASK_LIFETIME_MS = 90_000; // the user picks the chat in Claude's sheet first

    private static volatile Pending current;

    final String pkg;
    final AiTarget target;
    final String label;
    final boolean needsPaste;
    final boolean pressSend;
    final String caption;
    /** Claude only: 0 = nothing to pick, 1 = tap "New session", 2 = tap newest chat in {@link #project}. */
    final int pick;
    final String project;
    final long lifetime;
    /** The app may open on a new chat (Gemini always does): if so, open the newest chat in the sidebar first. */
    final boolean openLatest;
    final long createdAt = SystemClock.elapsedRealtime();

    boolean picked;
    boolean opened;
    boolean drawerTried;
    long openStartedAt;
    long emptySince;
    boolean pasted;
    long pastedAt;
    /** The images in the message box before pasting, and whether another one has appeared since. */
    String attachedBefore = "";
    boolean attached;
    boolean pasteLost;
    int sendTries;
    boolean keyboardOff;
    boolean sheetOpened;
    long sheetOpenedAt;
    boolean captioned;
    boolean reported;

    private Pending(AiTarget target, String pkg, String label, boolean needsPaste, boolean pressSend, String caption,
                    int pick, String project, long lifetime, boolean openLatest) {
        this.target = target;
        this.pkg = pkg;
        this.label = label;
        this.needsPaste = needsPaste;
        this.pressSend = pressSend;
        this.caption = caption == null ? "" : caption.trim();
        this.pick = pick;
        this.project = project == null ? "" : project.trim();
        this.lifetime = lifetime;
        this.openLatest = openLatest;
        this.opened = !openLatest;
        this.picked = pick == 0;
        this.captioned = this.caption.isEmpty();
    }

    static void set(AiTarget t, boolean needsPaste, boolean pressSend, String caption, int pick, String project, long lifetime) {
        set(t, needsPaste, pressSend, caption, pick, project, lifetime, false);
    }

    static void set(AiTarget t, boolean needsPaste, boolean pressSend, String caption, int pick, String project,
                    long lifetime, boolean openLatest) {
        current = new Pending(t, t.pkg, t.label, needsPaste, pressSend, caption, pick, project, lifetime, openLatest);
    }

    /** The current send, even if it has just expired (check {@link #expired()}). */
    static Pending peek() {
        return current;
    }

    static Pending get() {
        Pending p = current;
        if (p != null && p.expired()) return null;
        return p;
    }

    long age() {
        return SystemClock.elapsedRealtime() - createdAt;
    }

    boolean expired() {
        return age() > lifetime;
    }

    boolean done() {
        return picked && opened && (!needsPaste || pasted) && captioned && !pressSend;
    }

    boolean ownsPackage(CharSequence p) {
        return target.ownsPackage(p);
    }

    static void clear() {
        current = null;
    }
}
