package dev.vibecoder.debugport;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Holds a low-latency {@link WifiManager.WifiLock} and a {@link WifiManager.MulticastLock}
 * during a Phone Wireless Debugging session so Wi-Fi stays responsive and APF hardware
 * multicast RX filtering does not drop incoming mDNS queries from PCs while the screen is off.
 * Also monitors Wi-Fi drops, IPv4 changes, and stale mDNS advertising to auto-recover Wireless ADB.
 */
public final class WirelessKeepAliveManager {

    private static final String TAG = "WirelessKeepAliveMgr";
    public static final String PREFS_NAME = AutoDisableManager.PREFS_NAME;
    public static final String KEY_WIFI_KEEP_ALIVE_ENABLED = "key_wifi_keep_alive_enabled";
    public static final String KEY_WIFI_AUTO_RECOVER_ADB = "key_wifi_auto_recover_adb";
    private static final String KEY_WIFI_SESSION_ACTIVE = "key_wifi_keep_alive_session_active";

    public static final boolean DEFAULT_KEEP_ALIVE_ENABLED = true;
    public static final boolean DEFAULT_AUTO_RECOVER_ENABLED = true;

    private static final long PROBE_RECOVERY_TIMEOUT_MS = 7500L;
    private static final long LIVENESS_PROBE_TIMEOUT_MS = 7000L;
    private static final long LIVENESS_RETRY_DELAY_MS = 3000L;
    private static final long AUTO_RECOVER_SETTLE_MS = 1200L;
    static final long AUTO_RECOVER_COOLDOWN_MS = 15_000L;
    private static final long WIFI_RECONNECT_GRACE_MS = 60_000L;
    static final int MAX_CONSECUTIVE_PROBE_RECOVERIES = 2;

    private static volatile Handler mainHandler;

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    private static ConnectivityManager.NetworkCallback activeCallback;
    private static WifiManager.WifiLock wifiLock;
    private static WifiManager.MulticastLock multicastLock;
    private static boolean hadWifiInSession = false;
    private static boolean wifiLostInSession = false;
    private static volatile boolean waitingForReconnect = false;
    @Nullable
    private static String lastSessionWifiIpv4 = null;
    private static int consecutiveProbeRecoveries = 0;
    private static long lastAutoRecoverElapsedMs = 0L;
    private static Runnable autoRecoverSettleRunnable;
    private static Runnable graceTimeoutRunnable;
    private static Runnable pendingLivenessRetryRunnable;

    private WirelessKeepAliveManager() {
    }

    public static synchronized boolean isAcquired() {
        return activeCallback != null
                || (wifiLock != null && wifiLock.isHeld())
                || (multicastLock != null && multicastLock.isHeld());
    }

    public static boolean isWaitingForWifiReconnect() {
        return waitingForReconnect;
    }

    public static boolean isKeepAliveEnabled(Context context) {
        if (context == null) return DEFAULT_KEEP_ALIVE_ENABLED;
        SharedPreferences prefs = getPrefs(context);
        return prefs == null || prefs.getBoolean(KEY_WIFI_KEEP_ALIVE_ENABLED, DEFAULT_KEEP_ALIVE_ENABLED);
    }

