package dev.vibecoder.debugport.wear;

import android.content.Context;
import android.util.Log;

import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.HashSet;
import java.util.Set;

import dev.vibecoder.debugport.shared.WatchBridgeContract;
import dev.vibecoder.debugport.shared.WatchState;
import dev.vibecoder.debugport.shared.WatchStatePayload;

/**
 * Collects the watch's current ADB/Wi-Fi state and pushes it to the paired phone
 * over both DataClient (persisted snapshot) and MessageClient (immediate sync).
 */
public final class WatchStateSyncHelper {

    private static final String TAG = "WatchStateSyncHelper";

    private WatchStateSyncHelper() {
    }

    public static WatchState collectCurrentState(Context context, boolean enableReverted) {
        boolean permissionGranted = WatchAdbHelper.hasSecureSettingsPermission(context);
        if (permissionGranted) {
            WatchAdbHelper.ensureAdbAuthTimeoutDisabled(context);
        }
        boolean wifiConnected = WatchAdbHelper.isWifiConnected(context);
        boolean rawWirelessAdbEnabled = WatchAdbHelper.isWirelessAdbEnabled(context);
        boolean restarting = WatchAdbCycleHelper.isRestarting();
        boolean pendingWifiEnable = WatchWifiWakeManager.isPendingWifiEnable();
        boolean wirelessAdbEnabled = rawWirelessAdbEnabled || restarting || pendingWifiEnable;
        boolean usbAdbEnabled = WatchAdbHelper.isUsbAdbEnabled(context);

        if (!wirelessAdbEnabled) {
            if (!wifiConnected
                    && WatchWifiWakeManager.isSessionActive(context)
                    && WatchWifiWakeManager.isKeepWifiAwakeEnabled(context)
                    && WatchWifiWakeManager.isAutoRecoverAdbEnabled(context)) {
                WatchWifiWakeManager.onExternalDisableWhileWifiDown(context);
            } else if (!WatchWifiWakeManager.isWaitingForWifiReconnect() || wifiConnected) {
                WatchWifiWakeManager.onExplicitDisable(context);
                WatchWifiWakeService.syncServiceState(context);
                WatchAutoDisableManager.cancelTimeout(context);
            }
        } else if (!restarting && !pendingWifiEnable && WatchWifiWakeManager.isKeepWifiAwakeEnabled(context)) {
            WatchWifiWakeManager.onWirelessAdbIntendedOn(context);
            WatchWifiWakeService.syncServiceState(context);
        }

        if (!wirelessAdbEnabled || !wifiConnected || restarting || pendingWifiEnable) {
            WatchEndpointResolver.clearCache();
        }

        String wifiIp = wifiConnected ? WatchAdbHelper.getWifiIpAddress(context) : "";
        int wifiPort = -1;
        if (!restarting && wirelessAdbEnabled && wifiConnected && wifiIp != null && !wifiIp.isEmpty()) {
            int cachedPort = WatchEndpointResolver.getCachedPort();
            if (cachedPort > 0 && wifiIp.equals(WatchEndpointResolver.getCachedIp())) {
                wifiPort = cachedPort;
            }
        }

        boolean autoDisableEnabled = WatchAutoDisableManager.isAutoDisableEnabled(context);
        int autoDisableMinutes = WatchAutoDisableManager.getTimeoutMinutes(context);
        long autoDisableRemainingMs = 0L;
        if (wirelessAdbEnabled && autoDisableEnabled) {
            long rem = WatchAutoDisableManager.getRemainingMs(context);
            if (rem > 0L) {
                autoDisableRemainingMs = rem;
            }
        }

        boolean keepWifiAwakeEnabled = WatchWifiWakeManager.isKeepWifiAwakeEnabled(context);
        boolean autoRecoverAdbEnabled = WatchWifiWakeManager.isAutoRecoverAdbEnabled(context);
        boolean ignoringBatteryOptimizations = WatchAdbHelper.isIgnoringBatteryOptimizations(context);
        boolean notificationPermissionGranted = WatchAdbHelper.hasNotificationPermission(context);
        boolean wakeServiceBlocked = WatchWifiWakeService.isFgsStartBlocked();

        return new WatchState(
                permissionGranted,
                wifiConnected,
                wirelessAdbEnabled,
                usbAdbEnabled,
                wifiIp,
                wifiPort,
                enableReverted,
                System.currentTimeMillis(),
                autoDisableEnabled,
                autoDisableMinutes,
                autoDisableRemainingMs,
                keepWifiAwakeEnabled,
                autoRecoverAdbEnabled,
                ignoringBatteryOptimizations,
                notificationPermissionGranted,
                wakeServiceBlocked
        );
    }

    public static void syncStateToPhone(Context context, boolean enableReverted, String preferredNodeId) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        WatchState state = collectCurrentState(appContext, enableReverted);
        byte[] bytes = WatchStatePayload.encode(state);

        try {
            PutDataMapRequest mapRequest = PutDataMapRequest.create(WatchBridgeContract.PATH_STATE_DATA);
            mapRequest.getDataMap().putByteArray(WatchBridgeContract.DATA_ITEM_KEY_PAYLOAD, bytes);
            PutDataRequest request = mapRequest.asPutDataRequest().setUrgent();
            Wearable.getDataClient(appContext).putDataItem(request)
                    .addOnFailureListener(e -> Log.w(TAG, "putDataItem failed", e));
        } catch (Exception e) {
            Log.w(TAG, "Unable to publish watch DataItem", e);
        }

        if (preferredNodeId != null && !preferredNodeId.isEmpty()) {
            sendMessageToNode(appContext, preferredNodeId, bytes);
            return;
        }

        try {
            Wearable.getCapabilityClient(appContext)
                    .getCapability(WatchBridgeContract.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> {
                        Set<Node> nodes = info != null ? info.getNodes() : null;
                        if (nodes != null && !nodes.isEmpty()) {
                            for (Node node : nodes) {
                                sendMessageToNode(appContext, node.getId(), bytes);
                            }
                        } else {
                            broadcastToConnectedNodes(appContext, bytes);
                        }
                    })
                    .addOnFailureListener(e -> broadcastToConnectedNodes(appContext, bytes));
        } catch (Exception e) {
            Log.w(TAG, "Unable to query phone capability", e);
        }
    }

    private static void broadcastToConnectedNodes(Context appContext, byte[] bytes) {
        try {
            Wearable.getNodeClient(appContext).getConnectedNodes()
                    .addOnSuccessListener(nodes -> {
                        if (nodes == null) return;
                        Set<String> sent = new HashSet<>();
                        for (Node node : nodes) {
                            if (sent.add(node.getId())) {
                                sendMessageToNode(appContext, node.getId(), bytes);
                            }
                        }
                    })
                    .addOnFailureListener(e -> Log.w(TAG, "getConnectedNodes failed", e));
        } catch (Exception e) {
            Log.w(TAG, "Unable to broadcast watch state", e);
        }
    }

    private static void sendMessageToNode(Context appContext, String nodeId, byte[] bytes) {
        try {
            Wearable.getMessageClient(appContext)
                    .sendMessage(nodeId, WatchBridgeContract.PATH_STATE_SYNC, bytes)
                    .addOnFailureListener(e -> Log.w(TAG, "sendMessage failed to " + nodeId, e));
        } catch (Exception e) {
            Log.w(TAG, "Unable to send state message", e);
        }
    }
}
