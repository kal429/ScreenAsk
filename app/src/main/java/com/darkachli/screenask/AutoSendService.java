package com.darkachli.screenask;

import android.accessibilityservice.AccessibilityButtonController;
import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Accessibility service with two jobs:
 * 1. Trigger: the floating accessibility button (or accessibility shortcut) takes a
 *    screenshot and shows ScreenAsk on top of the current screen.
 * 2. Auto-send: right after a send, pastes the image and presses Send in the AI app.
 *    It does nothing unless a send is pending, and a pending send expires in seconds.
 */
public class AutoSendService extends AccessibilityService {

    private static volatile boolean running;

    private static final String[] SEND_LABELS = {
            "send", "send message", "send prompt", "submit",
            "إرسال", "ارسال", "إرسال الرسالة", "ارسال الرسالة"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable step = this::attempt;

    private WindowManager wm;
    private OverlayUi overlay;
    private boolean overlayShown;

    private final AccessibilityButtonController.AccessibilityButtonCallback buttonCallback =
            new AccessibilityButtonController.AccessibilityButtonCallback() {
                @Override
                public void onClicked(AccessibilityButtonController controller) {
                    capture();
                }
            };

    static boolean isRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        running = true;
        wm = getSystemService(WindowManager.class);
        getAccessibilityButtonController().registerAccessibilityButtonCallback(buttonCallback);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        running = false;
        getAccessibilityButtonController().unregisterAccessibilityButtonCallback(buttonCallback);
        hideOverlay();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(step);
        hideOverlay();
        super.onDestroy();
    }

    // ---------- Trigger ----------

    private void capture() {
        if (overlayShown) {
            hideOverlay();
            return;
        }
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                HardwareBuffer buffer = result.getHardwareBuffer();
                Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                Bitmap bmp = hw == null ? null : hw.copy(Bitmap.Config.ARGB_8888, false);
                buffer.close();
                showOverlay(bmp);
            }

            @Override
            public void onFailure(int errorCode) {
                Toast.makeText(AutoSendService.this, getString(R.string.t_capture_failed, errorCode), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showOverlay(Bitmap bmp) {
        if (overlay == null) {
            overlay = new OverlayUi(this, this::hideOverlay);
            overlay.root.setFocusableInTouchMode(true);
            overlay.root.setOnKeyListener((v, code, e) -> {
                if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    hideOverlay();
                    return true;
                }
                return false;
            });
        }
        overlay.refresh();
        overlay.setBitmap(bmp);
        if (!overlayShown) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            wm.addView(overlay.root, lp);
            overlayShown = true;
            overlay.root.requestFocus();
        }
    }

    private void hideOverlay() {
        if (overlayShown && overlay != null) {
            wm.removeViewImmediate(overlay.root);
            overlay.clear();
        }
        overlayShown = false;
    }

    // ---------- Auto-send ----------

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
