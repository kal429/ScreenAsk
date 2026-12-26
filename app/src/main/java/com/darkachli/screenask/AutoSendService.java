package com.darkachli.screenask;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Log;
import android.widget.Toast;

import android.text.format.DateFormat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Date;
import java.util.Locale;

/**
 * Accessibility service with two jobs:
 * 1. Trigger: the "Ask AI" tab (or the Quick Settings tile) takes a screenshot and
 *    shows ScreenAsk on top of the current screen.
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

    static boolean isRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        running = true;
        instance = this;
        getSoftKeyboardController().setShowMode(SHOW_MODE_AUTO); // never start with the keyboard blocked
        startHandle();
        UpdateCheck.schedule(this);
        SetupActivity.serviceStarted(this);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        running = false;
        instance = null;
        stopHandle();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        running = false;
        instance = null;
        handler.removeCallbacks(step);
        stopHandle();
        super.onDestroy();
    }

    // ---------- Trigger ----------

    private static volatile AutoSendService instance;

    private final Runnable keyboardBack = () -> getSoftKeyboardController().setShowMode(SHOW_MODE_AUTO);

    /**
     * While auto-send works in the AI app, the keyboard stays closed: pasting focuses the message box,
     * and Claude focuses it again after sending, which would pop the keyboard up.
     */
    private void keyboardOff() {
        handler.removeCallbacks(keyboardBack);
        getSoftKeyboardController().setShowMode(SHOW_MODE_HIDDEN);
        // Safety net: never leave the keyboard off if a send ends without us noticing.
        handler.postDelayed(keyboardBack, Pending.ASK_LIFETIME_MS + 5000);
    }

    /** Called right when an auto-send starts, before the AI app opens, so its keyboard never appears. */
    static void beginAutoSend() {
        AutoSendService s = instance;
        Pending p = Pending.get();
        if (s == null || p == null) return;
        if (!p.opened || p.needsPaste) s.schedule(700); // an app that is already in front may send no event
        if (!p.pressSend && !p.needsPaste) return; // pasting needs the message box, which a keyboard can cover
        p.keyboardOff = true;
        s.keyboardOff();
    }

    /** Ends the current send; the keyboard is allowed again a moment later, once the app has settled. */
    private void finishPending(Pending p, AccessibilityNodeInfo field) {
        Pending.clear();
        if (p != null && p.needsPaste && p.pasted && !p.pasteLost) Dispatcher.clearClipboard(this);
        if (p != null && p.keyboardOff) {
            // After a send the keyboard should stay away; otherwise the user is about to write.
            if (p.pressSend && field != null) field.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS);
            handler.removeCallbacks(keyboardBack);
            handler.postDelayed(keyboardBack, p.pressSend ? 3000 : 300);
        }
    }

    /** Called by the Quick Settings tile. Returns false when the service is not running. */
    @SuppressWarnings("deprecation")
    static boolean captureFromTile() {
        AutoSendService s = instance;
        if (s == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= 31) s.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        else s.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); // the same on Android 11
        s.handler.postDelayed(s::capture, 600); // let the panel close first
        return true;
    }

    private void capture() {
        if (CaptureActivity.isShowing()) {
            CaptureActivity.closeIfShowing();
            return;
        }
        takeShot(this::openFull);
    }

    /** Opens the full ScreenAsk screen (box selection and message box) with this screenshot. */
    private void openFull(Bitmap bmp) {
        CaptureActivity.put(bmp);
        Intent i = new Intent(this, CaptureActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        startActivity(i, CaptureActivity.launchOptions(this));
    }

    /** Sends the whole screen straight to one AI app (the handle's drag gesture). */
    private void quickSend(AiTarget t, Bitmap bmp) {
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            android.net.Uri uri = null;
            try {
                uri = ShotProvider.uriFor(Dispatcher.save(app, bmp));
            } catch (Exception ignored) {
            }
            final android.net.Uri u = uri;
            handler.post(() -> {
                if (u == null) {
                    Toast.makeText(this, R.string.t_error, Toast.LENGTH_LONG).show();
                    return;
                }
                int r = Dispatcher.send(this, t, u, false, "");
                if (r == Dispatcher.APP_MISSING) {
                    Toast.makeText(this, getString(R.string.t_app_missing, t.label), Toast.LENGTH_LONG).show();
                } else if (r == Dispatcher.SAME_COPIED) {
                    Toast.makeText(this, R.string.t_copied, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, getString(Store.autoSend(this) ? R.string.t_quick_sent : R.string.t_quick_attached,
                            t.label), Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    /** The handle's Translate choice: translate the screen in place, or send it to the translation AI. */
    private void quickTranslate(Bitmap bmp) {
        if (Store.translateMode(this).equals("device")) {
            TranslateActivity.open(this, bmp, null);
            return;
        }
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            android.net.Uri uri = null;
            try {
                uri = ShotProvider.uriFor(Dispatcher.save(app, bmp));
            } catch (Exception ignored) {
            }
            final android.net.Uri u = uri;
            handler.post(() -> {
                if (u == null) {
                    Toast.makeText(this, R.string.t_error, Toast.LENGTH_LONG).show();
                    return;
                }
                AiTarget t = AiTarget.fromKey(Store.translateAi(this));
                if (Dispatcher.translate(this, u) == Dispatcher.APP_MISSING) {
                    Toast.makeText(this, getString(R.string.t_app_missing, t.label), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, getString(R.string.t_translating, t.label), Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    /** The apps that were on the screen at the last screenshot, the top one first. Empty for the home screen. */
    private static volatile List<String> appsOnScreen = new ArrayList<>();

    static String appInFront() {
        List<String> apps = appsOnScreen;
        return running && !apps.isEmpty() ? apps.get(0) : null;
    }

    static boolean onScreen(String pkg) {
        return running && appsOnScreen.contains(pkg);
    }

    /**
     * Android keeps a copy of the windows for this service and only renews it on events, which the service
     * gets from the AI apps alone: without this, the home screen is still listed after another app has opened.
     */
    private void forgetOldWindows() {
        windowsAt = android.os.SystemClock.elapsedRealtime();
        if (android.os.Build.VERSION.SDK_INT >= 33) clearCache();
        else setServiceInfo(getServiceInfo()); // also empties the copy
    }

    private long windowsAt; // when that was last done

    private List<String> findApps() {
        List<String> apps = new ArrayList<>();
        forgetOldWindows();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo launcher = getPackageManager().resolveActivity(home, 0);
        String homePkg = launcher == null || launcher.activityInfo == null ? "" : launcher.activityInfo.packageName;
        for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) { // the top one comes first
            if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo r = w.getRoot();
            String pkg = r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
            if (pkg.isEmpty() || pkg.equals(getPackageName())) continue; // the calculator over the app
            if (pkg.equals(homePkg)) break;
            // Parts of the system, such as the split screen's divider, are not apps that can be opened.
            if (!apps.contains(pkg) && getPackageManager().getLaunchIntentForPackage(pkg) != null) apps.add(pkg);
        }
        Log.d(TAG, "on screen: " + apps);
        return apps;
    }

    /** Takes a screenshot without ScreenAsk's own handle in it. */
    private void takeShot(java.util.function.Consumer<Bitmap> done) {
        appsOnScreen = findApps();
        // The regular check below would bring the tab back just before the picture is taken.
        handler.removeCallbacks(keyboardWatch);
        if (quick != null) quick.setVisible(false);
        handler.postDelayed(() -> takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                HardwareBuffer buffer = result.getHardwareBuffer();
                Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                Bitmap bmp = hw == null ? null : hw.copy(Bitmap.Config.ARGB_8888, false);
                buffer.close();
                shotDone();
                if (bmp != null) done.accept(bmp);
            }

            @Override
            public void onFailure(int errorCode) {
                shotDone();
                Toast.makeText(AutoSendService.this, getString(R.string.t_capture_failed, errorCode), Toast.LENGTH_LONG).show();
            }
        }), quick != null ? 120 : 0);
    }

    private void shotDone() {
        if (quick == null) return;
        quick.setVisible(true);
        handler.removeCallbacks(keyboardWatch);
        handler.postDelayed(keyboardWatch, 800);
    }

    // ---------- Quick handle ----------

    private QuickHandle quick;

    private boolean lastIme;
    private long cleanedAt;

    private final Runnable keyboardWatch = new Runnable() {
        @Override
        public void run() {
            if (quick == null) return;
            android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
            if (pm != null && !pm.isInteractive()) { // no work while the screen is off: its coming on starts this again
                quick.setVisible(false);
                return;
            }
            // The bottom handle would sit on the keyboard's space bar: hide it while a keyboard is open.
            boolean ime = false;
            // Android tells the service only about the AI apps, so its own copy of the window list goes stale. Before
            // Android 13 renewing it makes the system set the whole service up again: less often there.
            long now = android.os.SystemClock.elapsedRealtime();
            // But a tab at the bottom has to get out of a keyboard's way soon.
            long often = android.os.Build.VERSION.SDK_INT >= 33 ? 0 : quick.isBottom() ? 700 : 4000;
            if (Pending.get() == null && now - windowsAt >= often) forgetOldWindows();
            // Screenshots are promised to be gone within the hour, also when no new one is taken.
            if (cleanedAt == 0 || now - cleanedAt > 10 * 60 * 1000) {
                cleanedAt = now;
                final android.content.Context app = getApplicationContext();
                new Thread(() -> Dispatcher.deleteOld(app)).start();
            }
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = getWindows();
            if (quick.isBottom()) {
                for (android.view.accessibility.AccessibilityWindowInfo w : windows) {
                    if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        // The keyboard window can exist while hidden (e.g. a minimized pop-up keeps focus),
                        // so only count it when its keys are actually on screen.
                        AccessibilityNodeInfo r = w.getRoot();
                        android.graphics.Rect b = new android.graphics.Rect();
                        if (r != null) r.getBoundsInScreen(b);
                        if (r != null && r.isVisibleToUser() && b.height() > 0 && r.getChildCount() > 0) {
                            ime = true;
                            break;
                        }
                    }
                }
            }
            quick.tick(ime, CaptureActivity.isShowing() || locked(), fullScreen(windows));
            if (ime != lastIme) {
                lastIme = ime;
                Log.d(TAG, "keyboard on screen=" + ime);
            }
            handler.postDelayed(this, 800);
        }
    };

    /** The tab has no place on the lock screen. */
    private boolean locked() {
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        return km != null && km.isKeyguardLocked();
    }

    /** The check above rests while the screen is off, so look at once when it goes off or comes on. */
    private final android.content.BroadcastReceiver screenWatch = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            if (quick == null) return;
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) quick.setVisible(false);
            handler.removeCallbacks(keyboardWatch);
            handler.post(keyboardWatch);
        }
    };

    /**
     * True while the app in front is full screen (a video, a game): the status bar's window is gone from the
     * top of the screen. Also true while the notification shade is pulled down.
     */
    private boolean fullScreen(java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows) {
        if (windows == null || windows.isEmpty()) return false;
        int[] s = quick.screenSize();
        boolean app = false;
        android.graphics.Rect b = new android.graphics.Rect();
        for (android.view.accessibility.AccessibilityWindowInfo w : windows) {
            if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) app = true;
            if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) continue;
            w.getBoundsInScreen(b);
            if (b.top <= 0 && b.height() > 0 && b.height() < s[1] / 4 && b.width() >= s[0] / 2) return false;
        }
        return app;
    }

    /** Applies the handle settings (called from the settings screen). */
    static void refreshHandle() {
        AutoSendService s = instance;
        if (s != null && s.quick != null) s.quick.update();
    }

    private void startHandle() {
        quick = new QuickHandle(this, new QuickHandle.Callbacks() {
            @Override
            public void openFull() {
                takeShot(AutoSendService.this::openFull);
            }

            @Override
            public void quickSend(AiTarget t) {
                takeShot(b -> AutoSendService.this.quickSend(t, b));
            }

            @Override
            public void translate() {
                takeShot(b -> AutoSendService.this.quickTranslate(b));
            }

            @Override
            public void calculator() {
                CalculatorActivity.open(AutoSendService.this);
            }
        });
        quick.update();
        handler.post(keyboardWatch);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screenWatch, f); // sent by Android itself only
    }

    private void stopHandle() {
        handler.removeCallbacks(keyboardWatch);
        if (quick != null) {
            unregisterReceiver(screenWatch);
            quick.remove();
        }
        quick = null;
    }

    // ---------- Auto-send ----------

    /** Claude's share sheet: title and its "New session" row. */
    private static final String[] SHEET_TITLES = {"send to", "إرسال إلى", "ارسال الى", "إرسال الى"};
    private static final String[] NEW_SESSION_LABELS = {"new session", "جلسة جديدة"};

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        Pending p = Pending.get();
        if (event.getPackageName() == null) return;
        watchChat(event.getPackageName());
        if (p == null) return;
        if (!p.ownsPackage(event.getPackageName())) return;
        Log.v(TAG, "event " + AccessibilityEvent.eventTypeToString(event.getEventType()));
        schedule(350);
    }

    private long chatLookedAt;

    /** After a new chat was started: notes when it has been used, so that it can be found again later. */
    private void watchChat(CharSequence pkg) {
        for (AiTarget t : AiTarget.values()) {
            if (t == AiTarget.GEMINI || !t.ownsPackage(pkg) || !Store.sessionActive(this, t)) continue;
            int state = Store.chatState(this, t);
            long now = android.os.SystemClock.elapsedRealtime();
            if (state == Store.CHAT_USED || now - chatLookedAt < 500) return;
            chatLookedAt = now;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null || !t.ownsPackage(root.getPackageName())) return;
            int chat = chatOnScreen(root);
            if (state == Store.CHAT_WAITING && chat == EMPTY_CHAT) Store.setChatState(this, t, Store.CHAT_EMPTY);
            if (state == Store.CHAT_EMPTY && chat == OPEN_CHAT) Store.setChatState(this, t, Store.CHAT_USED);
            return;
        }
    }

    private static final int NO_CHAT = 0, EMPTY_CHAT = 1, OPEN_CHAT = 2;
    private static final String[] UPGRADE_WORDS = {"plus", "upgrade", "ترقية"};

    /**
     * Whether Claude or ChatGPT shows a new chat or one with messages, told in any language by the top bar: a new
     * chat has the menu and one more button there, an open chat has more (new chat, options). A switch in the bar is
     * the one for an incognito chat, which can only be chosen before a chat begins; a button for the season's
     * decoration may stand next to it.
     */
    private static int chatOnScreen(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo menu = findMenuButton(root);
        if (menu == null || findEditable(root) == null) return NO_CHAT;
        android.graphics.Rect bar = new android.graphics.Rect(), r = new android.graphics.Rect();
        menu.getBoundsInScreen(bar);
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        preorder(root, all);
        int buttons = 0;
        for (AccessibilityNodeInfo n : all) {
            if (!n.isClickable() || !n.isVisibleToUser() || n.isEditable()) continue;
            n.getBoundsInScreen(r);
            if (r.centerY() < bar.top || r.centerY() > bar.bottom || r.height() > bar.height() * 3 / 2) continue;
            if (n.isCheckable()) return EMPTY_CHAT;
            String label = norm(n.getText()) + " " + norm(n.getContentDescription());
            boolean offer = false;
            for (String w : UPGRADE_WORDS) if (label.contains(w)) offer = true;
            if (!offer) buttons++;
        }
        return buttons > 2 ? OPEN_CHAT : EMPTY_CHAT;
    }

    @Override
    public void onInterrupt() {
    }

    private void schedule(long delay) {
        handler.removeCallbacks(step);
        handler.postDelayed(step, delay);
    }

    static final String TAG = "ScreenAsk";

    private void attempt() {
        Pending p = Pending.peek();
        if (p == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        boolean inApp = root != null && p.ownsPackage(root.getPackageName());
        Log.d(TAG, "attempt age=" + p.age() + " root=" + (root == null ? "null" : root.getPackageName())
                + " picked=" + p.picked + " opened=" + p.opened + " pasted=" + p.pasted
                + " captioned=" + p.captioned + " pressSend=" + p.pressSend);
        if (p.expired()) {
            if (!p.reported) {
                p.reported = true;
                report(p, inApp ? root : null);
            }
            finishPending(p, null);
            return;
        }
        if (!inApp) {
            schedule(700);
            return;
        }
        if ((p.pressSend || p.needsPaste) && !p.keyboardOff) {
            p.keyboardOff = true;
            keyboardOff();
        }

        // 1. Claude's "Send to" sheet: tap New session, or the newest chat in the chosen project.
        if (!p.picked) {
            // Claude shows its "Send to" sheet, or puts the image straight into the chat box and only shows a small
            // "Send to" button: in a new chat, or in the chat that was left open.
            AccessibilityNodeInfo search = findSheetSearch(root);
            // The sheet of older versions is known by its words. "New session" alone also stands on Claude's Code page.
            boolean sheet = search != null || hasText(root, NEW_SESSION_LABELS) && hasText(root, SHEET_TITLES);
            AccessibilityNodeInfo newChat = search == null ? null : findNewChatRow(root, search);
            AccessibilityNodeInfo target = !sheet ? null
                    : p.pick == 2 ? findProjectChat(root, p.project)
                    : newChat != null ? newChat : findLabel(root, NEW_SESSION_LABELS);
            if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                p.picked = true;
                schedule(1500);
                return;
            }
            if (search != null && p.pick == 1 && p.sheetOpened && p.age() - p.sheetOpenedAt > 3000) {
                // Opened from the button, and no "New chat" in it: this was one already, with the image in its box.
                performGlobalAction(GLOBAL_ACTION_BACK); // closes the sheet
                p.picked = true;
                schedule(1000);
                return;
            }
            boolean oldChat = p.pick == 1 && p.age() > 1500 && chatOnScreen(root) == OPEN_CHAT;
            if (!sheet && (p.pick == 2 || oldChat) && !p.sheetOpened) {
                // A project chat was chosen, or this is not a new chat: open the sheet from the "Send to" button.
                AccessibilityNodeInfo chip = findLabel(root, SHEET_TITLES);
                if (chip != null && chip.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    p.sheetOpened = true;
                    p.sheetOpenedAt = p.age();
                    schedule(1200);
                    return;
                }
            }
            // No sheet: the image is already in a new chat; carry on once the message box is there. If the button cannot
            // be found, as in a language it is not known in here, the chat that is open has to do after a while.
            boolean mayStay = p.pick == 2 ? p.sheetOpened && p.age() > 6000 : !oldChat && !p.sheetOpened || p.age() > 6000;
            if (!sheet && p.age() > 2000 && (findEditable(root) != null || hasAttachment(root)) && mayStay) {
                p.picked = true;
            } else {
                schedule(700);
                return;
            }
        }

        // 1b. Gemini's launcher opens a new chat, and so do Claude and ChatGPT once their window has been
        // closed: open the newest chat in the sidebar.
        if (!p.opened) {
            if (p.openStartedAt == 0) p.openStartedAt = p.age();
            if (p.target != AiTarget.GEMINI && !p.drawerTried) {
                int chat = chatOnScreen(root);
                Log.d(TAG, "chat on screen: " + chat);
                if (chat == OPEN_CHAT) { // it was left open: stay there
                    p.opened = true;
                    schedule(100);
                    return;
                }
                if (chat == EMPTY_CHAT && p.emptySince == 0) p.emptySince = p.age();
                boolean empty = chat == EMPTY_CHAT && p.age() - p.emptySince >= 700; // not just while it opens
                if (!empty) {
                    if (p.age() - p.openStartedAt >= 8000) p.opened = true;
                    schedule(350);
                    return;
                }
                p.openStartedAt = p.age();
            }
            AccessibilityNodeInfo latest = findLatestChat(root, p.target == AiTarget.GEMINI);
            if (latest != null && latest.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                p.opened = true;
                schedule(1500);
                return;
            }
            if (!p.drawerTried) {
                AccessibilityNodeInfo menu = findMenuButton(root);
                if (menu != null && menu.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    p.drawerTried = true;
                    schedule(1000);
                    return;
                }
            }
            if (p.age() - p.openStartedAt < 6000) {
                schedule(700);
                return;
            }
            p.opened = true; // could not find the list: carry on in the chat that is open
            if (p.target != AiTarget.GEMINI && p.drawerTried) {
                performGlobalAction(GLOBAL_ACTION_BACK); // closes the sidebar again
                schedule(800);
                return;
            }
        }

        AccessibilityNodeInfo field = findEditable(root);

        // 2. Same chat: paste the copied image into the message box.
        if (p.needsPaste && !p.pasted) {
            if (field == null) {
                schedule(700);
                return;
            }
            p.attachedBefore = attachments(root);
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            field.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            p.pasted = true;
            p.pastedAt = p.age();
            schedule(700);
            return;
        }
        // Give the app time to attach the image: until it shows, or a few seconds if it cannot be told.
        if (p.needsPaste && !p.attached) {
            String now = attachments(root);
            p.attached = !now.isEmpty() && !now.equals(p.attachedBefore);
            if (!p.attached && p.age() - p.pastedAt < 4000) {
                schedule(500);
                return;
            }
            Log.d(TAG, "attached=" + p.attached + " after " + (p.age() - p.pastedAt));
            if (!p.attached) p.pasteLost = true; // keep the image in the clipboard for the user
            p.attached = true;
        }

        // 3. Caption: type it unless the app already put it in the box.
        if (!p.captioned) {
            if (field == null) {
                schedule(700);
                return;
            }
            CharSequence now = field.getText();
            if (now == null || !now.toString().contains(p.caption)) {
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, p.caption);
                field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            }
            p.captioned = true;
            schedule(600);
            return;
        }

        if (!p.pressSend) {
            if (p.needsPaste && !hasAttachment(root)) {
                p.pasteLost = true; // leave the image in the clipboard and say how to paste it
                Toast.makeText(this, R.string.t_copied, Toast.LENGTH_LONG).show();
            }
            finishPending(p, field);
            return;
        }

        // 4. Press Send (it is often disabled while the image uploads).
        AccessibilityNodeInfo send = field == null ? null : findSend(root); // only on a chat screen
        Log.d(TAG, "send field=" + (field != null) + " button=" + (send == null ? "none"
                : send.getContentDescription() + "/" + send.getViewIdResourceName() + " enabled=" + send.isEnabled()));
        if (p.sendTries > 0 && (send == null || !hasAttachment(root))) {
            // The Send button is gone (the app is answering) or the box is empty: the message went out.
            Log.d(TAG, "sent after " + p.sendTries + " tries");
            Store.setChatState(this, p.target, Store.CHAT_USED);
            finishPending(p, field);
            return;
        }
        if (send != null && send.isEnabled() && send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            p.sendTries++;
            Log.d(TAG, "send clicked, try " + p.sendTries);
            if (p.sendTries >= 8 || !hasAttachment(root) && p.sendTries > 1) {
                finishPending(p, field);
                return;
            }
            schedule(1500); // check that it went out; press again if the image is still in the box
            return;
        }
        schedule(700);
    }

    private static String clip(CharSequence s) {
        if (s == null) return "null";
        String t = s.toString().replace('\n', ' ');
        return t.length() <= 32 ? t : t.substring(0, 32) + "…";
    }

    /** Saves what was on screen when auto-send gave up, so the button can be matched next time. */
    private void report(Pending p, AccessibilityNodeInfo root) {
        String step = !p.picked ? "choose chat" : !p.opened ? "open latest chat" : (p.needsPaste && !p.pasted) ? "paste" : !p.captioned ? "caption" : "Send";
        StringBuilder sb = new StringBuilder();
        sb.append(p.label).append(" · ").append(step).append(" · ")
                .append(DateFormat.getTimeFormat(this).format(new Date())).append('\n');
        if (root == null) {
            sb.append("(the app was not on screen)");
        } else {
            int n = 0;
            ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
            queue.add(root);
            while (!queue.isEmpty() && n < 30) {
                AccessibilityNodeInfo x = queue.poll();
                if (x.isVisibleToUser() && (x.isClickable() || x.isEditable())) {
                    // Only what is needed to recognise a button: never the user's own typing, and short labels only,
                    // so no message or chat text from the AI app is kept on the device.
                    sb.append("• ").append(x.getClassName()).append(" | desc=").append(clip(x.getContentDescription()))
                            .append(" | text=").append(x.isEditable() ? "(typed text hidden)" : clip(x.getText()))
                            .append(" | id=").append(x.getViewIdResourceName())
                            .append(" | enabled=").append(x.isEnabled()).append('\n');
                    n++;
                }
                for (int i = 0; i < x.getChildCount(); i++) {
                    AccessibilityNodeInfo ch = x.getChild(i);
                    if (ch != null) queue.add(ch);
                }
            }
        }
        Store.setDiagnostics(this, sb.toString());
        if (p.needsPaste && !p.pasted && !p.pressSend) {
            Toast.makeText(this, R.string.t_copied, Toast.LENGTH_LONG).show();
        } else if (p.pressSend || p.pick == 2 && !p.picked) { // otherwise the image is in the box, and that was all to do
            Toast.makeText(this, getString(R.string.t_autosend_failed, p.label), Toast.LENGTH_LONG).show();
        }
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

    /** Headers above the chat history list in Gemini's sidebar. */
    private static final String[] HISTORY_HEADERS = {
            "الكل", "all", "recent", "recents", "chats", "الأخيرة", "المحادثات الأخيرة", "المحادثات", "الأحدث",
            "الدردشات", "الحديثة"
    };
    private static final String[] MENU_WORDS = {"menu", "drawer", "sidebar", "navigation", "القائمة", "الشريط الجانبي", "التنقل"};

    private static void preorder(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo ch = n.getChild(i);
            if (ch != null) preorder(ch, out);
        }
    }

    /** The first chat listed after the history header: the newest chat (not Claude's Code sessions). */
    private static AccessibilityNodeInfo findLatestChat(AccessibilityNodeInfo root, boolean gemini) {
        List<AccessibilityNodeInfo> order = new ArrayList<>();
        preorder(root, order);
        for (AccessibilityNodeInfo n : order) {
            String id = n.getViewIdResourceName();
            if (id != null && (id.equals("thread_item") || id.endsWith("/thread_item")) && n.isVisibleToUser() && n.isClickable()) return n;
        }
        boolean afterHeader = false;
        for (AccessibilityNodeInfo n : order) {
            if (!n.isVisibleToUser()) continue;
            String t = norm(n.getText());
            if (!afterHeader) {
                for (String h : HISTORY_HEADERS) {
                    // Claude also has a "Chats" button in its menu; its header cannot be pressed, Gemini's can.
                    if (t.equals(h) && (gemini || clickableSelfOrParent(n) == null)) afterHeader = true;
                }
                continue;
            }
            if (t.isEmpty() || norm(n.getContentDescription()).endsWith(", code")) continue;
            AccessibilityNodeInfo c = clickableSelfOrParent(n);
            if (c != null && !c.isEditable()) return c;
        }
        return null;
    }

    private static AccessibilityNodeInfo findMenuButton(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser()) {
                String d = norm(n.getContentDescription());
                boolean closing = d.contains("close") || d.contains("إغلاق") || d.contains("اغلاق");
                if (!closing) {
                    for (String w : MENU_WORDS) {
                        if (d.contains(w)) {
                            AccessibilityNodeInfo c = clickableSelfOrParent(n);
                            if (c != null) return c;
                        }
                    }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return null;
    }

    /** Labels that show an image is still waiting in the message box. */
    private static final String[] ATTACHMENT_WORDS = {
            "attached picture", "remove image attachment", "remove attachment", "attachment",
            "تم إرفاق", "إزالة المرفق", "المرفق"
    };

    private static boolean hasAttachment(AccessibilityNodeInfo root) {
        return !attachments(root).isEmpty();
    }

    /** The labels of the images in the message box, one after the other; empty if there are none. */
    private static String attachments(AccessibilityNodeInfo root) {
        StringBuilder found = new StringBuilder();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser()) {
                String d = norm(n.getContentDescription());
                if (!d.isEmpty() && !d.equals("قائمة المرفقات")) {
                    // Claude names the image on its remove button: "Remove screen_123.png", in any language.
                    if (d.indexOf("screen_") > 0 || d.startsWith("screen_") && !d.endsWith(".png")) {
                        found.append(d).append('\n');
                        continue;
                    }
                    for (String w : ATTACHMENT_WORDS) {
                        if (!d.contains(w)) continue;
                        found.append(d).append('\n');
                        break;
                    }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return found.toString();
    }

    private static AccessibilityNodeInfo clickableSelfOrParent(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        return c;
    }

    private static String norm(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static boolean hasText(AccessibilityNodeInfo root, String[] labels) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser()) {
                String t = norm(n.getText());
                for (String l : labels) if (t.equals(l)) return true;
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return false;
    }

    /** First visible node whose text or description equals one of the labels. */
    private static AccessibilityNodeInfo findLabel(AccessibilityNodeInfo root, String[] labels) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser()) {
                String t = norm(n.getText()), d = norm(n.getContentDescription());
                for (String l : labels) {
                    if (t.equals(l) || d.equals(l)) {
                        AccessibilityNodeInfo c = clickableSelfOrParent(n);
                        if (c != null) return c;
                    }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return null;
    }

    /**
     * The search box of the share sheet of Claude from December 2026, told in any language by its layout: the name
     * of the shared image stands just above it. Null if that sheet is not open.
     */
    private static AccessibilityNodeInfo findSheetSearch(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        preorder(root, all);
        android.graphics.Rect name = null, r = new android.graphics.Rect();
        for (AccessibilityNodeInfo n : all) {
            if (!n.isVisibleToUser()) continue;
            if (norm(n.getText()).startsWith("screen_")) { // the name Dispatcher gives the file
                name = new android.graphics.Rect();
                n.getBoundsInScreen(name);
            }
            if (!n.isEditable()) continue;
            n.getBoundsInScreen(r);
            return name != null && name.bottom <= r.top && r.top - name.bottom < r.height() * 2 ? n : null; // else a chat's message box
        }
        return null;
    }

    /**
     * The "New chat" row of that sheet: right under the search box and just as wide. Null if it is not there, as in
     * a new chat: then the user's own chats follow, a little further down, and none of them may be taken for it.
     */
    private static AccessibilityNodeInfo findNewChatRow(AccessibilityNodeInfo root, AccessibilityNodeInfo search) {
        android.graphics.Rect box = new android.graphics.Rect(), r = new android.graphics.Rect();
        search.getBoundsInScreen(box);
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        preorder(root, all);
        for (AccessibilityNodeInfo n : all) {
            if (!n.isVisibleToUser() || !n.isClickable() || n.isCheckable()) continue;
            n.getBoundsInScreen(r);
            if (r.top >= box.bottom && r.top - box.bottom < box.height() / 2 && r.width() > box.width() * 0.8f) return n;
        }
        return null;
    }

    /**
     * Claude's recent chats show "2 hours ago · Project name". The list is newest first,
     * so the first match is the newest chat in that project.
     */
    private static AccessibilityNodeInfo findProjectChat(AccessibilityNodeInfo root, String project) {
        String want = "· " + project.trim().toLowerCase(Locale.ROOT);
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser()) {
                String t = norm(n.getText()), d = norm(n.getContentDescription());
                if (t.endsWith(want) || d.contains(want)) {
                    AccessibilityNodeInfo c = clickableSelfOrParent(n);
                    if (c != null) return c;
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo findSend(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo loose = null;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo n = queue.poll();
            if (n.isVisibleToUser() && !n.isEditable()) {
                int m = sendMatch(n);
                if (m > 0) {
                    AccessibilityNodeInfo c = clickableSelfOrParent(n);
                    if (c != null) {
                        if (m == 2) return c;
                        if (loose == null) loose = c;
                    }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) queue.add(ch);
            }
        }
        return loose;
    }

    /** 2 = exact Send label, 1 = looser match (description starting with "send", or a view id with "send"), 0 = no. */
    private static int sendMatch(AccessibilityNodeInfo n) {
        String d = norm(n.getContentDescription()), t = norm(n.getText());
        for (String l : SEND_LABELS) if (d.equals(l) || t.equals(l)) return 2;
        if (d.length() <= 24 && (d.startsWith("send") || d.startsWith("إرسال") || d.startsWith("ارسال"))
                && !d.contains("feedback") && !d.startsWith("send to")) return 1;
        String id = n.getViewIdResourceName();
        if (id != null) {
            String i = id.toLowerCase(Locale.ROOT);
            int slash = i.indexOf(":id/");
            if (slash >= 0) i = i.substring(slash + 4);
            if ((i.contains("send") || i.contains("submit")) && !i.contains("feedback")) return 1;
        }
        return 0;
    }
}
