package dev.vibecoder.debugport;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

public class AutoDisableManager {

    private static final String TAG = "AutoDisableManager";
    public static final String PREFS_NAME = "usb_debug_prefs";
    public static final String KEY_AUTO_DISABLE_ENABLED = "key_auto_disable_enabled";
    public static final String KEY_TIMEOUT_MINUTES = "key_timeout_minutes";
    public static final String KEY_TRIGGER_REALTIME = "key_trigger_realtime";
    public static final String KEY_BOOT_COUNT = "key_boot_count";
    public static final String KEY_PREFS_MIGRATED = "key_prefs_migrated_from_ce";

    public static final String ACTION_AUTO_DISABLE = "dev.vibecoder.debugport.action.AUTO_DISABLE";
    public static final String ACTION_RE_ENABLE = "dev.vibecoder.debugport.action.RE_ENABLE";
    public static final String CHANNEL_ID_SECURITY = "channel_security_alerts";
    public static final int NOTIFICATION_ID_AUTO_DISABLED = 1001;

    private static final int REQ_CODE_ALARM = 0;
    private static final int REQ_CODE_RE_ENABLE = 1;
    private static final int REQ_CODE_OPEN = 101;
    private static final int REQ_CODE_SETTINGS = 102;
    private static final int REQ_CODE_PERMISSION = 103;

    public static final int DEFAULT_TIMEOUT_MINUTES = 10;
    public static final int[] TIMEOUT_OPTIONS = {1, 5, 10, 15, 30, 60};

    private static volatile boolean sPrefsMigrated = false;
    private static volatile int sCachedBootCount = -1;

