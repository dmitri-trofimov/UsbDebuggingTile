package dev.vibecoder.debugport;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

/**
 * Resolves the device's own dynamic Wireless Debugging TLS port (_adb-tls-connect._tcp)
 * strictly while foregrounded in MainActivity so zero background battery is used.
 */
public class WirelessEndpointResolver {

    private static final String TAG = "WirelessEndpointResolver";
    private static final String SERVICE_TYPE = "_adb-tls-connect._tcp";

    public interface EndpointListener {
        void onEndpointUpdated(String ipAddress, int port);
    }

    private final Context appContext;
    private final NsdManager nsdManager;
    private final WifiManager wifiManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final EndpointListener listener;

    private WifiManager.MulticastLock multicastLock;
    private NsdManager.DiscoveryListener discoveryListener;
    private boolean isDiscovering = false;
    private boolean isResolving = false;
    private int sessionId = 0;
    private int currentResolveSeq = 0;
    private int discoveryRetryCount = 0;
    private String activeServiceName = null;
    private final Queue<NsdServiceInfo> pendingResolves = new ArrayDeque<>();
    private final Set<String> retriedServiceNames = new HashSet<>();

    private static volatile String lastResolvedIp = null;
    private static volatile int lastResolvedPort = -1;

    public WirelessEndpointResolver(Context context, EndpointListener listener) {
        this.appContext = context.getApplicationContext();
        this.nsdManager = (NsdManager) appContext.getSystemService(Context.NSD_SERVICE);
        this.wifiManager = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
        this.listener = listener;
    }

    public static void clearCache() {
        lastResolvedIp = null;
        lastResolvedPort = -1;
    }

    public static String getCachedIp() {
        return lastResolvedIp;
    }

    public static int getCachedPort() {
        return lastResolvedPort;
    }

    public void start() {
        if (isDiscovering) {
            String currentIp = AdbSettingsHelper.getWifiIpv4Address(appContext);
            if (currentIp != null && !currentIp.equals(lastResolvedIp)) {
                stop();
                mainHandler.postDelayed(this::start, 300);
                return;
            } else {
                return;
            }
        }
        if (nsdManager == null) return;
        if (!AdbSettingsHelper.isWirelessAdbEnabled(appContext)) {
            clearCache();
            return;
        }

        final int currentSession = ++sessionId;
        discoveryRetryCount = 0;

        // Report current Wi-Fi IPv4 immediately (plus cached port if still valid for same IP)
        String currentIp = AdbSettingsHelper.getWifiIpv4Address(appContext);
        if (currentIp != null) {
            if (!currentIp.equals(lastResolvedIp)) {
                lastResolvedPort = -1;
                lastResolvedIp = currentIp;
            }
            notifyEndpoint(currentIp, lastResolvedPort);
        }

        try {
            if (wifiManager != null) {
                if (multicastLock == null) {
                    multicastLock = wifiManager.createMulticastLock("DebugPortAdbMdnsLock");
                    multicastLock.setReferenceCounted(false);
                }
                if (!multicastLock.isHeld()) {
                    multicastLock.acquire();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not acquire MulticastLock", e);
        }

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
                    releaseMulticastLock();
                });
            }

            @Override
            public void onDiscoveryStarted(String serviceType) {
                mainHandler.post(() -> {
                    if (currentSession == sessionId) {
                        isDiscovering = true;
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
                        if (name != null && name.equals(activeServiceName) && lastResolvedPort > 0) {
                            return; // Already resolved and active
                        }
                        for (NsdServiceInfo pending : pendingResolves) {
                            if (name != null && name.equals(pending.getServiceName())) {
                                return; // Already queued for resolution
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
                        String ip = AdbSettingsHelper.getWifiIpv4Address(appContext);
                        notifyEndpoint(ip, -1);
                    }
                });
            }
        };

        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
            isDiscovering = true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to start NsdManager discovery", e);
            isDiscovering = false;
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
        discoveryListener = null;
        releaseMulticastLock();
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
        pendingResolves.offer(serviceInfo);
        drainResolveQueue(expectedSession);
    }

    @SuppressWarnings("deprecation")
    private void drainResolveQueue(int expectedSession) {
        if (expectedSession != sessionId || isResolving || !isDiscovering || nsdManager == null) return;
        NsdServiceInfo next = pendingResolves.poll();
        if (next == null) return;

        isResolving = true;
        final int thisResolveSeq = ++currentResolveSeq;
        final Runnable watchdog = () -> {
            if (expectedSession == sessionId && thisResolveSeq == currentResolveSeq && isResolving) {
                Log.w(TAG, "mDNS resolveService timed out; recovering queue");
                isResolving = false;
                drainResolveQueue(expectedSession);
            }
        };
        mainHandler.postDelayed(watchdog, 4000);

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
                                pendingResolves.offer(next);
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
                    boolean isOwnDevice = AdbSettingsHelper.isOwnDeviceAddress(appContext, host);

                    mainHandler.post(() -> {
                        mainHandler.removeCallbacks(watchdog);
                        if (expectedSession != sessionId || thisResolveSeq != currentResolveSeq) return;
                        isResolving = false;
                        if (isOwnDevice && port > 0) {
                            String ipv4 = (host instanceof java.net.Inet4Address && !host.isLoopbackAddress())
                                    ? host.getHostAddress()
                                    : AdbSettingsHelper.getWifiIpv4Address(appContext);
                            String displayIp = ipv4 != null ? ipv4 : (host != null ? host.getHostAddress() : null);
                            if (displayIp != null) {
                                if (displayIp.contains(":") && !displayIp.startsWith("[")) {
                                    int scopeIdx = displayIp.indexOf('%');
                                    if (scopeIdx > 0) {
                                        displayIp = displayIp.substring(0, scopeIdx);
                                    }
                                    displayIp = "[" + displayIp + "]";
                                }
                                activeServiceName = resolvedName;
                                lastResolvedIp = displayIp;
                                lastResolvedPort = port;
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
                drainResolveQueue(expectedSession);
            }
        }
    }

    private void notifyEndpoint(String ip, int port) {
        if (listener != null) {
            mainHandler.post(() -> listener.onEndpointUpdated(ip, port));
        }
    }
}
