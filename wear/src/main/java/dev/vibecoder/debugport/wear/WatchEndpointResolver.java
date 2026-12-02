package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

import dev.vibecoder.debugport.shared.WatchState;

/**
 * Resolves the watch's own dynamic Wireless Debugging TLS port (_adb-tls-connect._tcp)
 * on demand via mDNS without leaving background discovery running indefinitely.
 */
public class WatchEndpointResolver {

    private static final String TAG = "WatchEndpointResolver";
    private static final String SERVICE_TYPE = "_adb-tls-connect._tcp";
    private static final long RESOLVE_WATCHDOG_MS = 1500L;
    private static volatile Handler probeHandler;

    private static Handler getProbeHandler() {
        if (probeHandler == null) {
            synchronized (WatchEndpointResolver.class) {
                if (probeHandler == null) {
                    probeHandler = new Handler(Looper.getMainLooper());
                }
            }
        }
        return probeHandler;
    }

    public interface EndpointListener {
        void onEndpointUpdated(String ipAddress, int port);
    }

    private final Context appContext;
    private final NsdManager nsdManager;
    private final WifiManager wifiManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final EndpointListener listener;
    private final boolean isBackgroundProbe;

    private WifiManager.MulticastLock multicastLock;
    private NsdManager.DiscoveryListener discoveryListener;
    private boolean isDiscovering = false;
    private boolean isResolving = false;
    private int sessionId = 0;
    private int currentResolveSeq = 0;
    private int discoveryRetryCount = 0;
    private String activeServiceName = null;
    private final Deque<NsdServiceInfo> pendingResolves = new ArrayDeque<>();
    private final Set<String> retriedServiceNames = new HashSet<>();

    private static volatile String lastResolvedIp = null;
    private static volatile int lastResolvedPort = -1;
    private static volatile long lastResolvedAtElapsedMs = 0L;
    private static volatile boolean foregroundDiscovering = false;
    private static volatile String lastOwnServicePrefix = null;
    private static int activeProbeToken = 0;
    private static WatchEndpointResolver activeProbe = null;
    private static Runnable activeProbeTimeoutRunnable = null;

    public WatchEndpointResolver(Context context, EndpointListener listener) {
        this(context, listener, false);
    }

