package dev.vibecoder.debugport;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Objects;

import dev.vibecoder.debugport.shared.WatchState;

/**
 * Quick Settings Tile that toggles Wireless Debugging on the paired Galaxy Watch
 * over the Wearable Data Layer.
 */
public class WatchWirelessDebugTileService extends TileService {

    private static final String TAG = "WatchWirelessTileSvc";
    private static final int REQ_CODE_WATCH_TILE_OPEN = 230;
    private static final int REQ_CODE_WATCH_TILE_SETUP = 231;
    private static final long ENABLE_VERIFY_WINDOW_MS = 5000L;

    private static volatile WeakReference<WatchWirelessDebugTileService> listeningTileRef = null;

    static final class TileSpec {
        final int state;
        @Nullable
        final String subtitle;

        TileSpec(int state, @Nullable String subtitle) {
            this.state = state;
            this.subtitle = subtitle;
        }
    }

    private WatchBridgeClient watchBridgeClient;
    private WatchBridgeClient.Snapshot latestSnapshot =
            new WatchBridgeClient.Snapshot(false, false, null, null, null);
    private long pendingWatchEnableAtMs = 0L;
    private volatile boolean isListening = false;

    public static void requestTileUpdate(@Nullable Context context) {
        if (context == null) return;
        WeakReference<WatchWirelessDebugTileService> ref = listeningTileRef;
        WatchWirelessDebugTileService activeService = ref != null ? ref.get() : null;
        if (activeService != null && activeService.isListening) {
            if (activeService.watchBridgeClient != null && activeService.watchBridgeClient.isHydrated()) {
                activeService.latestSnapshot = activeService.watchBridgeClient.getSnapshot();
                activeService.updateTileState();
            }
            return;
        }
        try {
            TileService.requestListeningState(
                    context,
                    new ComponentName(context, WatchWirelessDebugTileService.class)
            );
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        watchBridgeClient = new WatchBridgeClient(this, this::onSnapshotUpdated);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        isListening = true;
        listeningTileRef = new WeakReference<>(this);
        if (watchBridgeClient == null) {
            watchBridgeClient = new WatchBridgeClient(this, this::onSnapshotUpdated);
        }
        watchBridgeClient.startListening();
        if (watchBridgeClient.isHydrated()) {
            latestSnapshot = watchBridgeClient.getSnapshot();
            updateTileState();
        }
    }

    @Override
    public void onStopListening() {
        isListening = false;
        WeakReference<WatchWirelessDebugTileService> ref = listeningTileRef;
        if (ref != null && ref.get() == this) {
            listeningTileRef = null;
        }
        if (watchBridgeClient != null) {
            watchBridgeClient.stopListening();
        }
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        isListening = false;
        WeakReference<WatchWirelessDebugTileService> ref = listeningTileRef;
        if (ref != null && ref.get() == this) {
            listeningTileRef = null;
        }
        if (watchBridgeClient != null) {
            watchBridgeClient.stopListening();
        }
        super.onDestroy();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            unlockAndRun(this::performToggle);
            return;
        }
        performToggle();
    }

    private void performToggle() {
        if (watchBridgeClient == null) {
            watchBridgeClient = new WatchBridgeClient(this, this::onSnapshotUpdated);
        }
        WatchBridgeClient.Snapshot snapshot = watchBridgeClient.getSnapshot();
        latestSnapshot = snapshot;

        if (!snapshot.anyWatchConnected) {
            pendingWatchEnableAtMs = SystemClock.elapsedRealtime();
            watchBridgeClient.toggleWatchWirelessAdb(() -> {
                pendingWatchEnableAtMs = 0L;
                watchBridgeClient.refresh();
                updateTileState();
            });
            return;
        }

        if (!snapshot.watchAppInstalled) {
            openWatchSection(true);
            updateTileState();
            return;
        }

        WatchState state = snapshot.watchState;
        if (state == null) {
            pendingWatchEnableAtMs = SystemClock.elapsedRealtime();
            watchBridgeClient.toggleWatchWirelessAdb(() -> {
                pendingWatchEnableAtMs = 0L;
                watchBridgeClient.refresh();
                updateTileState();
            });
            return;
        }

        if (!state.permissionGranted) {
            openWatchSection(true);
            updateTileState();
            return;
        }

        boolean targetState = !state.wirelessAdbEnabled;
        pendingWatchEnableAtMs = targetState ? SystemClock.elapsedRealtime() : 0L;
        watchBridgeClient.setWatchWirelessAdbEnabled(targetState, () -> {
            pendingWatchEnableAtMs = 0L;
            watchBridgeClient.refresh();
            updateTileState();
        });
    }

