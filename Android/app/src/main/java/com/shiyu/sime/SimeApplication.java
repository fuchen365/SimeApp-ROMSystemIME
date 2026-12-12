package com.shiyu.sime;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

/**
 * ROM integration helper.
 *
 * <p>When this APK is installed as a system app (typically in
 * {@code /system/priv-app/SimeApp} and signed with the platform key), it can
 * promote itself to the default input method on first boot without any
 * manual user setup. For ordinary user installs this is a no-op: Android
 * forbids a normal app from changing {@link Settings.Secure#DEFAULT_INPUT_METHOD},
 * so the user still uses the standard setup flow in {@link SettingsActivity}.
 */
public class SimeApplication extends Application {

    private static final String TAG = "SimeIME";
    private static final String IME_ID = "com.shiyu.sime/.SimeService";

    @Override
    public void onCreate() {
        super.onCreate();
        tryPromoteToDefaultIme();
    }

    private static boolean isUnsetOrStockIme(String ime) {
        if (TextUtils.isEmpty(ime)) return true;
        // Common factory-default keyboards that are safe to replace.
        return ime.startsWith("com.android.inputmethod.latin/")
                || ime.startsWith("com.google.android.inputmethod.latin/")
                || ime.startsWith("com.android.inputmethod.pinyin/");
    }

    private void tryPromoteToDefaultIme() {
        if (!isSystemApp(this)) {
            Log.d(TAG, "Not a system app; skip auto default-IME promotion.");
            return;
        }
        try {
            // 1) Make sure the IME service is a valid, exported IME component.
            ComponentName cn = new ComponentName(this, SimeService.class);
            ServiceInfo si = getPackageManager().getServiceInfo(cn, 0);
            if (si == null) {
                Log.w(TAG, "SimeService not found; cannot promote to default IME.");
                return;
            }

            // 2) Enable our own IME in enabled_input_methods.
            String enabled = Settings.Secure.getString(
                    getContentResolver(), Settings.Secure.ENABLED_INPUT_METHODS);
            if (TextUtils.isEmpty(enabled) || !enabled.contains("com.shiyu.sime/")) {
                String newValue = TextUtils.isEmpty(enabled)
                        ? IME_ID
                        : enabled + ":" + IME_ID;
                Settings.Secure.putString(getContentResolver(),
                        Settings.Secure.ENABLED_INPUT_METHODS, newValue);
            }

            // 3) Only take over when there is no explicit user choice yet,
            //    so we never override the user's own IME selection.
            //    Treat the stock AOSP / Google keyboards as "no real choice".
            String current = Settings.Secure.getString(
                    getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (isUnsetOrStockIme(current)) {
                Settings.Secure.putString(getContentResolver(),
                        Settings.Secure.DEFAULT_INPUT_METHOD, IME_ID);
                Log.i(TAG, "Promoted Sime to default IME (system ROM build).");
            } else {
                Log.i(TAG, "Default IME already set to " + current + "; keep user choice.");
            }
        } catch (Throwable t) {
            // WRITE_SECURE_SETTINGS / WRITE_SETTINGS is only granted to system
            // apps. On a normal install this throws; ignore it.
            Log.w(TAG, "Auto default-IME promotion skipped: " + t.getMessage());
        }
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
