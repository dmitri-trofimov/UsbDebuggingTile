package dev.vibecoder.debugport;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.lang.ref.WeakReference;

/**
 * Manages the independent Session Auto-Lock countdown for Wireless Debugging.
 * Unlike USB (which starts a grace countdown after physical cable unplug), Wireless Debugging
 * counts down for a configurable session duration while active on Wi-Fi.
 */
public class WirelessAutoDisableManager {

    private static final String TAG = "WirelessAutoDisableMgr";

    public static final String PREFS_NAME = AutoDisableManager.PREFS_NAME;
    public static final String KEY_WIFI_AUTO_DISABLE_ENABLED = "key_wifi_auto_disable_enabled";
    public static final String KEY_WIFI_TIMEOUT_MINUTES = "key_wifi_timeout_minutes";
    public static final String KEY_WIFI_TRIGGER_REALTIME = "key_wifi_trigger_realtime";
    public static final String KEY_WIFI_BOOT_COUNT = "key_wifi_boot_count";

    public static final String ACTION_WIFI_AUTO_DISABLE = "dev.vibecoder.debugport.action.WIFI_AUTO_DISABLE";
    public static final String ACTION_WIFI_RE_ENABLE = "dev.vibecoder.debugport.action.WIFI_RE_ENABLE";
    public static final String ACTION_WIFI_MANUAL_DISABLE = "dev.vibecoder.debugport.action.WIFI_MANUAL_DISABLE";

    public static final int NOTIFICATION_ID_WIFI_AUTO_DISABLED = 1002;
    private static final int REQ_CODE_ALARM = 10;
    private static final int REQ_CODE_RE_ENABLE = 11;
    private static final int REQ_CODE_OPEN = 110;
    private static final int REQ_CODE_SETTINGS = 112;
    private static final int REQ_CODE_PERMISSION = 113;
    private static final int REQ_CODE_WIFI_PANEL = 114;
    private static final int REQ_CODE_UNTRUSTED_WIFI = 115;

    public static final int DEFAULT_TIMEOUT_MINUTES = 30;
    public static final int[] TIMEOUT_OPTIONS = {5, 15, 30, 60, 120, 240};

    private static Handler verifyHandler = null;
    private static volatile Runnable pendingVerifyRunnable = null;
    private static int verifySessionId = 0;
    private static volatile WeakReference<MainActivity> resumedActivityRef = null;
    private static volatile WeakReference<WirelessDebugTileService> listeningTileRef = null;

    private static synchronized Handler getVerifyHandler() {
        if (verifyHandler == null) {
            verifyHandler = new Handler(Looper.getMainLooper());
        }
        return verifyHandler;
    }

    public static int getTimeoutForIndex(int index) {
        return AutoLockUtils.getTimeoutForIndex(TIMEOUT_OPTIONS, index);
    }

    public static int getIndexForTimeout(int minutes) {
        return AutoLockUtils.getIndexForTimeout(TIMEOUT_OPTIONS, minutes, 2); // Default index 2 (30 min)
    }

    public static String formatTimeout(int minutes) {
        return AutoLockUtils.formatTimeout(minutes);
    }

    public static String formatTimeoutShort(int minutes) {
        return AutoLockUtils.formatTimeoutShort(minutes);
    }

    public static void registerResumedActivity(MainActivity activity) {
        resumedActivityRef = new WeakReference<>(activity);
    }

    public static void unregisterResumedActivity(MainActivity activity) {
        WeakReference<MainActivity> ref = resumedActivityRef;
        if (ref != null && ref.get() == activity) {
            resumedActivityRef = null;
        }
    }

    public static void registerListeningTile(WirelessDebugTileService tileService) {
        listeningTileRef = new WeakReference<>(tileService);
    }

    public static void unregisterListeningTile(WirelessDebugTileService tileService) {
        WeakReference<WirelessDebugTileService> ref = listeningTileRef;
        if (ref != null && ref.get() == tileService) {
            listeningTileRef = null;
        }
    }