    public static int getCurrentBootCount(Context context) {
        if (context == null) return -1;
        if (sCachedBootCount == -1) {
            synchronized (AutoDisableManager.class) {
                if (sCachedBootCount == -1) {
                    try {
                        int val = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -2);
                        if (val >= 0) {
                            sCachedBootCount = val;
                        }
                    } catch (Exception ignored) {
                        // Do not poison the cache with -2 on transient failure; allow future calls to retry
                    }
                }
            }
        }
        return sCachedBootCount >= 0 ? sCachedBootCount : -1;
    }

    public static Context getSafeContext(Context context) {
        if (context == null) return null;
        Context deviceContext = context.isDeviceProtectedStorage()
                ? context
                : context.createDeviceProtectedStorageContext();
        if (!sPrefsMigrated) {
            synchronized (AutoDisableManager.class) {
                if (!sPrefsMigrated) {
                    SharedPreferences dePrefs = deviceContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    if (dePrefs.getBoolean(KEY_PREFS_MIGRATED, false)) {
                        sPrefsMigrated = true;
                    } else {
                        try {
                            if (!context.isDeviceProtectedStorage() && androidx.core.os.UserManagerCompat.isUserUnlocked(context)) {
                                deviceContext.moveSharedPreferencesFrom(context, PREFS_NAME);
                                dePrefs.edit().putBoolean(KEY_PREFS_MIGRATED, true).apply();
                                sPrefsMigrated = true;
                            }
                        } catch (Exception ignored) {
                            dePrefs.edit().putBoolean(KEY_PREFS_MIGRATED, true).apply();
                            sPrefsMigrated = true;
                        }
                    }
                }
            }
        }
        return deviceContext;
    }

    public static int getTimeoutForIndex(int index) {
        return AutoLockUtils.getTimeoutForIndex(TIMEOUT_OPTIONS, index);
    }

    public static int getIndexForTimeout(int minutes) {
        return AutoLockUtils.getIndexForTimeout(TIMEOUT_OPTIONS, minutes, 2); // Default index 2 (10 min)
    }

    public static String formatTimeout(int minutes) {
        return AutoLockUtils.formatTimeout(minutes);
    }

    public static String formatTimeoutShort(int minutes) {
        return AutoLockUtils.formatTimeoutShort(minutes);
    }

    public static boolean isAutoDisableEnabled(Context context) {
        if (context == null) return false;
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return false;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_AUTO_DISABLE_ENABLED, false);
    }

    public static synchronized void setAutoDisableEnabled(Context context, boolean enabled) {
        if (context == null) return;
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_AUTO_DISABLE_ENABLED, enabled).apply();
        updateAutoDisableState(context);
    }

    public static int getTimeoutMinutes(Context context) {
        if (context == null) return DEFAULT_TIMEOUT_MINUTES;
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return DEFAULT_TIMEOUT_MINUTES;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_TIMEOUT_MINUTES, DEFAULT_TIMEOUT_MINUTES);
    }

    public static synchronized void setTimeoutMinutes(Context context, int minutes) {
        if (context == null) return;
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_TIMEOUT_MINUTES, minutes).apply();
        // If cable is currently disconnected and ADB is active, restart countdown with new duration
        if (isAutoDisableEnabled(context) && AdbSettingsHelper.isUsbAdbEnabled(context) && !isUsbConnected(context)) {
            cancelTimeout(context);
            scheduleTimeout(context, minutes * 60L * 1000L);
        }
        UsbMonitorService.updateNotificationIfRunning(context);
    }

    /**
     * Atomically restarts the USB unplug grace countdown back to the configured slider duration.
     */
    public static synchronized void resetTimeout(Context context) {
        if (context == null) return;
        if (isAutoDisableEnabled(context) && AdbSettingsHelper.isUsbAdbEnabled(context) && !isUsbConnected(context)) {
            int mins = getTimeoutMinutes(context);
            cancelTimeout(context);
            scheduleTimeout(context, mins * 60L * 1000L);
        }
        UsbMonitorService.updateNotificationIfRunning(context);
    }

    /**
     * Checks whether the USB port is actively connected and configured with an ADB host/PC.
     * Differentiates active USB data host connection from pure AC wall chargers and power banks
     * to protect against juice-jacking when charging at public stations.
     */
    public static boolean isUsbConnected(Context context) {
        if (context == null) return false;
        Context targetContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        try {
            Intent usbIntent = targetContext.registerReceiver(null, new IntentFilter("android.hardware.usb.action.USB_STATE"));
            if (usbIntent != null && usbIntent.getExtras() != null) {
                boolean connected = usbIntent.getBooleanExtra("connected", false);
                boolean configured = usbIntent.getBooleanExtra("configured", false);
                // "configured" is true when USB endpoints have been configured by a USB host (PC/ADB)
                return connected && configured;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read USB_STATE", e);
        }

        try {
            Intent batteryIntent = targetContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batteryIntent != null) {
                int plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
                // Specifically require USB host port charging (BATTERY_PLUGGED_USB), not AC wall charger
                return plugged == BatteryManager.BATTERY_PLUGGED_USB;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read BATTERY_CHANGED", e);
        }

        return false;
    }

    /**
     * Re-evaluates USB auto-lock immediately after device reboot (since AlarmManager clears all alarms on boot).
     * Preserves active countdowns if already initialized on this boot session (e.g. from LOCKED_BOOT_COMPLETED).
     */
    public static synchronized void onBootCompleted(Context context) {
        if (context == null) return;
        sCachedBootCount = -1;
        int remaining = getRemainingSeconds(context);
        if (remaining <= 0) {
            Context safeContext = getSafeContext(context);
            if (safeContext != null) {
                SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
            }
        }
        updateAutoDisableState(context);
    }

    private static boolean hasPendingAlarm(Context context) {
        if (context == null) return false;
        Intent intent = new Intent(context, AutoDisableReceiver.class);
        intent.setAction(ACTION_AUTO_DISABLE);
        intent.setPackage(context.getPackageName());
        return PendingIntent.getBroadcast(
                context,
                REQ_CODE_ALARM,
                intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        ) != null;
    }

    /**
     * Core state machine: evaluates whether to start a countdown or cancel any pending timeout.
     * Prevents resetting active countdowns if multiple broadcasts arrive while unplugged.
     */
    public static synchronized void updateAutoDisableState(Context context) {
        if (context == null) return;
        boolean enabled = isAutoDisableEnabled(context);
        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(context);
        boolean isConnected = isUsbConnected(context);

        Log.d(TAG, "updateAutoDisableState: enabled=" + enabled + ", adb=" + isAdbOn + ", usbConnected=" + isConnected);

        if (isAdbOn) {
            cancelNotification(context);
        }

        if (!enabled || !isAdbOn) {
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            return;
        }

        if (isConnected) {
            // Cable is connected and ADB is active -> developer working normally, cancel pending timeout
            cancelTimeout(context);
        } else {
            // Cable is DISCONNECTED and ADB is active
            long remainingMillis = getRemainingMillis(context);
            if (remainingMillis == 0L) {
                // Countdown already reached 0! Disable ADB immediately
                executeAutoDisable(context);
                return;
            } else if (remainingMillis < 0L) {
                // No countdown currently running, start a fresh one!
                int timeoutMinutes = getTimeoutMinutes(context);
                long delayMillis = timeoutMinutes * 60L * 1000L;
                scheduleTimeout(context, delayMillis);
            } else if (!hasPendingAlarm(context)) {
                // Alarm was cleared externally (e.g., reboot before BOOT_COMPLETED); re-arm remaining time
                Log.i(TAG, "Re-arming missing AlarmManager timer for remaining " + AutoLockUtils.millisToCeilSeconds(remainingMillis) + "s");
                scheduleTimeout(context, remainingMillis);
            } else {
                // Countdown is ALREADY running (e.g. 58s remaining), preserve existing timer
                Log.d(TAG, "Countdown already active (" + AutoLockUtils.millisToCeilSeconds(remainingMillis) + "s remaining). Preserving timer.");
            }
        }

        // Sync foreground monitor service state and refresh notification AFTER timeout state is updated
        UsbMonitorService.syncServiceState(context);
    }

    public static synchronized void scheduleTimeout(Context context, long delayMillis) {
        if (context == null) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        long triggerElapsed = SystemClock.elapsedRealtime() + delayMillis;
        int bootCount = getCurrentBootCount(context);

        // Persist expected trigger time and boot count so UI and reboots can track accurately
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putLong(KEY_TRIGGER_REALTIME, triggerElapsed)
                .putInt(KEY_BOOT_COUNT, bootCount)
                .apply();

        Intent intent = new Intent(context, AutoDisableReceiver.class);
        intent.setAction(ACTION_AUTO_DISABLE);
        intent.setPackage(context.getPackageName());
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                REQ_CODE_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        try {
            boolean canScheduleExact = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                canScheduleExact = alarmManager.canScheduleExactAlarms();
            }
            if (canScheduleExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
                Log.i(TAG, "Scheduled EXACT auto-disable alarm for " + (delayMillis / 1000) + " seconds from now");
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
                Log.i(TAG, "Exact alarms not permitted; scheduled setAndAllowWhileIdle for " + (delayMillis / 1000) + "s");
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm permission missing, falling back to setAndAllowWhileIdle", e);
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
        }
    }

    public static synchronized void cancelTimeout(Context context) {
        if (context == null) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            Intent intent = new Intent(context, AutoDisableReceiver.class);
            intent.setAction(ACTION_AUTO_DISABLE);
            intent.setPackage(context.getPackageName());
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context,
                    REQ_CODE_ALARM,
                    intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
            );
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent);
                pendingIntent.cancel();
            }
        }

        Context safeContext = getSafeContext(context);
        if (safeContext != null) {
            SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
        }
        Log.d(TAG, "Cancelled any pending auto-disable alarm");
    }

    /**
     * Executes the actual disable action with full safety verification.
     * Can be invoked directly from AutoDisableReceiver or MainActivity when countdown hits 0.
     */
    public static synchronized void executeAutoDisable(Context context) {
        if (context == null) return;
        boolean enabled = isAutoDisableEnabled(context);
        boolean isConnected = isUsbConnected(context);
        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(context);

        Log.d(TAG, "executeAutoDisable: enabled=" + enabled + ", connected=" + isConnected + ", adb=" + isAdbOn);

        if (!enabled) {
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            return;
        }
        if (isConnected) {
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            return;
        }
        if (!isAdbOn) {
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            return;
        }

        if (!AdbSettingsHelper.hasSecureSettingsPermission(context)) {
            Log.e(TAG, "Cannot auto-disable ADB: WRITE_SECURE_SETTINGS permission missing!");
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            showPermissionMissingNotification(
                    context,
                    "Permission Needed to Turn Off",
                    "Turn-off timer expired, but WRITE_SECURE_SETTINGS is missing. Tap to grant permission."
            );
            return;
        }

        try {
            // Flip ADB off at system level and notify UsbDebugTileService
            AdbSettingsHelper.setUsbAdbEnabled(context, false);
            Log.i(TAG, "SUCCESS: USB Debugging automatically disabled!");

            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            showAutoDisabledNotification(context);

        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException while disabling ADB automatically", e);
            cancelTimeout(context);
            UsbMonitorService.syncServiceState(context);
            showPermissionMissingNotification(
                    context,
                    "Permission Needed to Turn Off",
                    "SecurityException disabling ADB. Tap to grant WRITE_SECURE_SETTINGS."
            );
        }
    }

    /**
     * Returns remaining milliseconds until auto-disable:
     *  > 0 : active countdown
     *  == 0: countdown has expired
     *  < 0 : no countdown currently scheduled
     */
    public static synchronized long getRemainingMillis(Context context) {
        if (context == null) return -1L;
        Context safeContext = getSafeContext(context);
        if (safeContext == null) return -1L;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long triggerElapsed = prefs.getLong(KEY_TRIGGER_REALTIME, 0);
        if (triggerElapsed <= 0) return -1L;

        int storedBootCount = prefs.getInt(KEY_BOOT_COUNT, -1);
        int currentBootCount = getCurrentBootCount(context);
        if (storedBootCount != -1 && currentBootCount != -1 && storedBootCount != currentBootCount) {
            // SystemClock was reset across reboot
            prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
            return -1L;
        }

        long maxValidMillis = getTimeoutMinutes(context) * 60L * 1000L + 5_000L;
        long remaining = AutoLockUtils.calculateRemainingMillis(triggerElapsed, maxValidMillis);
        if (remaining < 0L) {
            prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
            return -1L;
        }
        return remaining;
    }

    /**
     * Returns remaining seconds until auto-disable:
     *  > 0 : active countdown
     *  == 0: countdown has expired
     *  < 0 : no countdown currently scheduled
     */
    public static synchronized int getRemainingSeconds(Context context) {
        return AutoLockUtils.millisToCeilSeconds(getRemainingMillis(context));
    }

    public static void cancelNotification(Context context) {
        if (context == null) return;
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_AUTO_DISABLED);
        } catch (Exception ignored) {
        }
    }

    public static void createNotificationChannel(Context context) {
        if (context == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID_SECURITY,
                "Debugging Security Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
        );
        channel.setDescription("Notifies when USB or Wireless debugging is automatically disabled for security");
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    public static void showAutoDisabledNotification(Context context) {
        if (context == null) return;
        createNotificationChannel(context);

        // Body tap -> open MainActivity
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        // Action 1: Re-enable ADB (Requires fingerprint / PIN unlock on lock screen)
        Intent reEnableIntent = new Intent(context, AutoDisableReceiver.class);
        reEnableIntent.setAction(ACTION_RE_ENABLE);
        reEnableIntent.setPackage(context.getPackageName());
        PendingIntent pendingReEnable = PendingIntent.getBroadcast(
                context,
                REQ_CODE_RE_ENABLE,
                reEnableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Action reEnableAction = new NotificationCompat.Action.Builder(
                R.drawable.ic_qs_adb,
                "Re-enable",
                pendingReEnable
        ).setAuthenticationRequired(true).build();

        // Action 2: Settings (Opens companion app, requires unlock)
        Intent settingsIntent = new Intent(context, MainActivity.class);
        settingsIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingSettings = PendingIntent.getActivity(
                context,
                REQ_CODE_SETTINGS,
                settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Action settingsAction = new NotificationCompat.Action.Builder(
                R.drawable.ic_timer,
                "Settings",
                pendingSettings
        ).setAuthenticationRequired(true).build();

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_SECURITY)
                .setSmallIcon(R.drawable.ic_qs_adb)
                .setContentTitle("USB Debugging Auto-Disabled")
                .setContentText("Physical USB port secured after disconnect timeout.")
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText("Physical USB port secured after disconnect timeout."))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .addAction(reEnableAction)
                .addAction(settingsAction)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_AUTO_DISABLED, builder.build());
        } catch (SecurityException ignored) {
            // Android 13 POST_NOTIFICATIONS permission not granted
        }
    }

    public static void showPermissionMissingNotification(Context context) {
        if (context == null) return;
        showPermissionMissingNotification(
                context,
                "Permission Needed to Re-enable",
                "Tap to open DebugPort and grant WRITE_SECURE_SETTINGS."
        );
    }

    public static void showPermissionMissingNotification(Context context, String title, String message) {
        if (context == null) return;
        createNotificationChannel(context);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.putExtra("SHOW_PERMISSION_MODAL", true);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_PERMISSION,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_SECURITY)
                .setSmallIcon(R.drawable.ic_qs_adb)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingOpen)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_AUTO_DISABLED, builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
