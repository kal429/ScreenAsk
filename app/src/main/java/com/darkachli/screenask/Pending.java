package com.darkachli.screenask;

import android.os.SystemClock;

/**
 * One send that the auto-send service should finish (paste, then press Send).
 * It expires after a short time so the service never acts later by surprise.
 */
final class Pending {
    static final long LIFETIME_MS = 25_000;

    private static volatile Pending current;

    final String pkg;
    final boolean needsPaste;
    final long createdAt = SystemClock.elapsedRealtime();
    boolean pasted;

    private Pending(String pkg, boolean needsPaste) {
        this.pkg = pkg;
        this.needsPaste = needsPaste;
    }

    static void set(String pkg, boolean needsPaste) {
        current = new Pending(pkg, needsPaste);
    }

    static Pending get() {
        Pending p = current;
        if (p != null && SystemClock.elapsedRealtime() - p.createdAt > LIFETIME_MS) {
            current = null;
            return null;
        }
        return p;
    }

    static void clear() {
        current = null;
    }
}