    public static synchronized void setKeepAliveEnabled(Context context, boolean enabled) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_WIFI_KEEP_ALIVE_ENABLED, enabled).apply();
        }
        if (!enabled) {
            WirelessAdbCycleHelper.cancelRestart();
            onExplicitDisable(appContext);
        } else if (AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
            onWirelessAdbIntendedOn(appContext);
        }
        WirelessKeepAliveService.syncServiceState(appContext);
    }

    public static boolean isAutoRecoverEnabled(Context context) {
        if (context == null) return DEFAULT_AUTO_RECOVER_ENABLED;
        SharedPreferences prefs = getPrefs(context);
        return prefs == null || prefs.getBoolean(KEY_WIFI_AUTO_RECOVER_ADB, DEFAULT_AUTO_RECOVER_ENABLED);
    }

    public static synchronized void setAutoRecoverEnabled(Context context, boolean enabled) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_WIFI_AUTO_RECOVER_ADB, enabled).apply();
        }
        if (!enabled) {
            cancelAutoRecoverSettle();
            cancelGraceTimeout();
            waitingForReconnect = false;
        }
        WirelessKeepAliveService.syncServiceState(appContext);
    }

    public static boolean isSessionActive(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = getPrefs(context);
        return prefs != null && prefs.getBoolean(KEY_WIFI_SESSION_ACTIVE, false);
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null) return true;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Exception ignored) {
            return true;
        }
    }

    public static synchronized void onWirelessAdbIntendedOn(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_WIFI_SESSION_ACTIVE, true).apply();
        }
        cancelGraceTimeout();
        waitingForReconnect = false;
        if (AdbSettingsHelper.isWifiConnected(appContext)) {
            hadWifiInSession = true;
            wifiLostInSession = false;
            lastSessionWifiIpv4 = AdbSettingsHelper.getWifiIpv4Address(appContext);
        }
    }

    public static synchronized void onEndpointResolved() {
        consecutiveProbeRecoveries = 0;
    }

    public static synchronized void onExplicitDisable(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_WIFI_SESSION_ACTIVE, false).apply();
        }
        WirelessEndpointResolver.stopActiveProbe();
        resetSessionTracking();
        release(appContext);
    }

    /**
     * Called when {@code adb_wifi_enabled} drops to 0 externally while Wi-Fi is disconnected
     * during an active auto-recover session, arming the reconnect grace window if not already armed.
     */
    public static synchronized void onExternalDisableWhileWifiDown(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        if (!isKeepAliveEnabled(appContext)
                || !isAutoRecoverEnabled(appContext)
                || !isSessionActive(appContext)
                || !hadWifiInSession) {
            return;
        }
        wifiLostInSession = true;
        if (!waitingForReconnect) {
            armReconnectGraceWindow(appContext);
        }
    }

    public static synchronized void acquire(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        if (!AdbSettingsHelper.isWirelessAdbSupported() || !isKeepAliveEnabled(appContext)) {
            release(appContext);
            return;
        }

        acquireWifiLock(appContext);
        acquireMulticastLock(appContext);

        if (activeCallback != null) {
            return;
        }

        ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        if (AdbSettingsHelper.isWifiConnected(appContext)) {
            hadWifiInSession = true;
            wifiLostInSession = false;
            lastSessionWifiIpv4 = AdbSettingsHelper.getWifiIpv4Address(appContext);
        }

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build();

        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                getMainHandler().post(() -> handleWifiAvailable(appContext));
            }

            @Override
            public void onLinkPropertiesChanged(@NonNull Network network, @NonNull LinkProperties linkProperties) {
                getMainHandler().post(() -> handleLinkPropertiesChanged(appContext));
            }

            @Override
            public void onLost(@NonNull Network network) {
                getMainHandler().post(() -> handleWifiLost(appContext));
            }
        };

        try {
            cm.registerNetworkCallback(request, callback);
            activeCallback = callback;
            Log.i(TAG, "Registered Wi-Fi keep-alive NetworkCallback for Phone Wireless ADB");
        } catch (Exception e) {
            Log.w(TAG, "Unable to register Wi-Fi keep-alive NetworkCallback", e);
        }
    }

    public static synchronized void release(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        resetSessionTracking();

        if (activeCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            ConnectivityManager.NetworkCallback callback = activeCallback;
            activeCallback = null;
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(callback);
                    Log.i(TAG, "Unregistered Wi-Fi keep-alive NetworkCallback");
                } catch (Exception e) {
                    Log.w(TAG, "Unable to unregister Wi-Fi keep-alive NetworkCallback", e);
                }
            }
        }

        releaseMulticastLock();
        releaseWifiLock();
    }

    /**
     * Probes for the phone's own {@code _adb-tls-connect._tcp} mDNS service and, if it fails to
     * appear while Wireless ADB and Wi-Fi are both up, automatically cycles Wireless ADB
     * (bounded by {@link #MAX_CONSECUTIVE_PROBE_RECOVERIES} and {@link #AUTO_RECOVER_COOLDOWN_MS}).
     */
    public static void probeAndRecoverIfNeeded(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)
                || !AdbSettingsHelper.isWifiConnected(appContext)
                || WirelessAdbCycleHelper.isRestarting()) {
            return;
        }
        WirelessEndpointResolver.probeOnce(
                appContext,
                PROBE_RECOVERY_TIMEOUT_MS,
                (ip, port) -> onEndpointResolved(),
                () -> handleProbeTimeout(appContext)
        );
    }

    /**
     * Lightweight mDNS liveness check invoked periodically or on screen-on while
     * {@link WirelessKeepAliveService} is active. Cycles Wireless ADB if {@code adbd}
     * silently stopped advertising on the network.
     */
    public static void runLivenessCheckIfNeeded(Context context) {
        if (context == null) return;
        Context appContext = getAppContext(context);
        if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)
                || !AdbSettingsHelper.isWifiConnected(appContext)
                || WirelessAdbCycleHelper.isRestarting()) {
            return;
        }
        // Avoid redundant background probes while MainActivity is already actively discovering a valid port
        if (WirelessEndpointResolver.isForegroundDiscovering()
                && WirelessEndpointResolver.getCachedPort() > 0) {
            onEndpointResolved();
            return;
        }
        cancelLivenessRetry();
        final int prevPort = WirelessEndpointResolver.getCachedPort();
        WirelessEndpointResolver.probeOnce(
                appContext,
                LIVENESS_PROBE_TIMEOUT_MS,
                (ip, port) -> onEndpointResolved(),
                () -> {
                    if (prevPort > 0) {
                        scheduleLivenessConfirmationRetry(appContext);
                    } else {
                        handleProbeTimeout(appContext);
                    }
                }
        );
    }

    private static synchronized void scheduleLivenessConfirmationRetry(Context appContext) {
        cancelLivenessRetry();
        pendingLivenessRetryRunnable = () -> {
            synchronized (WirelessKeepAliveManager.class) {
                pendingLivenessRetryRunnable = null;
            }
            if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)
                    || !AdbSettingsHelper.isWifiConnected(appContext)
                    || WirelessAdbCycleHelper.isRestarting()) {
                return;
            }
            WirelessEndpointResolver.probeOnce(
                    appContext,
                    LIVENESS_PROBE_TIMEOUT_MS,
                    (ip, port) -> onEndpointResolved(),
                    () -> handleProbeTimeout(appContext)
            );
        };
        getMainHandler().postDelayed(pendingLivenessRetryRunnable, LIVENESS_RETRY_DELAY_MS);
    }

    private static void handleProbeTimeout(Context appContext) {
        synchronized (WirelessKeepAliveManager.class) {
            long nowElapsed = SystemClock.elapsedRealtime();
            boolean shouldRecover = shouldTriggerProbeRecovery(
                    isKeepAliveEnabled(appContext),
                    isAutoRecoverEnabled(appContext),
                    AdbSettingsHelper.hasSecureSettingsPermission(appContext),
                    AdbSettingsHelper.isWirelessAdbEnabled(appContext),
                    AdbSettingsHelper.isWifiConnected(appContext),
                    WirelessAdbCycleHelper.isRestarting(),
                    consecutiveProbeRecoveries,
                    MAX_CONSECUTIVE_PROBE_RECOVERIES,
                    nowElapsed,
                    lastAutoRecoverElapsedMs,
                    AUTO_RECOVER_COOLDOWN_MS
            );
            if (!shouldRecover) {
                return;
            }
            consecutiveProbeRecoveries++;
            lastAutoRecoverElapsedMs = nowElapsed;
        }
        Log.i(TAG, "Phone Wireless ADB mDNS service missing while Wi-Fi is up; auto-cycling Wireless ADB");
        WirelessAdbCycleHelper.restartWirelessAdb(appContext, null);
    }

    private static void acquireWifiLock(Context appContext) {
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "DebugPort:PhoneWifiWakeLock");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
                Log.i(TAG, "Acquired Phone WIFI_MODE_FULL_LOW_LATENCY lock");
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to acquire Phone WifiLock", e);
        }
    }

    private static void releaseWifiLock() {
        if (wifiLock != null) {
            try {
                if (wifiLock.isHeld()) {
                    wifiLock.release();
                    Log.i(TAG, "Released Phone WifiLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release Phone WifiLock", e);
            }
        }
    }

    private static void acquireMulticastLock(Context appContext) {
        try {
            if (multicastLock == null) {
                WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    multicastLock = wm.createMulticastLock("DebugPort:PhoneMulticastLock");
                    multicastLock.setReferenceCounted(false);
                }
            }
            if (multicastLock != null && !multicastLock.isHeld()) {
                multicastLock.acquire();
                Log.i(TAG, "Acquired Phone MulticastLock for mDNS discoverability");
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to acquire Phone MulticastLock", e);
        }
    }

    private static void releaseMulticastLock() {
        if (multicastLock != null) {
            try {
                if (multicastLock.isHeld()) {
                    multicastLock.release();
                    Log.i(TAG, "Released Phone MulticastLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release Phone MulticastLock", e);
            }
        }
    }

    private static synchronized void handleWifiAvailable(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        if (!AdbSettingsHelper.isWifiConnected(appContext)) {
            return;
        }
        cancelGraceTimeout();
        waitingForReconnect = false;

        boolean wirelessEnabled = AdbSettingsHelper.isWirelessAdbEnabled(appContext);
        boolean keepAlive = isKeepAliveEnabled(appContext);
        boolean autoRecover = isAutoRecoverEnabled(appContext);

        if (!wirelessEnabled
                && !WirelessAdbCycleHelper.isRestarting()
                && !(isSessionActive(appContext) && wifiLostInSession && autoRecover)) {
            onExplicitDisable(appContext);
            WirelessKeepAliveService.syncServiceState(appContext);
            return;
        }

        boolean hadBefore = hadWifiInSession;
        boolean lostBefore = wifiLostInSession;
        hadWifiInSession = true;
        wifiLostInSession = false;
        lastSessionWifiIpv4 = AdbSettingsHelper.getWifiIpv4Address(appContext);

        long nowElapsed = SystemClock.elapsedRealtime();
        if (shouldTriggerAutoRecover(
                keepAlive,
                autoRecover,
                AdbSettingsHelper.hasSecureSettingsPermission(appContext),
                hadBefore,
                lostBefore,
                nowElapsed,
                lastAutoRecoverElapsedMs,
                AUTO_RECOVER_COOLDOWN_MS
        )) {
            scheduleAutoRecoverCycle(appContext);
            return;
        }

        WirelessKeepAliveService.updateNotificationIfRunning(appContext);
        if (wirelessEnabled && WirelessEndpointResolver.getCachedPort() <= 0) {
            probeAndRecoverIfNeeded(appContext);
        }
    }

    private static synchronized void handleLinkPropertiesChanged(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        if (!isSessionActive(appContext)
                || !AdbSettingsHelper.isWirelessAdbEnabled(appContext)
                || WirelessAdbCycleHelper.isRestarting()) {
            return;
        }
        String currentIpv4 = AdbSettingsHelper.getWifiIpv4Address(appContext);
        if (didWifiIpChange(lastSessionWifiIpv4, currentIpv4)) {
            Log.i(TAG, "Phone Wi-Fi IP changed during active session; scheduling Wireless ADB cycle");
            lastSessionWifiIpv4 = currentIpv4;
            WirelessEndpointResolver.clearCache();
            long nowElapsed = SystemClock.elapsedRealtime();
            if (isKeepAliveEnabled(appContext)
                    && isAutoRecoverEnabled(appContext)
                    && AdbSettingsHelper.hasSecureSettingsPermission(appContext)
                    && (lastAutoRecoverElapsedMs <= 0L || (nowElapsed - lastAutoRecoverElapsedMs) >= AUTO_RECOVER_COOLDOWN_MS)) {
                scheduleAutoRecoverCycle(appContext);
            }
        } else if (currentIpv4 != null && !currentIpv4.isEmpty()) {
            lastSessionWifiIpv4 = currentIpv4;
        }
    }

    private static synchronized void handleWifiLost(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        cancelAutoRecoverSettle();

        if (!AdbSettingsHelper.isWifiConnected(appContext) && hadWifiInSession && isSessionActive(appContext)) {
            wifiLostInSession = true;
            if (isKeepAliveEnabled(appContext) && isAutoRecoverEnabled(appContext)) {
                armReconnectGraceWindow(appContext);
            } else {
                WirelessKeepAliveService.syncServiceState(appContext);
            }
        }
    }

    private static void armReconnectGraceWindow(Context appContext) {
        waitingForReconnect = true;
        cancelGraceTimeout();
        graceTimeoutRunnable = () -> {
            synchronized (WirelessKeepAliveManager.class) {
                graceTimeoutRunnable = null;
                if (!AdbSettingsHelper.isWifiConnected(appContext)
                        && !AdbSettingsHelper.isWirelessAdbEnabled(appContext)
                        && !WirelessAdbCycleHelper.isRestarting()) {
                    Log.i(TAG, "Phone Wi-Fi reconnect grace expired; releasing wake locks");
                    onExplicitDisable(appContext);
                    WirelessAutoDisableManager.updateAutoDisableState(appContext, false);
                    WirelessKeepAliveService.syncServiceState(appContext);
                }
            }
        };
        getMainHandler().postDelayed(graceTimeoutRunnable, WIFI_RECONNECT_GRACE_MS);
        WirelessKeepAliveService.updateNotificationIfRunning(appContext);
    }

    private static synchronized void scheduleAutoRecoverCycle(Context appContext) {
        cancelAutoRecoverSettle();
        autoRecoverSettleRunnable = () -> {
            synchronized (WirelessKeepAliveManager.class) {
                autoRecoverSettleRunnable = null;
                if (!isSessionActive(appContext)
                        || !isKeepAliveEnabled(appContext)
                        || !isAutoRecoverEnabled(appContext)
                        || !AdbSettingsHelper.hasSecureSettingsPermission(appContext)
                        || !AdbSettingsHelper.isWifiConnected(appContext)
                        || WirelessAdbCycleHelper.isRestarting()) {
                    return;
                }
                lastAutoRecoverElapsedMs = SystemClock.elapsedRealtime();
            }
            Log.i(TAG, "Phone Wi-Fi recovered/changed; auto-cycling Wireless ADB");
            WirelessAdbCycleHelper.restartWirelessAdb(appContext, null);
        };
        getMainHandler().postDelayed(autoRecoverSettleRunnable, AUTO_RECOVER_SETTLE_MS);
    }

    static boolean shouldTriggerAutoRecover(
            boolean keepAliveEnabled,
            boolean autoRecoverEnabled,
            boolean hasSecureSettingsPermission,
            boolean hadWifiInSession,
            boolean wifiLostInSession,
            long nowElapsedMs,
            long lastRecoverElapsedMs,
            long cooldownMs
    ) {
        if (!keepAliveEnabled || !autoRecoverEnabled || !hasSecureSettingsPermission) return false;
        if (!hadWifiInSession || !wifiLostInSession) return false;
        return lastRecoverElapsedMs <= 0L || (nowElapsedMs - lastRecoverElapsedMs) >= cooldownMs;
    }

    static boolean shouldTriggerProbeRecovery(
            boolean keepAliveEnabled,
            boolean autoRecoverEnabled,
            boolean hasSecureSettingsPermission,
            boolean wirelessAdbEnabled,
            boolean wifiConnected,
            boolean isRestarting,
            int consecutiveRecoveries,
            int maxConsecutiveRecoveries,
            long nowElapsedMs,
            long lastRecoverElapsedMs,
            long cooldownMs
    ) {
        if (!keepAliveEnabled || !autoRecoverEnabled || !hasSecureSettingsPermission) return false;
        if (!wirelessAdbEnabled || !wifiConnected || isRestarting) return false;
        if (consecutiveRecoveries >= maxConsecutiveRecoveries) return false;
        return lastRecoverElapsedMs <= 0L || (nowElapsedMs - lastRecoverElapsedMs) >= cooldownMs;
    }

    static boolean didWifiIpChange(@Nullable String previousIp, @Nullable String currentIp) {
        return previousIp != null && !previousIp.isEmpty()
                && currentIp != null && !currentIp.isEmpty()
                && !previousIp.equals(currentIp);
    }

    private static void resetSessionTracking() {
        cancelAutoRecoverSettle();
        cancelGraceTimeout();
        cancelLivenessRetry();
        hadWifiInSession = false;
        wifiLostInSession = false;
        waitingForReconnect = false;
        lastSessionWifiIpv4 = null;
        consecutiveProbeRecoveries = 0;
    }

    private static void cancelLivenessRetry() {
        if (pendingLivenessRetryRunnable != null) {
            getMainHandler().removeCallbacks(pendingLivenessRetryRunnable);
            pendingLivenessRetryRunnable = null;
        }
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

    private static Context getAppContext(Context context) {
        return context.getApplicationContext() != null ? context.getApplicationContext() : context;
    }

    @Nullable
    private static SharedPreferences getPrefs(Context context) {
        Context safeContext = AutoDisableManager.getSafeContext(context);
        return safeContext != null
                ? safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                : null;
    }
}
