package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import dev.vibecoder.debugport.shared.WatchBridgeContract;

/**
 * Requests an active {@link NetworkCapabilities#TRANSPORT_WIFI} network and holds a
 * high-performance {@link WifiManager.WifiLock} during a Watch Wireless Debugging session
 * so Wear OS keeps Wi-Fi active across screen-off sleep, and optionally cycles Wireless ADB
 * when Wi-Fi drops and reconnects.
 */
public final class WatchWifiWakeManager {

    private static final String TAG = "WatchWifiWakeManager";
    private static final String PREFS_NAME = "debugport_watch_prefs";
    private static final String KEY_KEEP_WIFI_AWAKE = "key_watch_keep_wifi_awake";
    private static final String KEY_AUTO_RECOVER_ADB = "key_watch_auto_recover_adb";
    private static final String KEY_SESSION_ACTIVE = "key_watch_wifi_session_active";

    private static final long WAKE_PROBE_TIMEOUT_MS = 6000L;
    private static final long AUTO_RECOVER_SETTLE_MS = 1200L;
    static final long AUTO_RECOVER_COOLDOWN_MS = 15_000L;
    private static final long WIFI_RECONNECT_GRACE_MS = 60_000L;

    private static volatile Handler mainHandler;

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    private static ConnectivityManager.NetworkCallback activeCallback;
    private static WifiManager.WifiLock wifiLock;
    private static boolean hadWifiInSession = false;
    private static boolean wifiLostInSession = false;
    private static volatile boolean waitingForReconnect = false;
    private static long lastAutoRecoverElapsedMs = 0L;
    private static Runnable autoRecoverSettleRunnable;
    private static Runnable graceTimeoutRunnable;

    private WatchWifiWakeManager() {
    }

    public static synchronized boolean isAcquired() {
        return activeCallback != null;
    }

    public static boolean isWaitingForWifiReconnect() {
        return waitingForReconnect;
    }

    public static boolean isKeepWifiAwakeEnabled(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs == null || prefs.getBoolean(KEY_KEEP_WIFI_AWAKE, WatchBridgeContract.DEFAULT_KEEP_WIFI_AWAKE);
    }

    public static boolean isAutoRecoverAdbEnabled(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs == null || prefs.getBoolean(KEY_AUTO_RECOVER_ADB, WatchBridgeContract.DEFAULT_AUTO_RECOVER_ADB);
    }

    public static boolean isSessionActive(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null && prefs.getBoolean(KEY_SESSION_ACTIVE, false);
    }

