package dev.vibecoder.debugport;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.CapabilityInfo;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import dev.vibecoder.debugport.shared.WatchBridgeContract;
import dev.vibecoder.debugport.shared.WatchState;
import dev.vibecoder.debugport.shared.WatchStatePayload;

/**
 * Phone-side Wearable Data Layer client that discovers a paired Galaxy Watch running
 * DebugPort Wear, observes live state updates, and sends Wireless ADB toggle commands.
 */
public class WatchBridgeClient {

    private static final String TAG = "WatchBridgeClient";

    public static final class Snapshot {
        public final boolean anyWatchConnected;
        public final boolean watchAppInstalled;
        @Nullable
        public final String watchNodeId;
        @Nullable
        public final String watchNodeName;
        @Nullable
        public final WatchState watchState;

        public Snapshot(
                boolean anyWatchConnected,
                boolean watchAppInstalled,
                @Nullable String watchNodeId,
                @Nullable String watchNodeName,
                @Nullable WatchState watchState
        ) {
            this.anyWatchConnected = anyWatchConnected;
            this.watchAppInstalled = watchAppInstalled;
            this.watchNodeId = watchNodeId;
            this.watchNodeName = watchNodeName;
            this.watchState = watchState;
        }
    }

    public interface Listener {
        void onSnapshotUpdated(@NonNull Snapshot snapshot);
    }

    private final Context appContext;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean isListening = false;
    private boolean anyWatchConnected = false;
    private boolean watchAppInstalled = false;
    @Nullable
    private String watchNodeId = null;
    @Nullable
    private String watchNodeName = null;
    @Nullable
    private WatchState latestWatchState = null;

    private final CapabilityClient.OnCapabilityChangedListener capabilityListener =
            capabilityInfo -> applyCapabilityInfo(capabilityInfo, true);

    private final MessageClient.OnMessageReceivedListener messageListener =
            this::handleMessageReceived;

    private final DataClient.OnDataChangedListener dataListener =
            this::handleDataChanged;

    public WatchBridgeClient(@NonNull Context context, @NonNull Listener listener) {
        this.appContext = context.getApplicationContext();
        this.listener = listener;
    }

    @NonNull
    public Snapshot getSnapshot() {
        return new Snapshot(
                anyWatchConnected,
                watchAppInstalled,
                watchNodeId,
                watchNodeName,
                latestWatchState
        );
    }

    public void startListening() {
        if (!isListening) {
            try {
                Wearable.getCapabilityClient(appContext).addListener(
                        capabilityListener,
                        WatchBridgeContract.CAPABILITY_WATCH
                );
                Wearable.getMessageClient(appContext).addListener(messageListener);
                Wearable.getDataClient(appContext).addListener(dataListener);
                isListening = true;
            } catch (Exception e) {
                Log.w(TAG, "Wearable APIs unavailable on this device", e);
            }
        }
        refresh();
    }

    public void stopListening() {
        if (!isListening) return;
        try {
            Wearable.getCapabilityClient(appContext).removeListener(capabilityListener);
            Wearable.getMessageClient(appContext).removeListener(messageListener);
            Wearable.getDataClient(appContext).removeListener(dataListener);
        } catch (Exception ignored) {
        }
        isListening = false;
    }

