package com.darkachli.screenask;

import android.content.Intent;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/**
 * Android requires an assistant app to name a speech recognizer.
 * ScreenAsk has no voice features, so this one only reports that it is unavailable.
 */
public class StubRecognitionService extends RecognitionService {
    @Override
    protected void onStartListening(Intent intent, Callback callback) {
        try {
            callback.error(SpeechRecognizer.ERROR_CLIENT);
        } catch (RemoteException ignored) {
        }
    }

    @Override
    protected void onCancel(Callback callback) {
    }

    @Override
    protected void onStopListening(Callback callback) {
    }
}