    public static synchronized void cancelEnableVerification() {
        verifySessionId++;
        if (pendingVerifyRunnable != null) {
            getVerifyHandler().removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }
    }

    /**
     * Verifies 450ms and 1000ms after enabling Wireless Debugging whether AOSP reverted adb_wifi_enabled back
     * to 0 (e.g., on an untrusted Wi-Fi SSID). Runs on an application-scoped Handler so it survives
     * quick Quick Settings shade dismissal or MainActivity backgrounding.
     */
    public static synchronized void scheduleEnableVerification(Context context, boolean preferTileCollapse) {
        if (context == null) return;
        cancelEnableVerification();
        final int thisSession = ++verifySessionId;
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        pendingVerifyRunnable = () -> {
            synchronized (WirelessAutoDisableManager.class) {
                if (thisSession != verifySessionId) return;
                pendingVerifyRunnable = null;
            }
            if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
                checkAndHandleOsReversion(appContext, preferTileCollapse);
            } else {
                // Secondary check at +550ms (1000ms total) for slower OEM trust evaluations
                synchronized (WirelessAutoDisableManager.class) {
                    if (thisSession != verifySessionId) return;
                    pendingVerifyRunnable = () -> {
                        synchronized (WirelessAutoDisableManager.class) {
                            if (thisSession != verifySessionId) return;
                            pendingVerifyRunnable = null;
                        }
                        checkAndHandleOsReversion(appContext, preferTileCollapse);
                    };
                    getVerifyHandler().postDelayed(pendingVerifyRunnable, 550);
                }
            }
        };
        getVerifyHandler().postDelayed(pendingVerifyRunnable, 450);
    }

    private static void checkAndHandleOsReversion(Context appContext, boolean preferTileCollapse) {
        if (WirelessAdbCycleHelper.isRestarting()) {
            return;
        }
        if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
            Log.w(TAG, "OS reverted adb_wifi_enabled to 0 (untrusted Wi-Fi network or Auto Blocker)");
            cancelTimeout(appContext);
            WirelessEndpointResolver.clearCache();
            WirelessKeepAliveManager.onExplicitDisable(appContext);
            WirelessKeepAliveService.syncServiceState(appContext);

            WirelessDebugTileService liveTile = listeningTileRef != null ? listeningTileRef.get() : null;
            MainActivity liveActivity = resumedActivityRef != null ? resumedActivityRef.get() : null;

            if (preferTileCollapse && liveTile != null && liveTile.isTileListening()) {
                liveTile.onEnableRevertedByOs();
            } else if (liveActivity != null && !liveActivity.isFinishing() && !liveActivity.isDestroyed()) {
                AdbSettingsHelper.requestWirelessTileUpdate(appContext);
                liveActivity.onWirelessEnableRevertedByOs();
            } else {
                if (liveTile != null && liveTile.isTileListening()) {
                    liveTile.refreshTileState();
                } else {
                    AdbSettingsHelper.requestWirelessTileUpdate(appContext);
                }
                showUntrustedWifiNotification(appContext);
            }
        }
    }

    public static boolean isAutoDisableEnabled(Context context) {
        if (context == null) return false;
        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return false;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_WIFI_AUTO_DISABLE_ENABLED, false);
    }

    public static synchronized void setAutoDisableEnabled(Context context, boolean enabled) {
        if (context == null) return;
        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_WIFI_AUTO_DISABLE_ENABLED, enabled).apply();
        updateAutoDisableState(context, enabled);
    }

    public static int getTimeoutMinutes(Context context) {
        if (context == null) return DEFAULT_TIMEOUT_MINUTES;
        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return DEFAULT_TIMEOUT_MINUTES;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_WIFI_TIMEOUT_MINUTES, DEFAULT_TIMEOUT_MINUTES);
    }

    public static synchronized void setTimeoutMinutes(Context context, int minutes) {
        if (context == null) return;
        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_WIFI_TIMEOUT_MINUTES, minutes).apply();
        if (isAutoDisableEnabled(context) && AdbSettingsHelper.isWirelessAdbEnabled(context)) {
            cancelTimeout(context);
            scheduleTimeout(context, minutes * 60L * 1000L);
            WirelessKeepAliveService.updateNotificationIfRunning(context);
        }
    }

    /**
     * Atomically restarts the active Wireless Session Auto-Lock timer back to the configured limit.
     */
    public static synchronized void resetTimeout(Context context) {
        if (context == null) return;
        if (isAutoDisableEnabled(context) && AdbSettingsHelper.isWirelessAdbEnabled(context)) {
            int mins = getTimeoutMinutes(context);
            cancelTimeout(context);
            scheduleTimeout(context, mins * 60L * 1000L);
            WirelessKeepAliveService.updateNotificationIfRunning(context);
        }
    }

    public static synchronized void onBootCompleted(Context context) {
        if (context == null) return;
        int remaining = getRemainingSeconds(context);
        if (remaining <= 0) {
            Context safeContext = AutoDisableManager.getSafeContext(context);
            if (safeContext != null) {
                SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit().remove(KEY_WIFI_TRIGGER_REALTIME).remove(KEY_WIFI_BOOT_COUNT).apply();
            }
        }
        updateAutoDisableState(context, false);
    }

    private static boolean hasPendingAlarm(Context context) {
        if (context == null) return false;
        Intent intent = new Intent(context, AutoDisableReceiver.class);
        intent.setAction(ACTION_WIFI_AUTO_DISABLE);
        intent.setPackage(context.getPackageName());
        return PendingIntent.getBroadcast(
                context,
                REQ_CODE_ALARM,
                intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        ) != null;
    }

    public static synchronized void updateAutoDisableState(Context context, boolean forceFreshSession) {
        if (context == null) return;
        boolean enabled = isAutoDisableEnabled(context);
        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(context);

        if (!isWirelessOn && (WirelessAdbCycleHelper.isRestarting()
                || WirelessKeepAliveManager.isWaitingForWifiReconnect())) {
            // Preserve active Session Auto-Lock timer during brief ADB recovery cycles or Wi-Fi reconnect grace
            return;
        }

        if (isWirelessOn) {
            cancelNotification(context);
        }

        if (!enabled || !isWirelessOn) {
            cancelTimeout(context);
            WirelessKeepAliveService.syncServiceState(context);
            return;
        }

        if (forceFreshSession) {
            cancelTimeout(context);
            long delayMillis = getTimeoutMinutes(context) * 60L * 1000L;
            scheduleTimeout(context, delayMillis);
            WirelessKeepAliveService.syncServiceState(context);
            return;
        }

        int remainingSec = getRemainingSeconds(context);
        if (remainingSec == 0) {
            executeAutoDisable(context);
        } else if (remainingSec < 0) {
            long delayMillis = getTimeoutMinutes(context) * 60L * 1000L;
            scheduleTimeout(context, delayMillis);
            WirelessKeepAliveService.syncServiceState(context);
        } else if (!hasPendingAlarm(context)) {
            Log.i(TAG, "Re-arming missing Wireless AlarmManager timer for remaining " + remainingSec + "s");
            scheduleTimeout(context, remainingSec * 1000L);
            WirelessKeepAliveService.syncServiceState(context);
        } else {
            WirelessKeepAliveService.syncServiceState(context);
        }
    }

    public static synchronized void scheduleTimeout(Context context, long delayMillis) {
        if (context == null) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        long triggerElapsed = SystemClock.elapsedRealtime() + delayMillis;
        int bootCount = AutoDisableManager.getCurrentBootCount(context);

        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putLong(KEY_WIFI_TRIGGER_REALTIME, triggerElapsed)
                .putInt(KEY_WIFI_BOOT_COUNT, bootCount)
                .apply();

        Intent intent = new Intent(context, AutoDisableReceiver.class);
        intent.setAction(ACTION_WIFI_AUTO_DISABLE);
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
                Log.i(TAG, "Scheduled EXACT Wireless auto-disable alarm for " + (delayMillis / 1000) + "s");
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
                Log.i(TAG, "Exact alarm not permitted; scheduled setAndAllowWhileIdle for Wireless auto-disable for " + (delayMillis / 1000) + "s");
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm fallback for Wireless auto-disable", e);
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
        }
    }

    public static synchronized void cancelTimeout(Context context) {
        if (context == null) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            Intent intent = new Intent(context, AutoDisableReceiver.class);
            intent.setAction(ACTION_WIFI_AUTO_DISABLE);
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

        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext != null) {
            SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().remove(KEY_WIFI_TRIGGER_REALTIME).remove(KEY_WIFI_BOOT_COUNT).apply();
        }
    }

    public static synchronized void executeAutoDisable(Context context) {
        if (context == null) return;
        boolean enabled = isAutoDisableEnabled(context);
        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(context);

        if (!enabled || !isWirelessOn) {
            cancelTimeout(context);
            return;
        }

        if (!AdbSettingsHelper.hasSecureSettingsPermission(context)) {
            Log.e(TAG, "Cannot auto-disable Wireless ADB: WRITE_SECURE_SETTINGS missing");
            cancelTimeout(context);
            showPermissionMissingNotification(
                    context,
                    "Permission Needed to Turn Off",
                    "Session timer expired, but WRITE_SECURE_SETTINGS is missing. Tap to grant permission."
            );
            return;
        }

        try {
            WirelessAdbCycleHelper.cancelRestart();
            AdbSettingsHelper.setWirelessAdbEnabled(context, false);
            WirelessEndpointResolver.clearCache();
            WirelessKeepAliveManager.onExplicitDisable(context);
            WirelessKeepAliveService.syncServiceState(context);
            Log.i(TAG, "SUCCESS: Wireless Debugging automatically disabled after session timeout");

            cancelTimeout(context);
            showAutoDisabledNotification(context);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException while auto-disabling Wireless ADB", e);
            cancelTimeout(context);
            WirelessKeepAliveManager.onExplicitDisable(context);
            WirelessKeepAliveService.syncServiceState(context);
            showPermissionMissingNotification(
                    context,
                    "Permission Needed to Turn Off",
                    "SecurityException disabling Wireless ADB. Tap to grant WRITE_SECURE_SETTINGS."
            );
        }
    }

    public static synchronized long getRemainingMillis(Context context) {
        if (context == null) return -1L;
        Context safeContext = AutoDisableManager.getSafeContext(context);
        if (safeContext == null) return -1L;
        SharedPreferences prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long triggerElapsed = prefs.getLong(KEY_WIFI_TRIGGER_REALTIME, 0);
        if (triggerElapsed <= 0) return -1L;

        int storedBootCount = prefs.getInt(KEY_WIFI_BOOT_COUNT, -1);
        int currentBootCount = AutoDisableManager.getCurrentBootCount(context);
        if (storedBootCount != -1 && currentBootCount != -1 && storedBootCount != currentBootCount) {
            prefs.edit().remove(KEY_WIFI_TRIGGER_REALTIME).remove(KEY_WIFI_BOOT_COUNT).apply();
            return -1L;
        }

        long maxValidMillis = getTimeoutMinutes(context) * 60L * 1000L + 5_000L;
        long remaining = AutoLockUtils.calculateRemainingMillis(triggerElapsed, maxValidMillis);
        if (remaining < 0L) {
            prefs.edit().remove(KEY_WIFI_TRIGGER_REALTIME).remove(KEY_WIFI_BOOT_COUNT).apply();
            return -1L;
        }
        return remaining;
    }

    public static synchronized int getRemainingSeconds(Context context) {
        return AutoLockUtils.millisToCeilSeconds(getRemainingMillis(context));
    }

    public static void cancelNotification(Context context) {
        if (context == null) return;
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_WIFI_AUTO_DISABLED);
        } catch (Exception ignored) {
        }
    }

    public static void showAutoDisabledNotification(Context context) {
        if (context == null) return;
        AutoDisableManager.createNotificationChannel(context);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.putExtra("FOCUS_SECTION", "wireless");
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent reEnableIntent = new Intent(context, AutoDisableReceiver.class);
        reEnableIntent.setAction(ACTION_WIFI_RE_ENABLE);
        reEnableIntent.setPackage(context.getPackageName());
        PendingIntent pendingReEnable = PendingIntent.getBroadcast(
                context,
                REQ_CODE_RE_ENABLE,
                reEnableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Action reEnableAction = new NotificationCompat.Action.Builder(
                R.drawable.ic_qs_wireless_adb,
                "Re-enable",
                pendingReEnable
        ).setAuthenticationRequired(true).build();

        Intent settingsIntent = new Intent(context, MainActivity.class);
        settingsIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        settingsIntent.putExtra("FOCUS_SECTION", "wireless");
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

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, AutoDisableManager.CHANNEL_ID_SECURITY)
                .setSmallIcon(R.drawable.ic_qs_wireless_adb)
                .setContentTitle("Wireless Debugging Auto-Disabled")
                .setContentText("Wireless ADB port closed after session timer expired.")
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText("Wireless ADB port closed after session timer expired."))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingOpen)
                .addAction(reEnableAction)
                .addAction(settingsAction)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_WIFI_AUTO_DISABLED, builder.build());
        } catch (SecurityException ignored) {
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
        AutoDisableManager.createNotificationChannel(context);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openIntent.putExtra("FOCUS_SECTION", "wireless");
        openIntent.putExtra("SHOW_PERMISSION_MODAL", true);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_PERMISSION,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        postActionableAlertNotification(
                context,
                title,
                message,
                pendingOpen
        );
    }

    public static void showWifiRequiredNotification(Context context) {
        if (context == null) return;
        AutoDisableManager.createNotificationChannel(context);

        Intent wifiIntent = new Intent(Settings.Panel.ACTION_WIFI);
        android.content.pm.PackageManager pm = context.getPackageManager();
        if (pm == null || wifiIntent.resolveActivity(pm) == null) {
            wifiIntent = new Intent(Settings.ACTION_WIFI_SETTINGS);
        }
        wifiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingWifi = PendingIntent.getActivity(
                context,
                REQ_CODE_WIFI_PANEL,
                wifiIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        postActionableAlertNotification(
                context,
                "Connect to Wi-Fi First",
                "Wireless Debugging requires Wi-Fi. Tap to open Wi-Fi settings.",
                pendingWifi
        );
    }

    public static void showUntrustedWifiNotification(Context context) {
        if (context == null) return;
        AutoDisableManager.createNotificationChannel(context);

        Intent promptIntent = new Intent(context, MainActivity.class);
        promptIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        promptIntent.putExtra("FOCUS_SECTION", "wireless");
        promptIntent.putExtra("SHOW_WIFI_TRUST_PROMPT", true);
        PendingIntent pendingPrompt = PendingIntent.getActivity(
                context,
                REQ_CODE_UNTRUSTED_WIFI,
                promptIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        postActionableAlertNotification(
                context,
                "Authorize Wi-Fi Network",
                "Android turned Wireless Debugging off on this network. Tap to authorize.",
                pendingPrompt
        );
    }

    private static void postActionableAlertNotification(Context context, String title, String message,
                                                        PendingIntent contentIntent) {
        if (context == null) return;
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, AutoDisableManager.CHANNEL_ID_SECURITY)
                .setSmallIcon(R.drawable.ic_qs_wireless_adb)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(contentIntent)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_WIFI_AUTO_DISABLED, builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
