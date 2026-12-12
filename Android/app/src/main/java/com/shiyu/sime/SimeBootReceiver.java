package com.shiyu.sime;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

/**
 * ROM integration helper — boot-time default IME promotion.
 *
 * <p>This used to run synchronously from {@code Application.onCreate()}. That meant
 * changing {@link Settings.Secure#DEFAULT_INPUT_METHOD} while the IME service
 * process was being bound in response to the user tapping a text field, which
 * could tear down the just-created input connection. Symptom: the first key
 * press after the keyboard appears is ignored and the user has to tap the
 * field again.
 *
 * <p>Doing the promotion at boot time (before any user input) removes that race.
 * The IME process itself now never touches secure settings at startup.
 */
public class SimeBootReceiver extends BroadcastReceiver {

    private static final String TAG = "SimeIME";
    private static final String IME_ID = "com.shiyu.sime/.SimeService";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        promote(context);
    }

    private void promote(Context context) {
        if (!isSystemApp(context)) {
            Log.d(TAG, "Not a system app; skip auto default-IME promotion.");
            return;
        }
        try {
            ComponentName cn = new ComponentName(context, SimeService.class);
            ServiceInfo si = context.getPackageManager().getServiceInfo(cn, 0);
            if (si == null) {
                Log.w(TAG, "SimeService not found; cannot promote to default IME.");
                return;
            }

            String enabled = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.ENABLED_INPUT_METHODS);
            if (TextUtils.isEmpty(enabled) || !enabled.contains("com.shiyu.sime/")) {
                String newValue = TextUtils.isEmpty(enabled)
                        ? IME_ID
                        : enabled + ":" + IME_ID;
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ENABLED_INPUT_METHODS, newValue);
            }

            String current = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (isUnsetOrStockIme(current)) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.DEFAULT_INPUT_METHOD, IME_ID);
                Log.i(TAG, "Promoted Sime to default IME at boot (system ROM build).");
            } else {
                Log.i(TAG, "Default IME already set to " + current + "; keep user choice.");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Auto default-IME promotion skipped: " + t.getMessage());
        }
    }

    private static boolean isUnsetOrStockIme(String ime) {
        if (TextUtils.isEmpty(ime)) return true;
        return ime.startsWith("com.android.inputmethod.latin/")
                || ime.startsWith("com.google.android.inputmethod.latin/")
                || ime.startsWith("com.android.inputmethod.pinyin/");
    }

    private static boolean isSystemApp(Context context) {
        try {
            ApplicationInfo ai = context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