    private void onSnapshotUpdated(@NonNull WatchBridgeClient.Snapshot snapshot) {
        this.latestSnapshot = snapshot;
        updateTileState();

        WatchState state = snapshot.watchState;
        if (state != null
                && state.enableReverted
                && pendingWatchEnableAtMs > 0L
                && (SystemClock.elapsedRealtime() - pendingWatchEnableAtMs) < ENABLE_VERIFY_WINDOW_MS) {
            pendingWatchEnableAtMs = 0L;
            openWatchSection(false);
        }
    }

    private void updateTileState() {
        Tile tile = getQsTile();
        if (tile == null) return;

        String targetLabel = getString(R.string.watch_tile_label);
        TileSpec spec = resolveTileSpec(
                latestSnapshot,
                getString(R.string.watch_tile_sub_offline),
                getString(R.string.watch_tile_sub_syncing),
                getString(R.string.watch_tile_sub_setup),
                getString(R.string.watch_tile_sub_no_wifi)
        );
        if (!shouldUpdateTile(
                tile.getState(),
                tile.getLabel(),
                tile.getSubtitle(),
                spec.state,
                targetLabel,
                spec.subtitle
        )) {
            return;
        }
        tile.setLabel(targetLabel);
        tile.setState(spec.state);
        tile.setSubtitle(spec.subtitle);
        tile.updateTile();
    }

    static boolean shouldUpdateTile(
            int currentState,
            @Nullable CharSequence currentLabel,
            @Nullable CharSequence currentSubtitle,
            int targetState,
            @NonNull String targetLabel,
            @Nullable String targetSubtitle
    ) {
        if (currentState != targetState) {
            return true;
        }
        if (!Objects.equals(normalizeTileText(currentLabel), normalizeTileText(targetLabel))) {
            return true;
        }
        return !Objects.equals(normalizeTileText(currentSubtitle), normalizeTileText(targetSubtitle));
    }

    @Nullable
    private static String normalizeTileText(@Nullable CharSequence text) {
        if (text == null || text.length() == 0) {
            return null;
        }
        return text.toString();
    }

    static TileSpec resolveTileSpec(
            @Nullable WatchBridgeClient.Snapshot snapshot,
            @NonNull String subOffline,
            @NonNull String subSyncing,
            @NonNull String subSetup,
            @NonNull String subNoWifi
    ) {
        if (snapshot == null || !snapshot.anyWatchConnected) {
            return new TileSpec(Tile.STATE_UNAVAILABLE, subOffline);
        }
        if (!snapshot.watchAppInstalled) {
            return new TileSpec(Tile.STATE_UNAVAILABLE, subSetup);
        }
        WatchState state = snapshot.watchState;
        if (state == null) {
            return new TileSpec(Tile.STATE_INACTIVE, subSyncing);
        }
        if (!state.permissionGranted) {
            return new TileSpec(Tile.STATE_UNAVAILABLE, subSetup);
        }
        if (state.wirelessAdbEnabled) {
            return new TileSpec(Tile.STATE_ACTIVE, state.getFormattedEndpoint());
        }
        if (!state.wifiConnected) {
            return new TileSpec(Tile.STATE_INACTIVE, subNoWifi);
        }
        return new TileSpec(Tile.STATE_INACTIVE, null);
    }

    private void openWatchSection(boolean showSetupDialog) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra("FOCUS_SECTION", "watch");
        int requestCode = REQ_CODE_WATCH_TILE_OPEN;
        if (showSetupDialog) {
            intent.putExtra("SHOW_WATCH_SETUP", true);
            requestCode = REQ_CODE_WATCH_TILE_SETUP;
        }
        collapseAndStart(intent, requestCode);
    }

    private void collapseAndStart(Intent intent, int requestCode) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                PendingIntent pendingIntent = PendingIntent.getActivity(
                        this,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                startActivityAndCollapse(pendingIntent);
            } else {
                startActivityAndCollapseLegacy(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to startActivityAndCollapse", e);
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void startActivityAndCollapseLegacy(Intent intent) {
        startActivityAndCollapse(intent);
    }
}
