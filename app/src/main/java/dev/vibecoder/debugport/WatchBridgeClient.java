package dev.vibecoder.debugport;

import android.content.Context;
import android.content.SharedPreferences;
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
    private static final long HYDRATION_TIMEOUT_MS = 1500L;
    private static final String PREFS_CACHE_NAME = "watch_bridge_cache";
    private static final String KEY_CACHE_CONNECTED = "any_watch_connected";
    private static final String KEY_CACHE_APP_INSTALLED = "watch_app_installed";
    private static final String KEY_CACHE_NODE_ID = "watch_node_id";
    private static final String KEY_CACHE_NODE_NAME = "watch_node_name";
    private static final String KEY_CACHE_STATE_PAYLOAD = "watch_state_payload";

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

    /**
     * Pure-Java snapshot and refresh-hydration coordinator so cold initial refreshes wait
     * until both Capability/Node discovery and persisted DataItem lookup settle.
     */
    static final class StateStore {
        private boolean hydrated = false;
        private boolean anyWatchConnected = false;
        private boolean watchAppInstalled = false;
        @Nullable
        private String watchNodeId = null;
        @Nullable
        private String watchNodeName = null;
        @Nullable
        private WatchState latestWatchState = null;

        private int activeRefreshSeq = 0;
        private boolean capabilityBranchDone = false;
        private boolean dataBranchDone = false;
        private boolean refreshNotified = false;

        synchronized void seed(@Nullable Snapshot snapshot) {
            if (snapshot == null) return;
            anyWatchConnected = snapshot.anyWatchConnected;
            watchAppInstalled = snapshot.watchAppInstalled;
            watchNodeId = snapshot.watchNodeId;
            watchNodeName = snapshot.watchNodeName;
            latestWatchState = snapshot.watchState;
            hydrated = true;
        }

        synchronized boolean isHydrated() {
            return hydrated;
        }

        @NonNull
        synchronized Snapshot getSnapshot() {
            return new Snapshot(
                    anyWatchConnected,
                    watchAppInstalled,
                    watchNodeId,
                    watchNodeName,
                    latestWatchState
            );
        }

        @Nullable
        synchronized String getWatchNodeId() {
            return watchNodeId;
        }

        synchronized int beginRefresh() {
            activeRefreshSeq++;
            capabilityBranchDone = false;
            dataBranchDone = false;
            refreshNotified = false;
            return activeRefreshSeq;
        }

        synchronized void cancelRefresh() {
            activeRefreshSeq++;
            capabilityBranchDone = false;
            dataBranchDone = false;
            refreshNotified = false;
        }

        synchronized boolean onRefreshCapabilityFound(int seq, @NonNull String nodeId, @Nullable String nodeName) {
            if (seq != activeRefreshSeq) return false;
            anyWatchConnected = true;
            watchAppInstalled = true;
            watchNodeId = nodeId;
            watchNodeName = nodeName;
            capabilityBranchDone = true;
            return completeRefreshIfReady();
        }

        synchronized void prepareRefreshConnectedNodesFallback(int seq) {
            if (seq != activeRefreshSeq) return;
            watchAppInstalled = false;
            watchNodeId = null;
            watchNodeName = null;
        }

        synchronized boolean onRefreshConnectedNodesResult(int seq, boolean hasConnectedNode, @Nullable String firstNodeName) {
            if (seq != activeRefreshSeq) return false;
            applyConnectedNodesState(hasConnectedNode, firstNodeName);
            capabilityBranchDone = true;
            return completeRefreshIfReady();
        }

        synchronized boolean onRefreshCapabilityException(int seq) {
            if (seq != activeRefreshSeq) return false;
            anyWatchConnected = false;
            watchAppInstalled = false;
            watchNodeId = null;
            watchNodeName = null;
            capabilityBranchDone = true;
            return completeRefreshIfReady();
        }

        synchronized boolean mergeDataPayload(@Nullable byte[] payloadBytes) {
            WatchState decoded = WatchStatePayload.decode(payloadBytes);
            if (decoded != null && (latestWatchState == null || decoded.updatedAtMs >= latestWatchState.updatedAtMs)) {
                latestWatchState = decoded;
                return true;
            }
            return false;
        }

        synchronized boolean onRefreshDataItemsDone(int seq) {
            if (seq != activeRefreshSeq) return false;
            dataBranchDone = true;
            return completeRefreshIfReady();
        }

        synchronized boolean onHydrationTimeout(int seq) {
            if (seq != activeRefreshSeq || hydrated || refreshNotified) {
                return false;
            }
            refreshNotified = true;
            hydrated = true;
            return true;
        }

        synchronized boolean onLiveCapabilityFound(@NonNull String nodeId, @Nullable String nodeName) {
            anyWatchConnected = true;
            watchAppInstalled = true;
            watchNodeId = nodeId;
            watchNodeName = nodeName;
            return hydrated;
        }

        synchronized void prepareLiveConnectedNodesFallback() {
            watchAppInstalled = false;
            watchNodeId = null;
            watchNodeName = null;
        }

        synchronized boolean onLiveConnectedNodesResult(boolean hasConnectedNode, @Nullable String firstNodeName) {
            applyConnectedNodesState(hasConnectedNode, firstNodeName);
            return hydrated;
        }

        synchronized boolean onLiveStateMessage(@Nullable byte[] payloadBytes, @Nullable String sourceNodeId) {
            WatchState decoded = WatchStatePayload.decode(payloadBytes);
            if (decoded == null) return false;
            latestWatchState = decoded;
            anyWatchConnected = true;
            watchAppInstalled = true;
            if (watchNodeId == null) {
                watchNodeId = sourceNodeId;
            }
            hydrated = true;
            return true;
        }

        private void applyConnectedNodesState(boolean hasConnectedNode, @Nullable String firstNodeName) {
            if (hasConnectedNode) {
                anyWatchConnected = true;
                if (!watchAppInstalled && watchNodeName == null) {
                    watchNodeName = firstNodeName;
                }
            } else {
                anyWatchConnected = false;
                watchAppInstalled = false;
                watchNodeId = null;
                watchNodeName = null;
            }
        }

        private boolean completeRefreshIfReady() {
            if (!refreshNotified && capabilityBranchDone && dataBranchDone) {
                refreshNotified = true;
                hydrated = true;
                return true;
            }
            return false;
        }
    }

    @Nullable
    private static volatile Snapshot cachedHydratedSnapshot = null;

    private final Context appContext;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final StateStore stateStore = new StateStore();

    private boolean isListening = false;
    @Nullable
    private Runnable pendingHydrationTimeoutRunnable = null;

    private final CapabilityClient.OnCapabilityChangedListener capabilityListener =
            this::applyLiveCapabilityInfo;

    private final MessageClient.OnMessageReceivedListener messageListener =
            this::handleMessageReceived;

    private final DataClient.OnDataChangedListener dataListener =
            this::handleDataChanged;

    public WatchBridgeClient(@NonNull Context context, @NonNull Listener listener) {
        this.appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        this.listener = listener;
        Snapshot cached = loadCachedSnapshot(this.appContext);
        if (cached != null) {
            stateStore.seed(cached);
        }
    }

    public boolean isHydrated() {
        return stateStore.isHydrated();
    }

    @NonNull
    public Snapshot getSnapshot() {
        return stateStore.getSnapshot();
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
        cancelHydrationTimeout();
        stateStore.cancelRefresh();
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
        final int refreshSeq = stateStore.beginRefresh();
        cancelHydrationTimeout();
        if (!stateStore.isHydrated()) {
            Runnable timeoutRunnable = () -> {
                if (stateStore.onHydrationTimeout(refreshSeq)) {
                    notifyListener();
                }
            };
            synchronized (this) {
                pendingHydrationTimeoutRunnable = timeoutRunnable;
            }
            mainHandler.postDelayed(timeoutRunnable, HYDRATION_TIMEOUT_MS);
        }

        try {
            Wearable.getCapabilityClient(appContext)
                    .getCapability(WatchBridgeContract.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> applyRefreshCapabilityInfo(refreshSeq, info))
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "getCapability failed", e);
                        queryRefreshConnectedNodesFallback(refreshSeq);
                    });
        } catch (Exception e) {
            Log.w(TAG, "Unable to query watch capability", e);
            if (stateStore.onRefreshCapabilityException(refreshSeq)) {
                cancelHydrationTimeout();
                notifyListener();
            }
        }

        try {
            Uri dataUri = Uri.parse("wear://*" + WatchBridgeContract.PATH_STATE_DATA);
            Wearable.getDataClient(appContext).getDataItems(dataUri)
                    .addOnSuccessListener(dataItems -> {
                        if (dataItems != null) {
                            try {
                                for (DataItem item : dataItems) {
                                    mergeDataItem(item);
                                }
                            } catch (Exception e) {
                                Log.w(TAG, "Error processing watch DataItems", e);
                            } finally {
                                dataItems.release();
                            }
                        }
                        if (stateStore.onRefreshDataItemsDone(refreshSeq)) {
                            cancelHydrationTimeout();
                            notifyListener();
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "getDataItems failed", e);
                        if (stateStore.onRefreshDataItemsDone(refreshSeq)) {
                            cancelHydrationTimeout();
                            notifyListener();
                        }
                    });
        } catch (Exception e) {
            Log.w(TAG, "Unable to refresh watch state", e);
            if (stateStore.onRefreshDataItemsDone(refreshSeq)) {
                cancelHydrationTimeout();
                notifyListener();
            }
        }
    }

    public void setWatchWirelessAdbEnabled(boolean targetState, @Nullable Runnable onFailure) {
        byte[] payload = (targetState ? "1" : "0").getBytes(StandardCharsets.UTF_8);
        sendMessageToWatch(WatchBridgeContract.PATH_SET_WIRELESS_ADB, payload, onFailure);
    }

    public void toggleWatchWirelessAdb(@Nullable Runnable onFailure) {
        sendMessageToWatch(WatchBridgeContract.PATH_TOGGLE_WIRELESS_ADB, new byte[0], onFailure);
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

    public void requestWatchPermissions(@Nullable Runnable onFailure) {
        sendMessageToWatch(WatchBridgeContract.PATH_REQUEST_PERMISSIONS, new byte[0], onFailure);
    }

    private void sendMessageToWatch(@NonNull String path, @NonNull byte[] payload, @Nullable Runnable onFailure) {
        String targetNode = stateStore.getWatchNodeId();
        if (targetNode == null || targetNode.isEmpty()) {
            resolveNodeAndSendMessage(path, payload, null, onFailure);
            return;
        }
        try {
            Wearable.getMessageClient(appContext)
                    .sendMessage(targetNode, path, payload)
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Failed sending message " + path + " to cached node " + targetNode + ", re-resolving", e);
                        resolveNodeAndSendMessage(path, payload, targetNode, onFailure);
                    });
        } catch (Exception e) {
            Log.w(TAG, "sendMessage threw exception for " + path, e);
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
        }
    }

    private void resolveNodeAndSendMessage(
            @NonNull String path,
            @NonNull byte[] payload,
            @Nullable String failedNodeId,
            @Nullable Runnable onFailure
    ) {
        try {
            Wearable.getCapabilityClient(appContext)
                    .getCapability(WatchBridgeContract.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> {
                        Node bestNode = pickBestNode(info != null ? info.getNodes() : null);
                        if (bestNode != null && !bestNode.getId().equals(failedNodeId)) {
                            stateStore.onLiveCapabilityFound(bestNode.getId(), bestNode.getDisplayName());
                            sendDirectOrFail(bestNode.getId(), path, payload, onFailure);
                            return;
                        }
                        resolveConnectedNodeFallbackAndSend(path, payload, failedNodeId, onFailure);
                    })
                    .addOnFailureListener(e ->
                            resolveConnectedNodeFallbackAndSend(path, payload, failedNodeId, onFailure));
        } catch (Exception e) {
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
        }
    }

    private void resolveConnectedNodeFallbackAndSend(
            @NonNull String path,
            @NonNull byte[] payload,
            @Nullable String failedNodeId,
            @Nullable Runnable onFailure
    ) {
        try {
            Wearable.getNodeClient(appContext).getConnectedNodes()
                    .addOnSuccessListener(nodes -> {
                        if (nodes != null) {
                            for (Node node : nodes) {
                                if (node != null && !node.getId().equals(failedNodeId)) {
                                    sendDirectOrFail(node.getId(), path, payload, onFailure);
                                    return;
                                }
                            }
                        }
                        if (onFailure != null) {
                            mainHandler.post(onFailure);
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (onFailure != null) {
                            mainHandler.post(onFailure);
                        }
                    });
        } catch (Exception e) {
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
        }
    }

    private void sendDirectOrFail(
            @NonNull String nodeId,
            @NonNull String path,
            @NonNull byte[] payload,
            @Nullable Runnable onFailure
    ) {
        try {
            Wearable.getMessageClient(appContext)
                    .sendMessage(nodeId, path, payload)
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Failed sending message " + path + " to watch node " + nodeId, e);
                        if (onFailure != null) {
                            mainHandler.post(onFailure);
                        }
                    });
        } catch (Exception e) {
            if (onFailure != null) {
                mainHandler.post(onFailure);
            }
        }
    }

    private void applyRefreshCapabilityInfo(int refreshSeq, @Nullable CapabilityInfo info) {
        Node bestNode = pickBestNode(info != null ? info.getNodes() : null);
        if (bestNode != null) {
            boolean ready = stateStore.onRefreshCapabilityFound(
                    refreshSeq,
                    bestNode.getId(),
                    bestNode.getDisplayName()
            );
            requestStatusFromNode(bestNode.getId());
            if (ready) {
                cancelHydrationTimeout();
                notifyListener();
            }
            return;
        }

        stateStore.prepareRefreshConnectedNodesFallback(refreshSeq);
        queryRefreshConnectedNodesFallback(refreshSeq);
    }

    private void queryRefreshConnectedNodesFallback(int refreshSeq) {
        try {
            Wearable.getNodeClient(appContext).getConnectedNodes()
                    .addOnSuccessListener(nodes -> {
                        boolean hasNode = nodes != null && !nodes.isEmpty();
                        String firstName = hasNode ? nodes.get(0).getDisplayName() : null;
                        if (stateStore.onRefreshConnectedNodesResult(refreshSeq, hasNode, firstName)) {
                            cancelHydrationTimeout();
                            notifyListener();
                        }
                        if (hasNode) {
                            for (Node node : nodes) {
                                if (node != null) {
                                    requestStatusFromNode(node.getId());
                                }
                            }
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (stateStore.onRefreshCapabilityException(refreshSeq)) {
                            cancelHydrationTimeout();
                            notifyListener();
                        }
                    });
        } catch (Exception e) {
            if (stateStore.onRefreshCapabilityException(refreshSeq)) {
                cancelHydrationTimeout();
                notifyListener();
            }
        }
    }

    private void applyLiveCapabilityInfo(@Nullable CapabilityInfo info) {
        Node bestNode = pickBestNode(info != null ? info.getNodes() : null);
        if (bestNode != null) {
            boolean shouldNotify = stateStore.onLiveCapabilityFound(
                    bestNode.getId(),
                    bestNode.getDisplayName()
            );
            if (shouldNotify) {
                notifyListener();
            }
            requestStatusFromNode(bestNode.getId());
            return;
        }

        stateStore.prepareLiveConnectedNodesFallback();
        queryLiveConnectedNodesFallback();
    }

    private void queryLiveConnectedNodesFallback() {
        try {
            Wearable.getNodeClient(appContext).getConnectedNodes()
                    .addOnSuccessListener(nodes -> {
                        boolean hasNode = nodes != null && !nodes.isEmpty();
                        String firstName = hasNode ? nodes.get(0).getDisplayName() : null;
                        if (stateStore.onLiveConnectedNodesResult(hasNode, firstName)) {
                            notifyListener();
                        }
                        if (hasNode) {
                            for (Node node : nodes) {
                                if (node != null) {
                                    requestStatusFromNode(node.getId());
                                }
                            }
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (stateStore.onLiveConnectedNodesResult(false, null)) {
                            notifyListener();
                        }
                    });
        } catch (Exception e) {
            if (stateStore.onLiveConnectedNodesResult(false, null)) {
                notifyListener();
            }
        }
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
        if (stateStore.onLiveStateMessage(event.getData(), event.getSourceNodeId())) {
            cancelHydrationTimeout();
            notifyListener();
        }
    }

    private void handleDataChanged(@NonNull DataEventBuffer dataEvents) {
        boolean merged = false;
        try {
            for (DataEvent event : dataEvents) {
                if (event.getType() == DataEvent.TYPE_CHANGED) {
                    if (mergeDataItem(event.getDataItem())) {
                        merged = true;
                    }
                }
            }
        } finally {
            dataEvents.release();
        }
        if (merged && stateStore.isHydrated()) {
            notifyListener();
        }
    }

    private boolean mergeDataItem(@Nullable DataItem item) {
        if (item == null) return false;
        String path = item.getUri().getPath();
        if (!WatchBridgeContract.PATH_STATE_DATA.equals(path)) return false;
        byte[] bytes = DataMapItem.fromDataItem(item)
                .getDataMap()
                .getByteArray(WatchBridgeContract.DATA_ITEM_KEY_PAYLOAD);
        return stateStore.mergeDataPayload(bytes);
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

    private synchronized void cancelHydrationTimeout() {
        if (pendingHydrationTimeoutRunnable != null) {
            mainHandler.removeCallbacks(pendingHydrationTimeoutRunnable);
            pendingHydrationTimeoutRunnable = null;
        }
    }

    private void notifyListener() {
        Snapshot snapshot = getSnapshot();
        if (isHydrated()) {
            saveCachedSnapshot(appContext, snapshot);
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listener.onSnapshotUpdated(snapshot);
        } else {
            mainHandler.post(() -> listener.onSnapshotUpdated(snapshot));
        }
    }

    @Nullable
    private static Snapshot loadCachedSnapshot(@NonNull Context context) {
        Snapshot mem = cachedHydratedSnapshot;
        if (mem != null) {
            return mem;
        }
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE);
            if (!prefs.contains(KEY_CACHE_CONNECTED)) {
                return null;
            }
            boolean connected = prefs.getBoolean(KEY_CACHE_CONNECTED, false);
            boolean installed = prefs.getBoolean(KEY_CACHE_APP_INSTALLED, false);
            String nodeId = prefs.getString(KEY_CACHE_NODE_ID, null);
            String nodeName = prefs.getString(KEY_CACHE_NODE_NAME, null);
            String payload = prefs.getString(KEY_CACHE_STATE_PAYLOAD, null);
            WatchState state = payload != null
                    ? WatchStatePayload.decode(payload.getBytes(StandardCharsets.UTF_8))
                    : null;
            Snapshot loaded = new Snapshot(connected, installed, nodeId, nodeName, state);
            cachedHydratedSnapshot = loaded;
            return loaded;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void saveCachedSnapshot(@NonNull Context context, @NonNull Snapshot snapshot) {
        cachedHydratedSnapshot = snapshot;
        try {
            SharedPreferences.Editor editor = context
                    .getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_CACHE_CONNECTED, snapshot.anyWatchConnected)
                    .putBoolean(KEY_CACHE_APP_INSTALLED, snapshot.watchAppInstalled)
                    .putString(KEY_CACHE_NODE_ID, snapshot.watchNodeId)
                    .putString(KEY_CACHE_NODE_NAME, snapshot.watchNodeName);
            if (snapshot.watchState != null) {
                editor.putString(
                        KEY_CACHE_STATE_PAYLOAD,
                        new String(WatchStatePayload.encode(snapshot.watchState), StandardCharsets.UTF_8)
                );
            } else {
                editor.remove(KEY_CACHE_STATE_PAYLOAD);
            }
            editor.apply();
        } catch (Exception ignored) {
        }
    }
}