    public static synchronized void setConfig(Context context, boolean keepWifiAwake, boolean autoRecoverAdb) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit()
                    .putBoolean(KEY_KEEP_WIFI_AWAKE, keepWifiAwake)
                    .putBoolean(KEY_AUTO_RECOVER_ADB, autoRecoverAdb)
                    .apply();
        }
        if (!keepWifiAwake) {
            release(appContext);
        }
        WatchWifiWakeService.syncServiceState(appContext);
    }

    public static synchronized void onWirelessAdbIntendedOn(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_SESSION_ACTIVE, true).apply();
        }
        cancelGraceTimeout();
        waitingForReconnect = false;
    }

    public static synchronized void onExplicitDisable(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_SESSION_ACTIVE, false).apply();
        }
        resetSessionTracking();
        release(appContext);
    }

    public static synchronized void acquire(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (!isKeepWifiAwakeEnabled(appContext)) {
            release(appContext);
            return;
        }

        acquireWifiLock(appContext);

        if (activeCallback != null) {
            return;
        }

        ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        if (WatchAdbHelper.isWifiConnected(appContext)) {
            hadWifiInSession = true;
            wifiLostInSession = false;
        }

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();

        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                getMainHandler().post(() -> handleWifiAvailable(appContext));
            }

            @Override
            public void onLost(@NonNull Network network) {
                getMainHandler().post(() -> handleWifiLost(appContext));
            }
        };

        try {
            cm.requestNetwork(request, callback);
            activeCallback = callback;
            Log.i(TAG, "Requested TRANSPORT_WIFI wake lock for Wireless ADB session");
        } catch (Exception e) {
            Log.w(TAG, "Unable to request TRANSPORT_WIFI network", e);
        }
    }

    public static synchronized void release(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        resetSessionTracking();

        if (activeCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            ConnectivityManager.NetworkCallback callback = activeCallback;
            activeCallback = null;
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(callback);
                    Log.i(TAG, "Released TRANSPORT_WIFI wake request");
                } catch (Exception e) {
                    Log.w(TAG, "Unable to unregister TRANSPORT_WIFI callback", e);
                }
            }
        }

        releaseWifiLock();
    }

    @SuppressWarnings("deprecation")
    private static void acquireWifiLock(Context appContext) {
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DebugPort:WatchWifiWakeLock");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
                Log.i(TAG, "Acquired WIFI_MODE_FULL_HIGH_PERF lock");
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to acquire WifiLock", e);
        }
    }

    private static void releaseWifiLock() {
        if (wifiLock != null) {
            try {
                if (wifiLock.isHeld()) {
                    wifiLock.release();
                    Log.i(TAG, "Released WifiLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release WifiLock", e);
            }
        }
    }

    private static synchronized void handleWifiAvailable(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        cancelGraceTimeout();
        waitingForReconnect = false;

        boolean wirelessEnabled = WatchAdbHelper.isWirelessAdbEnabled(appContext);
        boolean keepWifi = isKeepWifiAwakeEnabled(appContext);
        boolean autoRecover = isAutoRecoverAdbEnabled(appContext);

        if (!wirelessEnabled
                && !WatchAdbCycleHelper.isRestarting()
                && !(isSessionActive(appContext) && wifiLostInSession && autoRecover)) {
            onExplicitDisable(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            return;
        }

        boolean hadBefore = hadWifiInSession;
        boolean lostBefore = wifiLostInSession;
        hadWifiInSession = true;
        wifiLostInSession = false;

        long nowElapsed = SystemClock.elapsedRealtime();
        if (shouldTriggerAutoRecover(
                keepWifi,
                autoRecover,
                hadBefore,
                lostBefore,
                nowElapsed,
                lastAutoRecoverElapsedMs,
                AUTO_RECOVER_COOLDOWN_MS
        )) {
            cancelAutoRecoverSettle();
            autoRecoverSettleRunnable = () -> {
                synchronized (WatchWifiWakeManager.class) {
                    autoRecoverSettleRunnable = null;
                    if (!isSessionActive(appContext)
                            || !isKeepWifiAwakeEnabled(appContext)
                            || !isAutoRecoverAdbEnabled(appContext)
                            || !WatchAdbHelper.isWifiConnected(appContext)
                            || WatchAdbCycleHelper.isRestarting()) {
                        return;
                    }
                    lastAutoRecoverElapsedMs = SystemClock.elapsedRealtime();
                }
                Log.i(TAG, "Watch Wi-Fi reconnected after drop; auto-cycling Wireless ADB");
                WatchAdbCycleHelper.restartWirelessAdb(appContext, null, null);
            };
            getMainHandler().postDelayed(autoRecoverSettleRunnable, AUTO_RECOVER_SETTLE_MS);
            return;
        }

        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
        if (wirelessEnabled && WatchEndpointResolver.getCachedPort() <= 0) {
            WatchEndpointResolver.probeOnce(
                    appContext,
                    WAKE_PROBE_TIMEOUT_MS,
                    (ip, port) -> WatchStateSyncHelper.syncStateToPhone(appContext, false, null)
            );
        }
    }

    private static synchronized void handleWifiLost(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        cancelAutoRecoverSettle();

        if (!WatchAdbHelper.isWifiConnected(appContext) && hadWifiInSession && isSessionActive(appContext)) {
            wifiLostInSession = true;
            if (isKeepWifiAwakeEnabled(appContext) && isAutoRecoverAdbEnabled(appContext)) {
                waitingForReconnect = true;
                cancelGraceTimeout();
                graceTimeoutRunnable = () -> {
                    synchronized (WatchWifiWakeManager.class) {
                        graceTimeoutRunnable = null;
                        if (!WatchAdbHelper.isWifiConnected(appContext)
                                && !WatchAdbHelper.isWirelessAdbEnabled(appContext)
                                && !WatchAdbCycleHelper.isRestarting()) {
                            Log.i(TAG, "Watch Wi-Fi reconnect grace expired; releasing wake locks");
                            onExplicitDisable(appContext);
                            WatchWifiWakeService.syncServiceState(appContext);
                            WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
                        }
                    }
                };
                getMainHandler().postDelayed(graceTimeoutRunnable, WIFI_RECONNECT_GRACE_MS);
            }
        }
        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
    }

    static boolean shouldTriggerAutoRecover(
            boolean keepWifiAwakeEnabled,
            boolean autoRecoverEnabled,
            boolean hadWifiInSession,
            boolean wifiLostInSession,
            long nowElapsedMs,
            long lastRecoverElapsedMs,
            long cooldownMs
    ) {
        if (!keepWifiAwakeEnabled || !autoRecoverEnabled) return false;
        if (!hadWifiInSession || !wifiLostInSession) return false;
        return lastRecoverElapsedMs <= 0L || (nowElapsedMs - lastRecoverElapsedMs) >= cooldownMs;
    }

    private static void resetSessionTracking() {
        cancelAutoRecoverSettle();
        cancelGraceTimeout();
        hadWifiInSession = false;
        wifiLostInSession = false;
        waitingForReconnect = false;
    }

    private static void cancelAutoRecoverSettle() {
        if (autoRecoverSettleRunnable != null) {
            getMainHandler().removeCallbacks(autoRecoverSettleRunnable);
            autoRecoverSettleRunnable = null;
        }
    }

    private static void cancelGraceTimeout() {
        if (graceTimeoutRunnable != null) {
            getMainHandler().removeCallbacks(graceTimeoutRunnable);
            graceTimeoutRunnable = null;
        }
    }

    private static SharedPreferences getPrefs(Context context) {
        if (context == null) return null;
        Context appContext = context.getApplicationContext();
        return appContext != null
                ? appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                : null;
    }
}
