package dev.vibecoder.debugport.wear;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import dev.vibecoder.debugport.shared.WatchBridgeContract;

/**
 * Manages the Watch Wireless Debugging Session Auto-Lock countdown via AlarmManager
 * so the watch automatically turns Wireless Debugging off and releases Wi-Fi wake locks.
 */
public final class WatchAutoDisableManager {

    private static final String TAG = "WatchAutoDisableMgr";
    private static final String PREFS_NAME = "debugport_watch_prefs";
    private static final String KEY_AUTO_DISABLE_ENABLED = "key_watch_auto_disable_enabled";
    private static final String KEY_TIMEOUT_MINUTES = "key_watch_timeout_minutes";
    private static final String KEY_TRIGGER_REALTIME = "key_watch_trigger_realtime";
    private static final String KEY_BOOT_COUNT = "key_watch_boot_count";

    public static final String ACTION_WATCH_AUTO_DISABLE =
            "dev.vibecoder.debugport.wear.action.WATCH_AUTO_DISABLE";
    public static final String ACTION_WATCH_MANUAL_DISABLE =
            "dev.vibecoder.debugport.wear.action.WATCH_MANUAL_DISABLE";
    private static final int REQ_CODE_ALARM = 401;

    private WatchAutoDisableManager() {
    }

    public static boolean isAutoDisableEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = getPrefs(context);
        return prefs != null && prefs.getBoolean(KEY_AUTO_DISABLE_ENABLED, false);
    }

    public static int getTimeoutMinutes(Context context) {
        if (context == null) return WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
        SharedPreferences prefs = getPrefs(context);
        int mins = prefs != null
                ? prefs.getInt(KEY_TIMEOUT_MINUTES, WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES)
                : WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
        return mins > 0 ? mins : WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
    }

    public static synchronized void setConfig(Context context, boolean enabled, int timeoutMinutes) {
        if (context == null) return;
        SharedPreferences prefs = getPrefs(context);
        if (prefs == null) return;

        int sanitizedMinutes = timeoutMinutes > 0
                ? timeoutMinutes
                : WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;
        boolean prevEnabled = prefs.getBoolean(KEY_AUTO_DISABLE_ENABLED, false);
        int prevMinutes = prefs.getInt(KEY_TIMEOUT_MINUTES, WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES);

        prefs.edit()
                .putBoolean(KEY_AUTO_DISABLE_ENABLED, enabled)
                .putInt(KEY_TIMEOUT_MINUTES, sanitizedMinutes)
                .apply();

        boolean forceFresh = (enabled && !prevEnabled) || (enabled && prevMinutes != sanitizedMinutes);
        updateAutoDisableState(context, forceFresh);
    }

    public static synchronized void updateAutoDisableState(Context context, boolean forceFreshSession) {
        if (context == null) return;
        boolean enabled = isAutoDisableEnabled(context);
        boolean isWirelessOn = WatchAdbHelper.isWirelessAdbEnabled(context);

        if (!enabled || !isWirelessOn) {
            cancelTimeout(context);
            return;
        }

        if (forceFreshSession) {
            cancelTimeout(context);
            scheduleTimeout(context, getTimeoutMinutes(context) * 60_000L);
            return;
        }

        long remainingMs = getRemainingMs(context);
        if (remainingMs == 0L) {
            executeAutoDisable(context);
        } else if (remainingMs < 0L) {
            scheduleTimeout(context, getTimeoutMinutes(context) * 60_000L);
        } else if (!hasPendingAlarm(context)) {
            scheduleTimeout(context, remainingMs);
        }
    }

    public static long getRemainingMs(Context context) {
        if (context == null) return -1L;
        SharedPreferences prefs = getPrefs(context);
        if (prefs == null || !prefs.contains(KEY_TRIGGER_REALTIME)) {
            return -1L;
        }
        int savedBootCount = prefs.getInt(KEY_BOOT_COUNT, -1);
        int currentBootCount = getCurrentBootCount(context);
        if (savedBootCount != -1 && currentBootCount != -1 && savedBootCount != currentBootCount) {
            prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
            return -1L;
        }
        long triggerRealtime = prefs.getLong(KEY_TRIGGER_REALTIME, 0L);
        return Math.max(0L, triggerRealtime - SystemClock.elapsedRealtime());
    }

    public static synchronized void scheduleTimeout(Context context, long delayMs) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        SharedPreferences prefs = getPrefs(appContext);
        if (prefs == null) return;

        long safeDelayMs = Math.max(1_000L, delayMs);
        long triggerElapsed = SystemClock.elapsedRealtime() + safeDelayMs;
        int bootCount = getCurrentBootCount(appContext);
        prefs.edit()
                .putLong(KEY_TRIGGER_REALTIME, triggerElapsed)
                .putInt(KEY_BOOT_COUNT, bootCount)
                .apply();

        PendingIntent pendingIntent = buildAlarmPendingIntent(appContext, PendingIntent.FLAG_UPDATE_CURRENT);
        if (pendingIntent == null) return;

        try {
            boolean canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms();
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
            }
        } catch (SecurityException e) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pendingIntent);
        }
        Log.i(TAG, "Scheduled watch auto-lock in " + (safeDelayMs / 1000L) + "s");
    }

    public static synchronized void cancelTimeout(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().remove(KEY_TRIGGER_REALTIME).remove(KEY_BOOT_COUNT).apply();
        }
        AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pendingIntent = buildAlarmPendingIntent(appContext, PendingIntent.FLAG_NO_CREATE);
        if (alarmManager != null && pendingIntent != null) {
            alarmManager.cancel(pendingIntent);
            pendingIntent.cancel();
        }
    }

    public static synchronized void executeAutoDisable(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        cancelTimeout(appContext);
        WatchAdbCycleHelper.cancelRestart();
        WatchEndpointResolver.stopActiveProbe();
        WatchEndpointResolver.clearCache();
        WatchWifiWakeManager.onExplicitDisable(appContext);

        if (WatchAdbHelper.hasSecureSettingsPermission(appContext)
                && WatchAdbHelper.isWirelessAdbEnabled(appContext)) {
            try {
                WatchAdbHelper.setWirelessAdbEnabled(appContext, false);
                Log.i(TAG, "Watch Wireless Debugging auto-disabled on timeout");
            } catch (Exception e) {
                Log.w(TAG, "Failed to auto-disable Watch Wireless Debugging", e);
            }
        }
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
    }

    private static boolean hasPendingAlarm(Context context) {
        return buildAlarmPendingIntent(context.getApplicationContext(), PendingIntent.FLAG_NO_CREATE) != null;
    }

    private static PendingIntent buildAlarmPendingIntent(Context appContext, int extraFlags) {
        Intent intent = new Intent(appContext, WatchAutoDisableReceiver.class);
        intent.setAction(ACTION_WATCH_AUTO_DISABLE);
        intent.setPackage(appContext.getPackageName());
        return PendingIntent.getBroadcast(
                appContext,
                REQ_CODE_ALARM,
                intent,
                extraFlags | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private static SharedPreferences getPrefs(Context context) {
        Context appContext = context.getApplicationContext();
        return appContext != null
                ? appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                : null;
    }

    private static int getCurrentBootCount(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception e) {
            return -1;
        }
    }
}