    public void refresh() {
        try {
            Wearable.getCapabilityClient(appContext)
                    .getCapability(WatchBridgeContract.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> applyCapabilityInfo(info, true))
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "getCapability failed", e);
                        queryConnectedNodesFallback();
                    });

            Uri dataUri = Uri.parse("wear://*" + WatchBridgeContract.PATH_STATE_DATA);
            Wearable.getDataClient(appContext).getDataItems(dataUri)
                    .addOnSuccessListener(dataItems -> {
                        if (dataItems == null) return;
                        try {
                            for (DataItem item : dataItems) {
                                applyDataItem(item);
                            }
                        } finally {
                            dataItems.release();
                        }
                    })
                    .addOnFailureListener(e -> Log.w(TAG, "getDataItems failed", e));
        } catch (Exception e) {
            Log.w(TAG, "Unable to refresh watch state", e);
        }
    }

    public void setWatchWirelessAdbEnabled(boolean targetState, @Nullable Runnable onFailure) {
        byte[] payload = (targetState ? "1" : "0").getBytes(StandardCharsets.UTF_8);
        sendMessageToWatch(WatchBridgeContract.PATH_SET_WIRELESS_ADB, payload, onFailure);
    }

    public void setWatchAutoDisableConfig(boolean enabled, int timeoutMinutes, @Nullable Runnable onFailure) {
        String raw = (enabled ? "1" : "0") + "," + timeoutMinutes;
        byte[] payload = raw.getBytes(StandardCharsets.UTF_8);
        sendMessageToWatch(WatchBridgeContract.PATH_SET_AUTO_DISABLE, payload, onFailure);
    }

    public void setWatchWifiKeepAliveConfig(boolean keepWifiAwake, boolean autoRecoverAdb, @Nullable Runnable onFailure) {
        String raw = (keepWifiAwake ? "1" : "0") + "," + (autoRecoverAdb ? "1" : "0");
        byte[] payload = raw.getBytes(StandardCharsets.UTF_8);
        sendMessageToWatch(WatchBridgeContract.PATH_SET_WIFI_KEEP_ALIVE, payload, onFailure);
    }

    public void restartWatchWirelessAdb(@Nullable Runnable onFailure) {
        sendMessageToWatch(WatchBridgeContract.PATH_RESTART_WIRELESS_ADB, new byte[0], onFailure);
    }

    private void sendMessageToWatch(@NonNull String path, @NonNull byte[] payload, @Nullable Runnable onFailure) {
        String targetNode = watchNodeId;
        if (targetNode == null || targetNode.isEmpty()) {
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
            return;
        }
        try {
            Wearable.getMessageClient(appContext)
                    .sendMessage(targetNode, path, payload)
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Failed sending message " + path + " to watch", e);
                        if (onFailure != null) {
                            mainHandler.post(onFailure);
                        }
                    });
        } catch (Exception e) {
            Log.w(TAG, "sendMessage threw exception for " + path, e);
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
        }
    }

    private void applyCapabilityInfo(@Nullable CapabilityInfo info, boolean requestStatusIfOnline) {
        Node bestNode = pickBestNode(info != null ? info.getNodes() : null);
        if (bestNode != null) {
            anyWatchConnected = true;
            watchAppInstalled = true;
            watchNodeId = bestNode.getId();
            watchNodeName = bestNode.getDisplayName();
            notifyListener();
            if (requestStatusIfOnline) {
                requestStatusFromNode(bestNode.getId());
            }
            return;
        }

        watchAppInstalled = false;
        watchNodeId = null;
        watchNodeName = null;
        queryConnectedNodesFallback();
    }

    private void queryConnectedNodesFallback() {
        try {
            Wearable.getNodeClient(appContext).getConnectedNodes()
                    .addOnSuccessListener(nodes -> applyConnectedNodes(nodes))
                    .addOnFailureListener(e -> {
                        anyWatchConnected = false;
                        notifyListener();
                    });
        } catch (Exception e) {
            anyWatchConnected = false;
            notifyListener();
        }
    }

    private void applyConnectedNodes(@Nullable List<Node> nodes) {
        if (nodes != null && !nodes.isEmpty()) {
            anyWatchConnected = true;
            if (!watchAppInstalled && watchNodeName == null) {
                watchNodeName = nodes.get(0).getDisplayName();
            }
        } else {
            anyWatchConnected = false;
            watchAppInstalled = false;
            watchNodeId = null;
            watchNodeName = null;
        }
        notifyListener();
    }

    private void requestStatusFromNode(@NonNull String nodeId) {
        try {
            Wearable.getMessageClient(appContext)
                    .sendMessage(nodeId, WatchBridgeContract.PATH_REQUEST_STATUS, new byte[0])
                    .addOnFailureListener(e -> Log.w(TAG, "Status request failed for " + nodeId, e));
        } catch (Exception e) {
            Log.w(TAG, "Status request threw exception", e);
        }
    }

    private void handleMessageReceived(@NonNull MessageEvent event) {
        if (!WatchBridgeContract.PATH_STATE_SYNC.equals(event.getPath())) return;
        WatchState decoded = WatchStatePayload.decode(event.getData());
        if (decoded != null) {
            latestWatchState = decoded;
            anyWatchConnected = true;
            watchAppInstalled = true;
            if (watchNodeId == null) {
                watchNodeId = event.getSourceNodeId();
            }
            notifyListener();
        }
    }

    private void handleDataChanged(@NonNull DataEventBuffer dataEvents) {
        try {
            for (DataEvent event : dataEvents) {
                if (event.getType() == DataEvent.TYPE_CHANGED) {
                    applyDataItem(event.getDataItem());
                }
            }
        } finally {
            dataEvents.release();
        }
    }

    private void applyDataItem(@Nullable DataItem item) {
        if (item == null) return;
        String path = item.getUri().getPath();
        if (!WatchBridgeContract.PATH_STATE_DATA.equals(path)) return;
        byte[] bytes = DataMapItem.fromDataItem(item)
                .getDataMap()
                .getByteArray(WatchBridgeContract.DATA_ITEM_KEY_PAYLOAD);
        WatchState decoded = WatchStatePayload.decode(bytes);
        if (decoded != null) {
            if (latestWatchState == null || decoded.updatedAtMs >= latestWatchState.updatedAtMs) {
                latestWatchState = decoded;
                notifyListener();
            }
        }
    }

    @Nullable
    private static Node pickBestNode(@Nullable Set<Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return null;
        for (Node node : nodes) {
            if (node.isNearby()) {
                return node;
            }
        }
        return nodes.iterator().next();
    }

    private void notifyListener() {
        Snapshot snapshot = getSnapshot();
        mainHandler.post(() -> listener.onSnapshotUpdated(snapshot));
    }
}
