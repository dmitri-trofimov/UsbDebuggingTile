package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

import dev.vibecoder.debugport.shared.WatchBridgeContract;

/**
 * Requests an active {@link NetworkCapabilities#TRANSPORT_WIFI} network and holds both a
 * low-latency {@link WifiManager.WifiLock} and a {@link WifiManager.MulticastLock} during a
 * Watch Wireless Debugging session so Wear OS keeps Wi-Fi and inbound mDNS query reception
 * active across screen-off sleep, delays initial enable until Wi-Fi is connected, and cycles
 * Wireless ADB if Wi-Fi drops/roams or mDNS stops advertising.
 */
public final class WatchWifiWakeManager {

    private static final String TAG = "WatchWifiWakeManager";
    private static final String PREFS_NAME = "debugport_watch_prefs";
    private static final String KEY_KEEP_WIFI_AWAKE = "key_watch_keep_wifi_awake";
    private static final String KEY_AUTO_RECOVER_ADB = "key_watch_auto_recover_adb";
    private static final String KEY_SESSION_ACTIVE = "key_watch_wifi_session_active";

    private static final long PROBE_RECOVERY_TIMEOUT_MS = 7500L;
    private static final long LIVENESS_PROBE_TIMEOUT_MS = 7000L;
    private static final long LIVENESS_RETRY_DELAY_MS = 3000L;
    private static final long AUTO_RECOVER_SETTLE_MS = 1200L;
    private static final long INITIAL_ENABLE_SETTLE_MS = 500L;
    private static final long INITIAL_ENABLE_IP_POLL_MS = 500L;
    private static final long INITIAL_WIFI_CONNECT_TIMEOUT_MS = 20_000L;
    private static final long ENABLE_VERIFY_DELAY_MS = 700L;
    private static final long WIFI_PULSE_INITIAL_DELAY_MS = 3000L;
    private static final long WIFI_PULSE_INTERVAL_MS = 7000L;
    private static final int WIFI_DISCARD_PORT = 9;
    private static final long MAX_SESSION_WAKE_LOCK_MS = 4L * 60L * 60L * 1000L;
    static final long AUTO_RECOVER_COOLDOWN_MS = 15_000L;
    private static final long WIFI_RECONNECT_GRACE_MS = 60_000L;
    static final int MAX_CONSECUTIVE_PROBE_RECOVERIES = 2;

    private static volatile Handler mainHandler;
    private static HandlerThread pulseThread;
    private static Handler pulseHandler;
    private static Runnable pulseRunnable;

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    private static ConnectivityManager.NetworkCallback activeCallback;
    private static PowerManager.WakeLock cpuWakeLock;
    private static WifiManager.WifiLock wifiLock;
    private static WifiManager.WifiLock wifiHighPerfLock;
    private static WifiManager.MulticastLock multicastLock;
    private static boolean hadWifiInSession = false;
    private static boolean wifiLostInSession = false;
    private static volatile boolean waitingForReconnect = false;
    private static volatile boolean pendingWifiEnable = false;
    @Nullable
    private static String pendingEnableNodeId = null;
    @Nullable
    private static Runnable pendingStateChangedCallback = null;
    @Nullable
    private static String lastSessionWifiIpv4 = null;
    private static int consecutiveProbeRecoveries = 0;
    private static long lastAutoRecoverElapsedMs = 0L;
    private static Runnable autoRecoverSettleRunnable;
    private static Runnable graceTimeoutRunnable;
    private static Runnable pendingWifiEnableTimeoutRunnable;
    private static Runnable pendingInitialEnableSettleRunnable;
    private static Runnable pendingEnableVerifyRunnable;
    private static Runnable pendingLivenessRetryRunnable;

    private WatchWifiWakeManager() {
    }

    public static synchronized boolean isAcquired() {
        return activeCallback != null;
    }

    public static boolean isWaitingForWifiReconnect() {
        return waitingForReconnect;
    }

    public static boolean isPendingWifiEnable() {
        return pendingWifiEnable;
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
            cancelPendingWifiEnable();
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
        if (WatchAdbHelper.isWifiConnected(appContext)) {
            hadWifiInSession = true;
            wifiLostInSession = false;
            lastSessionWifiIpv4 = WatchAdbHelper.getWifiIpv4Address(appContext);
        }
    }

