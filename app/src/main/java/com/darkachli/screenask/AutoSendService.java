package com.darkachli.screenask;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Optional. Right after a send, pastes the screenshot into the message box
 * and presses Send in the AI app. It does nothing unless a send is pending,
 * and a pending send expires after a few seconds.
 */
public class AutoSendService extends AccessibilityService {

    private static volatile boolean running;

    private static final String[] SEND_LABELS = {
            "send", "send message", "send prompt", "submit",
            "إرسال", "ارسال", "إرسال الرسالة", "ارسال الرسالة"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable step = this::attempt;

    static boolean isRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        running = true;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        running = false;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(step);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        Pending p = Pending.get();
        if (p == null || event.getPackageName() == null) return;
        if (!p.pkg.contentEquals(event.getPackageName())) return;
        schedule(350);
    }

    @Override
    public void onInterrupt() {
    }

    private void schedule(long delay) {
        handler.removeCallbacks(step);
        handler.postDelayed(step, delay);
    }

    private void attempt() {
        Pending p = Pending.get();
        if (p == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !p.pkg.contentEquals(root.getPackageName())) {
            schedule(700);
            return;
        }
        if (p.needsPaste && !p.pasted) {
            AccessibilityNodeInfo field = findEditable(root);
            if (field == null) {
                schedule(700);
                return;
            }
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            field.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            p.pasted = true;
            schedule(1500); // give the app time to attach the image
            return;
        }
        AccessibilityNodeInfo send = findSend(root);
        if (send != null && send.isEnabled() && send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Pending.clear();
            return;
        }
        schedule(700); // the button is often disabled while the image uploads
    }

    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isEditable() && n.isVisibleToUser()) return n;
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo findSend(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser() && (isSendLabel(n.getContentDescription()) || isSendLabel(n.getText()))) {
                AccessibilityNodeInfo c = n;
                while (c != null && !c.isClickable()) c = c.getParent();
                if (c != null) return c;
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return null;
    }

    private static boolean isSendLabel(CharSequence cs) {
        if (cs == null) return false;
        String s = cs.toString().trim().toLowerCase(Locale.ROOT);
        for (String l : SEND_LABELS) if (s.equals(l)) return true;
        return false;
    }
}
