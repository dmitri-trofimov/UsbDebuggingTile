package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.Nullable;

/**
 * Safely cycles Watch Wireless Debugging ({@code adb_wifi_enabled}: 0 -> 400ms -> 1)
 * while preserving active Wi-Fi wake locks and Auto-Lock countdown state.
 */
public final class WatchAdbCycleHelper {

    private static final String TAG = "WatchAdbCycleHelper";
    private static final long RESTART_OFF_DELAY_MS = 400L;
    private static final long ENABLE_VERIFY_DELAY_MS = 700L;
    private static final long ENDPOINT_PROBE_TIMEOUT_MS = 6000L;
    private static final long CYCLE_WAKE_LOCK_TIMEOUT_MS = 5000L;

    private static volatile Handler mainHandler;
    private static volatile boolean restarting = false;
    private static Runnable pendingReEnableRunnable;
    private static Runnable pendingVerifyRunnable;
    private static PowerManager.WakeLock cycleWakeLock;

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    private WatchAdbCycleHelper() {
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
        if (pendingVerifyRunnable != null) {
            getMainHandler().removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }
        releaseCycleWakeLock();
    }

    private static void acquireCycleWakeLock(Context appContext) {
        try {
            if (cycleWakeLock == null) {
                PowerManager pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    cycleWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DebugPort:WatchAdbCycle");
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
            @Nullable String preferredNodeId,
            @Nullable Runnable onFinished
    ) {
        if (context == null || !WatchAdbHelper.hasSecureSettingsPermission(context) || restarting) {
            return false;
        }
        if (pendingVerifyRunnable != null) {
            getMainHandler().removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }

        final Context appContext = context.getApplicationContext();
        restarting = true;
        acquireCycleWakeLock(appContext);
        WatchEndpointResolver.stopActiveProbe();
        WatchEndpointResolver.clearCache();

        try {
            WatchAdbHelper.setWirelessAdbEnabled(appContext, false);
        } catch (Exception e) {
            Log.w(TAG, "Failed to turn off adb_wifi_enabled during restart", e);
            restarting = false;
            releaseCycleWakeLock();
            WatchStateSyncHelper.syncStateToPhone(appContext, false, preferredNodeId);
            return false;
        }

        WatchWifiWakeManager.onWirelessAdbIntendedOn(appContext);
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, preferredNodeId);

        pendingReEnableRunnable = () -> completeReEnable(appContext, preferredNodeId, onFinished);
        getMainHandler().postDelayed(pendingReEnableRunnable, RESTART_OFF_DELAY_MS);
        return true;
    }

    private static void completeReEnable(
            Context appContext,
            @Nullable String preferredNodeId,
            @Nullable Runnable onFinished
    ) {
        synchronized (WatchAdbCycleHelper.class) {
            if (pendingReEnableRunnable == null && !restarting) {
                return;
            }
            pendingReEnableRunnable = null;
        }

        boolean reEnableSucceeded = false;
        try {
            WatchAdbHelper.setWirelessAdbEnabled(appContext, true);
            reEnableSucceeded = true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to re-enable adb_wifi_enabled during restart", e);
        } finally {
            restarting = false;
            releaseCycleWakeLock();
        }

        if (!reEnableSucceeded) {
            WatchWifiWakeManager.onExplicitDisable(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchStateSyncHelper.syncStateToPhone(appContext, false, preferredNodeId);
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }

        boolean immediateReverted = WatchAdbHelper.didEnableRevert(
                true,
                WatchAdbHelper.isWirelessAdbEnabled(appContext)
        );
        if (immediateReverted) {
            WatchWifiWakeManager.onExplicitDisable(appContext);
            WatchAutoDisableManager.cancelTimeout(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchStateSyncHelper.syncStateToPhone(appContext, true, preferredNodeId);
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }

        WatchAutoDisableManager.updateAutoDisableState(appContext, false);
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, preferredNodeId);

        WatchWifiWakeManager.probeAndRecoverIfNeeded(appContext, preferredNodeId);

        synchronized (WatchAdbCycleHelper.class) {
            pendingVerifyRunnable = () -> {
                synchronized (WatchAdbCycleHelper.class) {
                    pendingVerifyRunnable = null;
                }
                if (WatchAdbHelper.didEnableRevert(true, WatchAdbHelper.isWirelessAdbEnabled(appContext))) {
                    WatchEndpointResolver.stopActiveProbe();
                    WatchEndpointResolver.clearCache();
                    WatchWifiWakeManager.onExplicitDisable(appContext);
                    WatchAutoDisableManager.cancelTimeout(appContext);
                    WatchWifiWakeService.syncServiceState(appContext);
                    WatchStateSyncHelper.syncStateToPhone(appContext, true, preferredNodeId);
                }
            };
            getMainHandler().postDelayed(pendingVerifyRunnable, ENABLE_VERIFY_DELAY_MS);
        }

        if (onFinished != null) {
            onFinished.run();
        }
    }
}
