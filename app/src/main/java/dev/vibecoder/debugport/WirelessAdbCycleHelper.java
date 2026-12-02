package dev.vibecoder.debugport;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.Nullable;

/**
 * Safely cycles Phone Wireless Debugging ({@code adb_wifi_enabled}: 0 -> 400ms -> 1)
 * while preserving active Wi-Fi/mDNS wake locks and Wireless Session Auto-Lock countdown state.
 */
public final class WirelessAdbCycleHelper {

    private static final String TAG = "WirelessAdbCycleHelper";
    private static final long RESTART_OFF_DELAY_MS = 400L;
    private static final long CYCLE_WAKE_LOCK_TIMEOUT_MS = 5000L;

    private static volatile Handler mainHandler;
    private static volatile boolean restarting = false;
    private static Runnable pendingReEnableRunnable;
    private static PowerManager.WakeLock cycleWakeLock;

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    private WirelessAdbCycleHelper() {
    }

    public static boolean isRestarting() {
        return restarting;
    }

    public static synchronized void cancelRestart() {
        restarting = false;
        if (pendingReEnableRunnable != null) {
            getMainHandler().removeCallbacks(pendingReEnableRunnable);
            pendingReEnableRunnable = null;
        }
        releaseCycleWakeLock();
    }

    private static void acquireCycleWakeLock(Context appContext) {
        try {
            if (cycleWakeLock == null) {
                PowerManager pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    cycleWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DebugPort:PhoneAdbCycle");
                    cycleWakeLock.setReferenceCounted(false);
                }
            }
            if (cycleWakeLock != null && !cycleWakeLock.isHeld()) {
                cycleWakeLock.acquire(CYCLE_WAKE_LOCK_TIMEOUT_MS);
            }
        } catch (Exception ignored) {
        }
    }

    private static void releaseCycleWakeLock() {
        try {
            if (cycleWakeLock != null && cycleWakeLock.isHeld()) {
                cycleWakeLock.release();
            }
        } catch (Exception ignored) {
        }
    }

    public static synchronized boolean restartWirelessAdb(
            Context context,
            @Nullable Runnable onFinished
    ) {
        if (context == null
                || !AdbSettingsHelper.isWirelessAdbSupported()
                || !AdbSettingsHelper.hasSecureSettingsPermission(context)
                || restarting) {
            return false;
        }

        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;

        restarting = true;
        acquireCycleWakeLock(appContext);
        WirelessAutoDisableManager.cancelEnableVerification();
        WirelessEndpointResolver.stopActiveProbe();
        WirelessEndpointResolver.clearCache();

        try {
            if (AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
                AdbSettingsHelper.setWirelessAdbEnabled(appContext, false);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to turn off adb_wifi_enabled during restart", e);
            restarting = false;
            releaseCycleWakeLock();
            return false;
        }

        WirelessKeepAliveManager.onWirelessAdbIntendedOn(appContext);
        WirelessKeepAliveService.syncServiceState(appContext);

        pendingReEnableRunnable = () -> completeReEnable(appContext, onFinished);
        getMainHandler().postDelayed(pendingReEnableRunnable, RESTART_OFF_DELAY_MS);
        return true;
    }

    private static void completeReEnable(Context appContext, @Nullable Runnable onFinished) {
        synchronized (WirelessAdbCycleHelper.class) {
            if (pendingReEnableRunnable == null && !restarting) {
                return;
            }
            pendingReEnableRunnable = null;
        }

        boolean reEnableSucceeded = false;
        try {
            if (AdbSettingsHelper.isWifiConnected(appContext)) {
                AdbSettingsHelper.setWirelessAdbEnabled(appContext, true);
                reEnableSucceeded = true;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to re-enable adb_wifi_enabled during restart", e);
        } finally {
            restarting = false;
            releaseCycleWakeLock();
        }

        if (!reEnableSucceeded || !AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
            WirelessKeepAliveManager.onExplicitDisable(appContext);
            WirelessAutoDisableManager.cancelTimeout(appContext);
            WirelessKeepAliveService.syncServiceState(appContext);
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }

        WirelessAutoDisableManager.updateAutoDisableState(appContext, false);
        WirelessKeepAliveService.syncServiceState(appContext);
        WirelessKeepAliveManager.probeAndRecoverIfNeeded(appContext);
        WirelessAutoDisableManager.scheduleEnableVerification(appContext, false);

        if (onFinished != null) {
            onFinished.run();
        }
    }
}
