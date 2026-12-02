package dev.vibecoder.debugport;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class AutoDisableReceiver extends BroadcastReceiver {

    private static final String TAG = "AutoDisableReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();

        // --- USB Debugging Auto-Disable Actions ---
        if (AutoDisableManager.ACTION_AUTO_DISABLE.equals(action)) {
            Log.i(TAG, "USB auto-disable alarm fired from AlarmManager!");
            AutoDisableManager.executeAutoDisable(context);
            return;
        }

        if (AutoDisableManager.ACTION_RE_ENABLE.equals(action)) {
            Log.i(TAG, "USB re-enable action received from notification!");

            if (!AdbSettingsHelper.hasSecureSettingsPermission(context)) {
                Log.e(TAG, "Cannot re-enable USB ADB: WRITE_SECURE_SETTINGS permission missing!");
                AutoDisableManager.showPermissionMissingNotification(context);
                return;
            }

            try {
                AdbSettingsHelper.setUsbAdbEnabled(context, true);
                AutoDisableManager.updateAutoDisableState(context);
                AutoDisableManager.cancelNotification(context);
                Log.i(TAG, "SUCCESS: USB Debugging re-enabled from notification action!");
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException while re-enabling USB ADB from notification", e);
                AutoDisableManager.showPermissionMissingNotification(context);
            }
            return;
        }

        // --- Wireless Debugging Session Auto-Lock Actions ---
        if (WirelessAutoDisableManager.ACTION_WIFI_AUTO_DISABLE.equals(action)) {
            Log.i(TAG, "Wireless auto-disable alarm fired from AlarmManager!");
            WirelessAutoDisableManager.executeAutoDisable(context);
            return;
        }

        if (WirelessAutoDisableManager.ACTION_WIFI_MANUAL_DISABLE.equals(action)) {
            Log.i(TAG, "Wireless manual disable action received from keep-alive notification!");
            WirelessAutoDisableManager.cancelEnableVerification();
            WirelessAdbCycleHelper.cancelRestart();
            WirelessKeepAliveManager.onExplicitDisable(context);
            WirelessAutoDisableManager.cancelTimeout(context);
            WirelessEndpointResolver.clearCache();
            if (AdbSettingsHelper.hasSecureSettingsPermission(context)) {
                try {
                    AdbSettingsHelper.setWirelessAdbEnabled(context, false);
                } catch (SecurityException e) {
                    Log.e(TAG, "SecurityException while disabling Wireless ADB from notification", e);
                    WirelessAutoDisableManager.showPermissionMissingNotification(
                            context,
                            "Permission Needed to Turn Off",
                            "Tap to open DebugPort and grant WRITE_SECURE_SETTINGS."
                    );
                }
            } else {
                WirelessAutoDisableManager.showPermissionMissingNotification(
                        context,
                        "Permission Needed to Turn Off",
                        "Tap to open DebugPort and grant WRITE_SECURE_SETTINGS."
                );
            }
            WirelessKeepAliveService.syncServiceState(context);
            return;
        }

        if (WirelessAutoDisableManager.ACTION_WIFI_RE_ENABLE.equals(action)) {
            Log.i(TAG, "Wireless re-enable action received from notification!");

            if (!AdbSettingsHelper.hasSecureSettingsPermission(context)) {
                Log.e(TAG, "Cannot re-enable Wireless ADB: WRITE_SECURE_SETTINGS permission missing!");
                WirelessAutoDisableManager.showPermissionMissingNotification(context);
                return;
            }

            if (!AdbSettingsHelper.isWifiConnected(context)) {
                Log.w(TAG, "Cannot re-enable Wireless ADB: Wi-Fi is not connected");
                // Post direct PendingIntent.getActivity notification instead of starting an Activity
                // from BroadcastReceiver (which Android 12+ blocks as a notification trampoline).
                WirelessAutoDisableManager.showWifiRequiredNotification(context);
                return;
            }

            try {
                WirelessAutoDisableManager.cancelEnableVerification();
                WirelessAdbCycleHelper.cancelRestart();
                AdbSettingsHelper.setWirelessAdbEnabled(context, true);
                WirelessKeepAliveManager.onWirelessAdbIntendedOn(context);
                WirelessAutoDisableManager.updateAutoDisableState(context, true);
                WirelessKeepAliveService.syncServiceState(context);
                WirelessKeepAliveManager.probeAndRecoverIfNeeded(context);
                WirelessAutoDisableManager.cancelNotification(context);
                Log.i(TAG, "SUCCESS: Wireless Debugging re-enabled from notification action!");

                WirelessAutoDisableManager.scheduleEnableVerification(context, false);
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException while re-enabling Wireless ADB from notification", e);
                WirelessAutoDisableManager.showPermissionMissingNotification(context);
            }
        }
    }
}