    private WatchEndpointResolver(Context context, EndpointListener listener, boolean isBackgroundProbe) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.nsdManager = appContext != null ? (NsdManager) appContext.getSystemService(Context.NSD_SERVICE) : null;
        this.wifiManager = appContext != null ? (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE) : null;
        this.listener = listener;
        this.isBackgroundProbe = isBackgroundProbe;
    }

    public static void clearCache() {
        lastResolvedIp = null;
        lastResolvedPort = -1;
        lastResolvedAtElapsedMs = 0L;
    }

    public static String getCachedIp() {
        return lastResolvedIp;
    }

    public static int getCachedPort() {
        return lastResolvedPort;
    }

    public static long getLastResolvedAtElapsedMs() {
        return lastResolvedAtElapsedMs;
    }

    public static boolean isForegroundDiscovering() {
        return foregroundDiscovering;
    }

    static String extractAdbInstancePrefix(String serviceName) {
        if (serviceName == null) return null;
        String trimmed = serviceName.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.startsWith("adb-")) {
            int lastDash = trimmed.lastIndexOf('-');
            if (lastDash > 4) {
                return trimmed.substring(0, lastDash + 1);
            }
        }
        return trimmed;
    }

    static boolean matchesOwnServicePrefix(String serviceName, String ownPrefix) {
        return ownPrefix != null
                && !ownPrefix.isEmpty()
                && serviceName != null
                && serviceName.trim().startsWith(ownPrefix);
    }

    /**
     * Runs a bounded one-shot mDNS probe for background Data Layer triggers,
     * stopping as soon as a valid port resolves or {@code timeoutMs} elapses.
     */
    public static void probeOnce(Context context, long timeoutMs, EndpointListener callback) {
        probeOnce(context, timeoutMs, callback, null);
    }

    /**
     * Runs a bounded one-shot mDNS probe, invoking {@code onTimeout} if no valid port
     * resolves before {@code timeoutMs} elapses.
     */
    public static void probeOnce(
            Context context,
            long timeoutMs,
            EndpointListener callback,
            Runnable onTimeout
    ) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        Handler handler = getProbeHandler();
        handler.post(() -> {
            stopActiveProbeImmediate();
            if (!WatchAdbHelper.isWirelessAdbEnabled(appCtx)) {
                clearCache();
                return;
            }
            final int probeToken = ++activeProbeToken;
            final boolean[] finished = {false};
            final WatchEndpointResolver[] holder = new WatchEndpointResolver[1];
            final Runnable timeoutRunnable = () -> {
                if (finished[0] || probeToken != activeProbeToken) return;
                finished[0] = true;
                if (activeProbe == holder[0]) {
                    activeProbe = null;
                    activeProbeTimeoutRunnable = null;
                }
                if (holder[0] != null) {
                    holder[0].stop();
                }
                if (onTimeout != null) {
                    onTimeout.run();
                }
            };
            holder[0] = new WatchEndpointResolver(appCtx, (ip, port) -> {
                if (finished[0] || probeToken != activeProbeToken) return;
                if (port > 0) {
                    finished[0] = true;
                    handler.removeCallbacks(timeoutRunnable);
                    if (activeProbe == holder[0]) {
                        activeProbe = null;
                        activeProbeTimeoutRunnable = null;
                    }
                    holder[0].stop();
                    if (callback != null) {
                        callback.onEndpointUpdated(ip, port);
                    }
                }
            }, true);
            activeProbe = holder[0];
            activeProbeTimeoutRunnable = timeoutRunnable;
            handler.postDelayed(timeoutRunnable, Math.max(1000L, timeoutMs));
            holder[0].start();
        });
    }

    public static void stopActiveProbe() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopActiveProbeImmediate();
        } else {
            getProbeHandler().post(WatchEndpointResolver::stopActiveProbeImmediate);
        }
    }

    private static void stopActiveProbeImmediate() {
        activeProbeToken++;
        if (activeProbeTimeoutRunnable != null) {
            getProbeHandler().removeCallbacks(activeProbeTimeoutRunnable);
            activeProbeTimeoutRunnable = null;
        }
        if (activeProbe != null) {
            activeProbe.stop();
            activeProbe = null;
        }
    }

    public void start() {
        if (appContext == null || nsdManager == null) return;
        if (isDiscovering) {
            String currentIp = WatchAdbHelper.getWifiIpAddress(appContext);
            if (currentIp != null && !currentIp.equals(lastResolvedIp)) {
                stop();
                mainHandler.postDelayed(this::start, 300);
            }
            return;
        }
        if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)) {
            clearCache();
            return;
        }

        final int currentSession = ++sessionId;
        discoveryRetryCount = 0;

        String currentIp = WatchAdbHelper.getWifiIpAddress(appContext);
        if (currentIp != null) {
            if (!currentIp.equals(lastResolvedIp)) {
                lastResolvedPort = -1;
                lastResolvedIp = currentIp;
            }
            if (!isBackgroundProbe) {
                notifyEndpoint(currentIp, lastResolvedPort);
            }
        }

        acquireMulticastLock();

        pendingResolves.clear();
        retriedServiceNames.clear();
        isResolving = false;
        activeServiceName = null;

        discoveryListener = new NsdManager.DiscoveryListener() {
            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                Log.w(TAG, "mDNS start discovery failed: " + errorCode);
                mainHandler.post(() -> {
                    if (currentSession != sessionId) return;
                    isDiscovering = false;
                    if (!isBackgroundProbe) foregroundDiscovering = false;
                    releaseMulticastLock();
                    if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE && discoveryRetryCount < 3) {
                        discoveryRetryCount++;
                        final int attempt = discoveryRetryCount;
                        mainHandler.postDelayed(() -> {
                            if (currentSession == sessionId && !isDiscovering) {
                                start();
                            }
                        }, 500L * attempt);
                    }
                });
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {
                mainHandler.post(() -> {
                    if (currentSession != sessionId) return;
                    isDiscovering = false;
                    if (!isBackgroundProbe) foregroundDiscovering = false;
                    releaseMulticastLock();
                });
            }

            @Override
            public void onDiscoveryStarted(String serviceType) {
                mainHandler.post(() -> {
                    if (currentSession == sessionId) {
                        isDiscovering = true;
                        if (!isBackgroundProbe) foregroundDiscovering = true;
                        discoveryRetryCount = 0;
                    } else {
                        try {
                            nsdManager.stopServiceDiscovery(this);
                        } catch (Exception ignored) {
                        }
                    }
                });
            }

            @Override
            public void onDiscoveryStopped(String serviceType) {
                mainHandler.post(() -> {
                    if (currentSession != sessionId) return;
                    isDiscovering = false;
                    if (!isBackgroundProbe) foregroundDiscovering = false;
                    releaseMulticastLock();
                });
            }

            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                if (serviceInfo == null || serviceInfo.getServiceType() == null) return;
                if (serviceInfo.getServiceType().contains("_adb-tls-connect")) {
                    mainHandler.post(() -> {
                        if (currentSession != sessionId || !isDiscovering) return;
                        String name = serviceInfo.getServiceName();
                        if (!isBackgroundProbe && name != null && name.equals(activeServiceName) && lastResolvedPort > 0) {
                            return;
                        }
                        for (NsdServiceInfo pending : pendingResolves) {
                            if (name != null && name.equals(pending.getServiceName())) {
                                return;
                            }
                        }
                        enqueueResolve(currentSession, serviceInfo);
                    });
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo serviceInfo) {
                if (serviceInfo == null) return;
                String lostName = serviceInfo.getServiceName();
                mainHandler.post(() -> {
                    if (currentSession != sessionId) return;
                    if (lostName != null && lostName.equals(activeServiceName)) {
                        activeServiceName = null;
                        lastResolvedPort = -1;
                        String ip = WatchAdbHelper.getWifiIpAddress(appContext);
                        notifyEndpoint(ip, -1);
                    }
                });
            }
        };

        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
            isDiscovering = true;
            if (!isBackgroundProbe) {
                foregroundDiscovering = true;
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to start NsdManager discovery", e);
            isDiscovering = false;
            if (!isBackgroundProbe) {
                foregroundDiscovering = false;
            }
            releaseMulticastLock();
        }
    }

    public void stop() {
        sessionId++;
        currentResolveSeq++;
        mainHandler.removeCallbacksAndMessages(null);
        pendingResolves.clear();
        retriedServiceNames.clear();
        isResolving = false;
        activeServiceName = null;

        if (isDiscovering && nsdManager != null && discoveryListener != null) {
            try {
                nsdManager.stopServiceDiscovery(discoveryListener);
            } catch (Exception ignored) {
            }
        }
        isDiscovering = false;
        if (!isBackgroundProbe) {
            foregroundDiscovering = false;
        }
        discoveryListener = null;
        releaseMulticastLock();
    }

    private void acquireMulticastLock() {
        try {
            if (wifiManager != null) {
                if (multicastLock == null) {
                    String lockTag = isBackgroundProbe ? "DebugPortWatchProbeMdnsLock" : "DebugPortWatchMdnsLock";
                    multicastLock = wifiManager.createMulticastLock(lockTag);
                    multicastLock.setReferenceCounted(false);
                }
                if (!multicastLock.isHeld()) {
                    multicastLock.acquire();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not acquire MulticastLock", e);
        }
    }

    private void releaseMulticastLock() {
        try {
            if (multicastLock != null && multicastLock.isHeld()) {
                multicastLock.release();
            }
        } catch (Exception ignored) {
        }
    }

    private void enqueueResolve(int expectedSession, NsdServiceInfo serviceInfo) {
        if (expectedSession != sessionId || !isDiscovering || nsdManager == null) return;
        if (matchesOwnServicePrefix(serviceInfo.getServiceName(), lastOwnServicePrefix)) {
            pendingResolves.addFirst(serviceInfo);
        } else {
            pendingResolves.addLast(serviceInfo);
        }
        drainResolveQueue(expectedSession);
    }

    @SuppressWarnings("deprecation")
    private void drainResolveQueue(int expectedSession) {
        if (expectedSession != sessionId || isResolving || !isDiscovering || nsdManager == null) return;
        NsdServiceInfo next = pendingResolves.pollFirst();
        if (next == null) return;

        isResolving = true;
        final int thisResolveSeq = ++currentResolveSeq;
        final Runnable watchdog = () -> {
            if (expectedSession == sessionId && thisResolveSeq == currentResolveSeq && isResolving) {
                isResolving = false;
                drainResolveQueue(expectedSession);
            }
        };
        mainHandler.postDelayed(watchdog, RESOLVE_WATCHDOG_MS);

        try {
            nsdManager.resolveService(next, new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    mainHandler.post(() -> {
                        mainHandler.removeCallbacks(watchdog);
                        if (expectedSession != sessionId || thisResolveSeq != currentResolveSeq) return;
                        isResolving = false;
                        String svcName = serviceInfo != null && serviceInfo.getServiceName() != null
                                ? serviceInfo.getServiceName()
                                : next.getServiceName();
                        if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE
                                && svcName != null
                                && retriedServiceNames.add(svcName)) {
                            mainHandler.postDelayed(() -> {
                                if (expectedSession != sessionId || !isDiscovering) return;
                                if (matchesOwnServicePrefix(svcName, lastOwnServicePrefix)) {
                                    pendingResolves.addFirst(next);
                                } else {
                                    pendingResolves.addLast(next);
                                }
                                drainResolveQueue(expectedSession);
                            }, 250);
                        } else {
                            drainResolveQueue(expectedSession);
                        }
                    });
                }

                @Override
                public void onServiceResolved(NsdServiceInfo resolvedInfo) {
                    if (resolvedInfo == null) {
                        mainHandler.post(() -> {
                            mainHandler.removeCallbacks(watchdog);
                            if (expectedSession != sessionId || thisResolveSeq != currentResolveSeq) return;
                            isResolving = false;
                            drainResolveQueue(expectedSession);
                        });
                        return;
                    }

                    InetAddress host = resolvedInfo.getHost();
                    int port = resolvedInfo.getPort();
                    String resolvedName = resolvedInfo.getServiceName();
                    boolean isOwnDevice = WatchAdbHelper.isOwnDeviceAddress(appContext, host);

                    mainHandler.post(() -> {
                        mainHandler.removeCallbacks(watchdog);
                        if (expectedSession != sessionId || thisResolveSeq != currentResolveSeq) return;
                        isResolving = false;
                        if (isOwnDevice && port > 0) {
                            String prefix = extractAdbInstancePrefix(resolvedName);
                            if (prefix != null) {
                                lastOwnServicePrefix = prefix;
                            }
                            String ipv4 = (host instanceof Inet4Address && !host.isLoopbackAddress())
                                    ? host.getHostAddress()
                                    : WatchAdbHelper.getWifiIpv4Address(appContext);
                            String displayIp = ipv4 != null ? ipv4 : (host != null ? host.getHostAddress() : null);
                            if (displayIp != null) {
                                displayIp = WatchState.formatHostAddress(displayIp);
                                activeServiceName = resolvedName;
                                lastResolvedIp = displayIp;
                                lastResolvedPort = port;
                                lastResolvedAtElapsedMs = SystemClock.elapsedRealtime();
                                pendingResolves.clear();
                                retriedServiceNames.clear();
                                notifyEndpoint(displayIp, port);
                                return;
                            }
                        }
                        drainResolveQueue(expectedSession);
                    });
                }
            });
        } catch (Exception e) {
            mainHandler.removeCallbacks(watchdog);
            if (thisResolveSeq == currentResolveSeq) {
                isResolving = false;
                mainHandler.post(() -> drainResolveQueue(expectedSession));
            }
        }
    }

    private void notifyEndpoint(String ip, int port) {
        if (listener != null) {
            mainHandler.post(() -> listener.onEndpointUpdated(ip, port));
        }
    }
}
