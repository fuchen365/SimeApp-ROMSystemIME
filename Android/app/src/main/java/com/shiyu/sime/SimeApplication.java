package com.shiyu.sime;

import android.app.Application;
import android.util.Log;

/**
 * Application entry point.
 *
 * <p>Default-IME promotion was moved out of here into {@link SimeBootReceiver}
 * so that the IME process never changes Settings.Secure while it is being
 * bound to a text field. Changing the default IME during binding could drop
 * the first key press after the keyboard appears.
 */
public class SimeApplication extends Application {

    private static final String TAG = "SimeIME";

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "SimeApplication onCreate (no startup setting changes).");
    }
}
