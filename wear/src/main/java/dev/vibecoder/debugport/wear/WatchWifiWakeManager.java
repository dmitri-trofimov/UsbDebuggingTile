package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.util.Log;

import androidx.annotation.NonNull;

/**
 * Requests an active {@link NetworkCapabilities#TRANSPORT_WIFI} network during a
 * Watch Wireless Debugging session so Wear OS wakes Wi-Fi from Bluetooth-only sleep,
 * and releases the request when the session ends.
 */
public final class WatchWifiWakeManager {

    private static final String TAG = "WatchWifiWakeManager";
    private static final long WAKE_PROBE_TIMEOUT_MS = 6000L;

    private static ConnectivityManager.NetworkCallback activeCallback;

    private WatchWifiWakeManager() {
    }

    public static synchronized boolean isAcquired() {
        return activeCallback != null;
    }

    public static synchronized void acquire(Context context) {
        if (context == null || activeCallback != null) return;
        Context appContext = context.getApplicationContext();
        ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();

        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                if (!WatchAdbHelper.isWirelessAdbEnabled(appContext)) {
                    release(appContext);
                    return;
                }
                WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
                if (WatchEndpointResolver.getCachedPort() <= 0) {
                    WatchEndpointResolver.probeOnce(
                            appContext,
                            WAKE_PROBE_TIMEOUT_MS,
                            (ip, port) -> WatchStateSyncHelper.syncStateToPhone(appContext, false, null)
                    );
                }
            }

            @Override
            public void onLost(@NonNull Network network) {
                WatchStateSyncHelper.syncStateToPhone(appContext, false, null);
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
        if (context == null || activeCallback == null) return;
        Context appContext = context.getApplicationContext();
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
}
