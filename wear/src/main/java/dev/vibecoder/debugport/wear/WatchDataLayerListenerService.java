package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

import dev.vibecoder.debugport.shared.WatchBridgeContract;

/**
 * Background Wearable Data Layer receiver on the watch that responds to
 * status requests and Wireless Debugging toggle commands from the paired phone.
 */
public class WatchDataLayerListenerService extends WearableListenerService {

    private static final String TAG = "WatchDataListenerSvc";
    private static final long ENABLE_VERIFY_DELAY_MS = 700L;
    private static final long ENDPOINT_PROBE_TIMEOUT_MS = 6000L;

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static Runnable pendingVerifyRunnable;

    @Override
    public void onMessageReceived(@NonNull MessageEvent messageEvent) {
        String path = messageEvent.getPath();
        String sourceNodeId = messageEvent.getSourceNodeId();

        if (WatchBridgeContract.PATH_REQUEST_STATUS.equals(path)) {
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            if (WatchAdbHelper.isWirelessAdbEnabled(this)
                    && WatchAdbHelper.isWifiConnected(this)
                    && WatchEndpointResolver.getCachedPort() <= 0) {
                final Context appContext = getApplicationContext();
                WatchEndpointResolver.probeOnce(
                        appContext,
                        ENDPOINT_PROBE_TIMEOUT_MS,
                        (ip, port) -> WatchStateSyncHelper.syncStateToPhone(appContext, false, sourceNodeId)
                );
            }
            return;
        }

        if (WatchBridgeContract.PATH_TOGGLE_WIRELESS_ADB.equals(path)) {
            boolean targetState = !WatchAdbHelper.isWirelessAdbEnabled(this);
            applyWirelessAdbState(targetState, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_WIRELESS_ADB.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            boolean targetState = "1".equals(payload) || "true".equalsIgnoreCase(payload);
            applyWirelessAdbState(targetState, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_AUTO_DISABLE.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            applyAutoDisableConfig(payload, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_WIFI_KEEP_ALIVE.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            applyWifiKeepAliveConfig(payload, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_RESTART_WIRELESS_ADB.equals(path)) {
            if (!WatchAdbCycleHelper.restartWirelessAdb(this, sourceNodeId, null)) {
                WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            }
        }
    }

    private void applyWifiKeepAliveConfig(String payload, String sourceNodeId) {
        String[] parts = payload.split(",", 2);
        boolean keepWifiAwake = parts.length > 0
                ? ("1".equals(parts[0].trim()) || "true".equalsIgnoreCase(parts[0].trim()))
                : WatchBridgeContract.DEFAULT_KEEP_WIFI_AWAKE;
        boolean autoRecoverAdb = parts.length > 1
                ? ("1".equals(parts[1].trim()) || "true".equalsIgnoreCase(parts[1].trim()))
                : WatchWifiWakeManager.isAutoRecoverAdbEnabled(this);
        WatchWifiWakeManager.setConfig(this, keepWifiAwake, autoRecoverAdb);
        WatchWifiWakeService.syncServiceState(this);
        WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
    }

    private void applyAutoDisableConfig(String payload, String sourceNodeId) {
        String[] parts = payload.split(",", 2);
        boolean enabled = parts.length > 0 && ("1".equals(parts[0].trim()) || "true".equalsIgnoreCase(parts[0].trim()));
        int minutes = WatchAutoDisableManager.getTimeoutMinutes(this);
        if (parts.length > 1) {
            try {
                int parsed = Integer.parseInt(parts[1].trim());
                if (parsed > 0) {
                    minutes = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        WatchAutoDisableManager.setConfig(this, enabled, minutes);
        WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
    }

    private void applyWirelessAdbState(boolean targetState, String sourceNodeId) {
        if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        }

        cancelPendingVerify();
        WatchAdbCycleHelper.cancelRestart();
        if (!targetState) {
            WatchEndpointResolver.stopActiveProbe();
            WatchEndpointResolver.clearCache();
            WatchWifiWakeManager.onExplicitDisable(this);
            WatchWifiWakeService.syncServiceState(this);
            WatchAutoDisableManager.cancelTimeout(this);
        }

        try {
            WatchAdbHelper.setWirelessAdbEnabled(this, targetState);
        } catch (SecurityException e) {
            Log.w(TAG, "WRITE_SECURE_SETTINGS missing while handling remote toggle", e);
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        } catch (Exception e) {
            Log.e(TAG, "Failed to update adb_wifi_enabled", e);
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        }

        boolean immediateReverted = WatchAdbHelper.didEnableRevert(
                targetState,
                WatchAdbHelper.isWirelessAdbEnabled(this)
        );
        final Context appContext = getApplicationContext();
        if (targetState && !immediateReverted) {
            WatchWifiWakeManager.onWirelessAdbIntendedOn(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchAutoDisableManager.updateAutoDisableState(appContext, true);
        }
        WatchStateSyncHelper.syncStateToPhone(this, immediateReverted, sourceNodeId);

        if (targetState && !immediateReverted) {
            if (WatchAdbHelper.isWifiConnected(appContext)
                    || !WatchWifiWakeManager.isKeepWifiAwakeEnabled(appContext)) {
                WatchEndpointResolver.probeOnce(
                        appContext,
                        ENDPOINT_PROBE_TIMEOUT_MS,
                        (ip, port) -> WatchStateSyncHelper.syncStateToPhone(appContext, false, sourceNodeId)
                );
            }
            synchronized (WatchDataLayerListenerService.class) {
                pendingVerifyRunnable = () -> {
                    boolean reverted = WatchAdbHelper.didEnableRevert(
                            true,
                            WatchAdbHelper.isWirelessAdbEnabled(appContext)
                    );
                    if (reverted) {
                        WatchEndpointResolver.stopActiveProbe();
                        WatchEndpointResolver.clearCache();
                        WatchWifiWakeManager.onExplicitDisable(appContext);
                        WatchWifiWakeService.syncServiceState(appContext);
                        WatchAutoDisableManager.cancelTimeout(appContext);
                        WatchStateSyncHelper.syncStateToPhone(appContext, true, sourceNodeId);
                    }
                };
                mainHandler.postDelayed(pendingVerifyRunnable, ENABLE_VERIFY_DELAY_MS);
            }
        }
    }

    private static synchronized void cancelPendingVerify() {
        if (pendingVerifyRunnable != null) {
            mainHandler.removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }
    }
}