    public static synchronized void resetProbeRecoveryCounter() {
        consecutiveProbeRecoveries = 0;
    }

    public static synchronized void onEndpointResolved() {
        consecutiveProbeRecoveries = 0;
    }

    public static synchronized void beginPendingWifiEnable(
            Context context,
            @Nullable String preferredNodeId,
            @Nullable Runnable onStateChanged
    ) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();

        cancelAutoRecoverSettle();
        cancelGraceTimeout();
        cancelPendingWifiEnableTimers();
        cancelPendingEnableVerify();

        pendingWifiEnable = true;
        pendingEnableNodeId = preferredNodeId;
        pendingStateChangedCallback = onStateChanged;
        consecutiveProbeRecoveries = 0;
        waitingForReconnect = false;

        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_SESSION_ACTIVE, true).apply();
        }

        pendingWifiEnableTimeoutRunnable = () -> handlePendingWifiEnableTimeout(appContext);
        getMainHandler().postDelayed(pendingWifiEnableTimeoutRunnable, INITIAL_WIFI_CONNECT_TIMEOUT_MS);

        WatchWifiWakeService.syncServiceState(appContext);

        if (WatchAdbHelper.isWifiConnected(appContext)) {
            scheduleCompletePendingWifiEnable(appContext);
        }
    }

    public static synchronized void cancelPendingWifiEnable() {
        pendingWifiEnable = false;
        pendingEnableNodeId = null;
        pendingStateChangedCallback = null;
        cancelPendingWifiEnableTimers();
        cancelPendingEnableVerify();
    }

    public static synchronized void onExplicitDisable(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        cancelPendingWifiEnable();
        cancelLivenessRetry();
        SharedPreferences prefs = getPrefs(appContext);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_SESSION_ACTIVE, false).apply();
        }
        resetSessionTracking();
        release(appContext);
    }

    /**
     * Called when {@code adb_wifi_enabled} drops to 0 externally while Wi-Fi is disconnected
     * during an active auto-recover session, arming the reconnect grace window if not already armed.
     */
    public static synchronized void onExternalDisableWhileWifiDown(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (!isKeepWifiAwakeEnabled(appContext)
                || !isAutoRecoverAdbEnabled(appContext)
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
        Context appContext = context.getApplicationContext();
        if (!isKeepWifiAwakeEnabled(appContext)) {
            release(appContext);
            return;
        }

        acquireCpuWakeLock(appContext);
        acquireWifiLock(appContext);
        acquireMulticastLock(appContext);
        startRadioKeepAlivePulse(appContext);

        if (activeCallback != null) {
            return;
        }

        ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        if (WatchAdbHelper.isWifiConnected(appContext)) {
            hadWifiInSession = true;
            wifiLostInSession = false;
            lastSessionWifiIpv4 = WatchAdbHelper.getWifiIpv4Address(appContext);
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
            public void onLinkPropertiesChanged(@NonNull Network network, @NonNull LinkProperties linkProperties) {
                getMainHandler().post(() -> handleLinkPropertiesChanged(appContext));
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
        cancelLivenessRetry();
        stopRadioKeepAlivePulse();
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

        releaseMulticastLock();
        releaseWifiLock();
        releaseCpuWakeLock();
    }

    /**
     * Probes for the watch's own {@code _adb-tls-connect._tcp} mDNS service and, if it fails to
     * appear while Wireless ADB and Wi-Fi are both up, automatically cycles Wireless ADB once
     * (bounded by {@link #MAX_CONSECUTIVE_PROBE_RECOVERIES} and {@link #AUTO_RECOVER_COOLDOWN_MS}).
     */
    public static void probeAndRecoverIfNeeded(Context context, @Nullable String preferredNodeId) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)
                || !WatchAdbHelper.isWifiConnected(appContext)
                || WatchAdbCycleHelper.isRestarting()
                || pendingWifiEnable) {
            return;
        }
        WatchEndpointResolver.probeOnce(
                appContext,
                PROBE_RECOVERY_TIMEOUT_MS,
                (ip, port) -> {
                    onEndpointResolved();
                    WatchStateSyncHelper.syncStateToPhone(appContext, false, preferredNodeId);
                },
                () -> handleProbeTimeout(appContext, preferredNodeId)
        );
    }

    /**
     * Lightweight mDNS liveness check invoked periodically or on screen-on while
     * {@link WatchWifiWakeService} is active. Only syncs to the phone if the endpoint changed,
     * and cycles Wireless ADB if {@code adbd} silently stopped advertising.
     */
    public static void runLivenessCheckIfNeeded(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)
                || !WatchAdbHelper.isWifiConnected(appContext)
                || WatchAdbCycleHelper.isRestarting()
                || pendingWifiEnable) {
            return;
        }
        if (WatchEndpointResolver.isForegroundDiscovering()
                && WatchEndpointResolver.getCachedPort() > 0) {
            onEndpointResolved();
            return;
        }
        cancelLivenessRetry();
        final String prevIp = WatchEndpointResolver.getCachedIp();
        final int prevPort = WatchEndpointResolver.getCachedPort();
        WatchEndpointResolver.probeOnce(
                appContext,
                LIVENESS_PROBE_TIMEOUT_MS,
                (ip, port) -> {
                    onEndpointResolved();
                    if (port != prevPort || (ip != null && !ip.equals(prevIp))) {
                        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
                    }
                },
                () -> {
                    if (prevPort > 0) {
                        scheduleLivenessConfirmationRetry(appContext, prevIp, prevPort);
                    } else {
                        handleProbeTimeout(appContext, null);
                    }
                }
        );
    }

    private static synchronized void scheduleLivenessConfirmationRetry(
            Context appContext,
            @Nullable String prevIp,
            int prevPort
    ) {
        cancelLivenessRetry();
        pendingLivenessRetryRunnable = () -> {
            synchronized (WatchWifiWakeManager.class) {
                pendingLivenessRetryRunnable = null;
            }
            if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)
                    || !WatchAdbHelper.isWifiConnected(appContext)
                    || WatchAdbCycleHelper.isRestarting()
                    || pendingWifiEnable) {
                return;
            }
            WatchEndpointResolver.probeOnce(
                    appContext,
                    LIVENESS_PROBE_TIMEOUT_MS,
                    (ip, port) -> {
                        onEndpointResolved();
                        if (port != prevPort || (ip != null && !ip.equals(prevIp))) {
                            WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
                        }
                    },
                    () -> handleProbeTimeout(appContext, null)
            );
        };
        getMainHandler().postDelayed(pendingLivenessRetryRunnable, LIVENESS_RETRY_DELAY_MS);
    }

    private static void handleProbeTimeout(Context appContext, @Nullable String preferredNodeId) {
        synchronized (WatchWifiWakeManager.class) {
            long nowElapsed = SystemClock.elapsedRealtime();
            boolean shouldRecover = shouldTriggerProbeRecovery(
                    isKeepWifiAwakeEnabled(appContext),
                    isAutoRecoverAdbEnabled(appContext),
                    WatchAdbHelper.isWirelessAdbEnabled(appContext),
                    WatchAdbHelper.isWifiConnected(appContext),
                    WatchAdbCycleHelper.isRestarting(),
                    pendingWifiEnable,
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
        Log.i(TAG, "Wireless ADB mDNS service missing while Wi-Fi is up; auto-cycling Wireless ADB");
        WatchAdbCycleHelper.restartWirelessAdb(appContext, preferredNodeId, null);
    }

    private static void acquireCpuWakeLock(Context appContext) {
        try {
            if (cpuWakeLock == null) {
                PowerManager pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    cpuWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DebugPort:WatchWifiSessionWakeLock");
                    cpuWakeLock.setReferenceCounted(false);
                }
            }
            if (cpuWakeLock != null) {
                cpuWakeLock.acquire(MAX_SESSION_WAKE_LOCK_MS);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to acquire Watch CPU WakeLock", e);
        }
    }

    private static void releaseCpuWakeLock() {
        if (cpuWakeLock != null) {
            try {
                if (cpuWakeLock.isHeld()) {
                    cpuWakeLock.release();
                    Log.i(TAG, "Released Watch CPU WakeLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release Watch CPU WakeLock", e);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static void acquireWifiLock(Context appContext) {
        try {
            WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                if (wifiLock == null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "DebugPort:WatchWifiWakeLock");
                    wifiLock.setReferenceCounted(false);
                }
                if (wifiHighPerfLock == null) {
                    wifiHighPerfLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DebugPort:WatchWifiHighPerfLock");
                    wifiHighPerfLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
                Log.i(TAG, "Acquired WIFI_MODE_FULL_LOW_LATENCY lock");
            }
            if (wifiHighPerfLock != null && !wifiHighPerfLock.isHeld()) {
                wifiHighPerfLock.acquire();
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
        if (wifiHighPerfLock != null) {
            try {
                if (wifiHighPerfLock.isHeld()) {
                    wifiHighPerfLock.release();
                    Log.i(TAG, "Released HighPerf WifiLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release HighPerf WifiLock", e);
            }
        }
    }

    private static synchronized void startRadioKeepAlivePulse(Context appContext) {
        if (pulseThread == null || !pulseThread.isAlive()) {
            pulseThread = new HandlerThread("DebugPortWatchWifiPulse");
            pulseThread.setDaemon(true);
            pulseThread.start();
            pulseHandler = new Handler(pulseThread.getLooper());
        }
        if (pulseHandler == null) return;
        if (pulseRunnable != null) {
            pulseHandler.removeCallbacks(pulseRunnable);
        }
        pulseRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isAcquired()) {
                    return;
                }
                sendGatewayKeepAlivePulse(appContext);
                Handler h = pulseHandler;
                if (h != null && isAcquired()) {
                    h.postDelayed(this, WIFI_PULSE_INTERVAL_MS);
                }
            }
        };
        pulseHandler.postDelayed(pulseRunnable, WIFI_PULSE_INITIAL_DELAY_MS);
    }

    private static synchronized void stopRadioKeepAlivePulse() {
        if (pulseHandler != null && pulseRunnable != null) {
            pulseHandler.removeCallbacks(pulseRunnable);
        }
        pulseRunnable = null;
    }

    private static void sendGatewayKeepAlivePulse(Context appContext) {
        if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)) {
            return;
        }
        Network wifiNetwork = WatchAdbHelper.getActiveWifiNetwork(appContext);
        InetAddress gateway = WatchAdbHelper.getWifiGatewayIpv4(appContext);
        if (wifiNetwork == null || gateway == null) {
            return;
        }
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(500);
            wifiNetwork.bindSocket(socket);
            byte[] payload = new byte[]{0};
            socket.send(new DatagramPacket(payload, payload.length, gateway, WIFI_DISCARD_PORT));
        } catch (Exception ignored) {
        }
    }

    private static void acquireMulticastLock(Context appContext) {
        try {
            if (multicastLock == null) {
                WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    multicastLock = wm.createMulticastLock("DebugPort:WatchMulticastLock");
                    multicastLock.setReferenceCounted(false);
                }
            }
            if (multicastLock != null && !multicastLock.isHeld()) {
                multicastLock.acquire();
                Log.i(TAG, "Acquired Watch MulticastLock for mDNS discoverability");
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to acquire Watch MulticastLock", e);
        }
    }

    private static void releaseMulticastLock() {
        if (multicastLock != null) {
            try {
                if (multicastLock.isHeld()) {
                    multicastLock.release();
                    Log.i(TAG, "Released Watch MulticastLock");
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to release Watch MulticastLock", e);
            }
        }
    }

    private static synchronized void handleWifiAvailable(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        cancelGraceTimeout();
        waitingForReconnect = false;

        if (pendingWifiEnable && WatchAdbHelper.isWifiConnected(appContext)) {
            scheduleCompletePendingWifiEnable(appContext);
            return;
        }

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
        lastSessionWifiIpv4 = WatchAdbHelper.getWifiIpv4Address(appContext);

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
            scheduleAutoRecoverCycle(appContext, null);
            return;
        }

        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
        if (wirelessEnabled && WatchEndpointResolver.getCachedPort() <= 0) {
            probeAndRecoverIfNeeded(appContext, null);
        }
    }

    private static synchronized void handleLinkPropertiesChanged(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        if (pendingWifiEnable && WatchAdbHelper.isWifiConnected(appContext)) {
            String ip = WatchAdbHelper.getWifiIpAddress(appContext);
            if (ip != null && !ip.isEmpty()) {
                scheduleCompletePendingWifiEnable(appContext);
            }
            return;
        }
        if (!isSessionActive(appContext)
                || !WatchAdbHelper.isWirelessAdbEnabled(appContext)
                || WatchAdbCycleHelper.isRestarting()) {
            return;
        }
        String currentIpv4 = WatchAdbHelper.getWifiIpv4Address(appContext);
        if (didWifiIpChange(lastSessionWifiIpv4, currentIpv4)) {
            Log.i(TAG, "Watch Wi-Fi IP changed during active session; scheduling Wireless ADB cycle");
            lastSessionWifiIpv4 = currentIpv4;
            WatchEndpointResolver.clearCache();
            long nowElapsed = SystemClock.elapsedRealtime();
            if (isKeepWifiAwakeEnabled(appContext)
                    && isAutoRecoverAdbEnabled(appContext)
                    && (lastAutoRecoverElapsedMs <= 0L || (nowElapsed - lastAutoRecoverElapsedMs) >= AUTO_RECOVER_COOLDOWN_MS)) {
                scheduleAutoRecoverCycle(appContext, null);
            }
        } else if (didWifiIpAppear(lastSessionWifiIpv4, currentIpv4)) {
            lastSessionWifiIpv4 = currentIpv4;
            WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
            if (WatchEndpointResolver.getCachedPort() <= 0) {
                probeAndRecoverIfNeeded(appContext, null);
            }
        } else if (currentIpv4 != null && !currentIpv4.isEmpty()) {
            lastSessionWifiIpv4 = currentIpv4;
        }
    }

    private static synchronized void scheduleAutoRecoverCycle(Context appContext, @Nullable String preferredNodeId) {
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
            Log.i(TAG, "Watch Wi-Fi recovered/changed; auto-cycling Wireless ADB");
            WatchAdbCycleHelper.restartWirelessAdb(appContext, preferredNodeId, null);
        };
        getMainHandler().postDelayed(autoRecoverSettleRunnable, AUTO_RECOVER_SETTLE_MS);
    }

    private static synchronized void scheduleCompletePendingWifiEnable(Context appContext) {
        if (!pendingWifiEnable) return;
        if (pendingInitialEnableSettleRunnable != null) {
            getMainHandler().removeCallbacks(pendingInitialEnableSettleRunnable);
            pendingInitialEnableSettleRunnable = null;
        }
        boolean hasIp = WatchAdbHelper.getWifiIpAddress(appContext) != null;
        if (hasIp) {
            pendingInitialEnableSettleRunnable = () -> completePendingWifiEnable(appContext, false);
            getMainHandler().postDelayed(pendingInitialEnableSettleRunnable, INITIAL_ENABLE_SETTLE_MS);
        } else if (WatchAdbHelper.isWifiConnected(appContext)) {
            pendingInitialEnableSettleRunnable = () -> scheduleCompletePendingWifiEnable(appContext);
            getMainHandler().postDelayed(pendingInitialEnableSettleRunnable, INITIAL_ENABLE_IP_POLL_MS);
        }
    }

    private static void completePendingWifiEnable(Context appContext, boolean allowWithoutIp) {
        String nodeId;
        Runnable stateChangedCb;
        synchronized (WatchWifiWakeManager.class) {
            pendingInitialEnableSettleRunnable = null;
            if (!pendingWifiEnable) {
                return;
            }
            if (!WatchAdbHelper.isWifiConnected(appContext)) {
                return;
            }
            if (!allowWithoutIp && WatchAdbHelper.getWifiIpAddress(appContext) == null) {
                scheduleCompletePendingWifiEnable(appContext);
                return;
            }
            pendingWifiEnable = false;
            nodeId = pendingEnableNodeId;
            pendingEnableNodeId = null;
            stateChangedCb = pendingStateChangedCallback;
            pendingStateChangedCallback = null;
            if (pendingWifiEnableTimeoutRunnable != null) {
                getMainHandler().removeCallbacks(pendingWifiEnableTimeoutRunnable);
                pendingWifiEnableTimeoutRunnable = null;
            }
            hadWifiInSession = true;
            wifiLostInSession = false;
            lastSessionWifiIpv4 = WatchAdbHelper.getWifiIpv4Address(appContext);
        }

        if (!WatchAdbHelper.hasSecureSettingsPermission(appContext)) {
            onExplicitDisable(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchStateSyncHelper.syncStateToPhone(appContext, false, nodeId);
            if (stateChangedCb != null) stateChangedCb.run();
            return;
        }

        if (WatchAdbHelper.isWirelessAdbEnabled(appContext)) {
            WatchAdbCycleHelper.restartWirelessAdb(appContext, nodeId, stateChangedCb);
            return;
        }

        try {
            WatchAdbHelper.setWirelessAdbEnabled(appContext, true);
        } catch (Exception e) {
            Log.w(TAG, "Failed to enable adb_wifi_enabled after Wi-Fi connected", e);
            onExplicitDisable(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchStateSyncHelper.syncStateToPhone(appContext, false, nodeId);
            if (stateChangedCb != null) stateChangedCb.run();
            return;
        }

        boolean immediateReverted = WatchAdbHelper.didEnableRevert(
                true,
                WatchAdbHelper.isWirelessAdbEnabled(appContext)
        );
        if (immediateReverted) {
            onExplicitDisable(appContext);
            WatchAutoDisableManager.cancelTimeout(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchStateSyncHelper.syncStateToPhone(appContext, true, nodeId);
            if (stateChangedCb != null) stateChangedCb.run();
            return;
        }

        WatchAutoDisableManager.updateAutoDisableState(appContext, true);
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, nodeId);
        if (stateChangedCb != null) stateChangedCb.run();

        probeAndRecoverIfNeeded(appContext, nodeId);

        synchronized (WatchWifiWakeManager.class) {
            cancelPendingEnableVerify();
            pendingEnableVerifyRunnable = () -> {
                synchronized (WatchWifiWakeManager.class) {
                    pendingEnableVerifyRunnable = null;
                }
                if (WatchAdbHelper.didEnableRevert(true, WatchAdbHelper.isWirelessAdbEnabled(appContext))) {
                    WatchEndpointResolver.stopActiveProbe();
                    WatchEndpointResolver.clearCache();
                    onExplicitDisable(appContext);
                    WatchAutoDisableManager.cancelTimeout(appContext);
                    WatchWifiWakeService.syncServiceState(appContext);
                    WatchStateSyncHelper.syncStateToPhone(appContext, true, nodeId);
                    if (stateChangedCb != null) stateChangedCb.run();
                }
            };
            getMainHandler().postDelayed(pendingEnableVerifyRunnable, ENABLE_VERIFY_DELAY_MS);
        }
    }

    private static void handlePendingWifiEnableTimeout(Context appContext) {
        String nodeId;
        Runnable stateChangedCb;
        synchronized (WatchWifiWakeManager.class) {
            pendingWifiEnableTimeoutRunnable = null;
            if (!pendingWifiEnable) {
                return;
            }
            if (WatchAdbHelper.isWifiConnected(appContext)) {
                if (WatchAdbHelper.getWifiIpAddress(appContext) != null) {
                    scheduleCompletePendingWifiEnable(appContext);
                } else {
                    completePendingWifiEnable(appContext, true);
                }
                return;
            }
            pendingWifiEnable = false;
            nodeId = pendingEnableNodeId;
            pendingEnableNodeId = null;
            stateChangedCb = pendingStateChangedCallback;
            pendingStateChangedCallback = null;
            if (pendingInitialEnableSettleRunnable != null) {
                getMainHandler().removeCallbacks(pendingInitialEnableSettleRunnable);
                pendingInitialEnableSettleRunnable = null;
            }
        }
        Log.i(TAG, "Watch Wi-Fi did not connect within timeout; cancelling pending Wireless ADB enable");
        onExplicitDisable(appContext);
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, nodeId);
        if (stateChangedCb != null) stateChangedCb.run();
    }

    private static synchronized void handleWifiLost(Context appContext) {
        if (activeCallback == null) {
            return;
        }
        cancelAutoRecoverSettle();
        cancelLivenessRetry();
        if (pendingInitialEnableSettleRunnable != null) {
            getMainHandler().removeCallbacks(pendingInitialEnableSettleRunnable);
            pendingInitialEnableSettleRunnable = null;
        }
        if (pendingWifiEnable) {
            return;
        }

        if (!WatchAdbHelper.isWifiConnected(appContext) && hadWifiInSession && isSessionActive(appContext)) {
            wifiLostInSession = true;
            if (isKeepWifiAwakeEnabled(appContext) && isAutoRecoverAdbEnabled(appContext)) {
                armReconnectGraceWindow(appContext);
            }
        }
        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
    }

    private static void armReconnectGraceWindow(Context appContext) {
        waitingForReconnect = true;
        cancelGraceTimeout();
        graceTimeoutRunnable = () -> {
            synchronized (WatchWifiWakeManager.class) {
                graceTimeoutRunnable = null;
                if (!WatchAdbHelper.isWifiConnected(appContext)
                        && !WatchAdbHelper.isWirelessAdbEnabled(appContext)
                        && !WatchAdbCycleHelper.isRestarting()
                        && !pendingWifiEnable) {
                    Log.i(TAG, "Watch Wi-Fi reconnect grace expired; releasing wake locks");
                    onExplicitDisable(appContext);
                    WatchWifiWakeService.syncServiceState(appContext);
                    WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
                }
            }
        };
        getMainHandler().postDelayed(graceTimeoutRunnable, WIFI_RECONNECT_GRACE_MS);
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

    static boolean shouldTriggerProbeRecovery(
            boolean keepWifiAwakeEnabled,
            boolean autoRecoverEnabled,
            boolean wirelessAdbEnabled,
            boolean wifiConnected,
            boolean isRestarting,
            boolean isPendingWifiEnable,
            int consecutiveRecoveries,
            int maxConsecutiveRecoveries,
            long nowElapsedMs,
            long lastRecoverElapsedMs,
            long cooldownMs
    ) {
        if (!keepWifiAwakeEnabled || !autoRecoverEnabled) return false;
        if (!wirelessAdbEnabled || !wifiConnected) return false;
        if (isRestarting || isPendingWifiEnable) return false;
        if (consecutiveRecoveries >= maxConsecutiveRecoveries) return false;
        return lastRecoverElapsedMs <= 0L || (nowElapsedMs - lastRecoverElapsedMs) >= cooldownMs;
    }

    static boolean didWifiIpChange(@Nullable String previousIp, @Nullable String currentIp) {
        return previousIp != null && !previousIp.isEmpty()
                && currentIp != null && !currentIp.isEmpty()
                && !previousIp.equals(currentIp);
    }

    static boolean didWifiIpAppear(@Nullable String previousIp, @Nullable String currentIp) {
        return (previousIp == null || previousIp.isEmpty())
                && currentIp != null && !currentIp.isEmpty();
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

    private static void cancelPendingWifiEnableTimers() {
        if (pendingWifiEnableTimeoutRunnable != null) {
            getMainHandler().removeCallbacks(pendingWifiEnableTimeoutRunnable);
            pendingWifiEnableTimeoutRunnable = null;
        }
        if (pendingInitialEnableSettleRunnable != null) {
            getMainHandler().removeCallbacks(pendingInitialEnableSettleRunnable);
            pendingInitialEnableSettleRunnable = null;
        }
    }

    private static void cancelPendingEnableVerify() {
        if (pendingEnableVerifyRunnable != null) {
            getMainHandler().removeCallbacks(pendingEnableVerifyRunnable);
            pendingEnableVerifyRunnable = null;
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
