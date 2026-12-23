package com.darkachli.screenask;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Real split screen: the app the user is in on one half, the AI app on the other. Android only splits
 * the screen when an app that is on it asks for another one next to itself, so this invisible screen
 * opens for a moment. It asks for the user's app next to itself, which splits the screen, then opens
 * the AI app in its own half and closes once that has appeared.
 *
 * The user's app has to come first: asked for while the screen is already split, Chrome opens a new
 * window instead of the page the user was on.
 */
public class SplitActivity extends Activity {

    private static final String TAG = "ScreenAsk";
    private static final String AI = "ai", BESIDE = "beside";
    private static final String SIDE_KEY = "android:activity.enterSplitSideWithAdjacentFlag";
    private static final int SIDE_LEFT = 3, SIDE_RIGHT = 4;

    /** Android merges two openings that overlap, and then the second app is lost: leave a gap between them. */
    private static final long SETTLE_MS = 350;
    /** The screen takes about 0.7 s to split; the AI app is opened after that. */
    private static final long SPLIT_MS = 900;
    /** If the AI app still does not cover this screen by then, it is opened once more. */
    private static final long RETRY_MS = 2500;
    private static final int NO_SPLIT_MS = 2000, GIVE_UP_MS = 9000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean askedApp, askedAi;

    /** ai: opens the AI app. beside: the package of the app on the screen now. */
    static void open(Context c, Intent ai, String beside) {
        Intent i = new Intent(c, SplitActivity.class)
                .putExtra(AI, ai)
                .putExtra(BESIDE, beside)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        c.startActivity(i, Dispatcher.withWindowingMode(android.app.ActivityOptions.makeBasic(), 1));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        handler.postDelayed(this::finish, GIVE_UP_MS);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || askedApp) return;
        askedApp = true;
        handler.postDelayed(this::openApp, SETTLE_MS);
    }

    private void openApp() {
        Intent app = getPackageManager().getLaunchIntentForPackage(String.valueOf(getIntent().getStringExtra(BESIDE)));
        if (app == null) {
            openAi();
            return;
        }
        // Samsung lets an app say on which side the other one opens; other makers ignore it.
        Bundle options = android.app.ActivityOptions.makeBasic().toBundle();
        if (options == null) options = new Bundle();
        options.putInt(SIDE_KEY, Store.aiOnRight(this) ? SIDE_LEFT : SIDE_RIGHT);
        startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT), options);
        waitForSplit(0);
    }

    /** An app that cannot share the screen just comes to the front: then the AI app opens over it. */
    private void waitForSplit(int waited) {
        boolean split = isInMultiWindowMode();
        if (!split && waited < NO_SPLIT_MS) {
            handler.postDelayed(() -> waitForSplit(waited + 100), 100);
            return;
        }
        Log.d(TAG, "split screen: " + split + " after " + waited + " ms");
        handler.postDelayed(this::openAi, split ? SPLIT_MS : SETTLE_MS);
    }

    private void openAi() {
        if (!askedAi) handler.postDelayed(this::openAi, RETRY_MS); // onStop comes first when all is well
        else Log.d(TAG, "split screen: the AI app did not appear, opening it again");
        askedAi = true;
        Intent ai = getIntent().getParcelableExtra(AI);
        try {
            if (ai != null) startActivity(ai.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else finish();
        } catch (ActivityNotFoundException e) {
            finish();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (askedAi) finish(); // the AI app covers this half now
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
