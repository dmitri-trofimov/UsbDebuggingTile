package dev.vibecoder.debugport;

import android.service.quicksettings.Tile;

import org.junit.Test;

import dev.vibecoder.debugport.shared.WatchState;
import dev.vibecoder.debugport.shared.WatchStatePayload;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WatchWirelessDebugTileServiceTest {

    private static final String SUB_OFFLINE = "Watch offline";
    private static final String SUB_SYNCING = "Syncing…";
    private static final String SUB_SETUP = "Setup required";
    private static final String SUB_NO_WIFI = "Watch no Wi-Fi";

    private WatchWirelessDebugTileService.TileSpec resolve(WatchBridgeClient.Snapshot snapshot) {
        return WatchWirelessDebugTileService.resolveTileSpec(
                snapshot,
                SUB_OFFLINE,
                SUB_SYNCING,
                SUB_SETUP,
                SUB_NO_WIFI
        );
    }

    @Test
    public void resolveTileSpec_offlineWhenNullOrDisconnected() {
        WatchWirelessDebugTileService.TileSpec nullSpec = resolve(null);
        assertEquals(Tile.STATE_UNAVAILABLE, nullSpec.state);
        assertEquals(SUB_OFFLINE, nullSpec.subtitle);

        WatchWirelessDebugTileService.TileSpec disconnected = resolve(
                new WatchBridgeClient.Snapshot(false, false, null, null, null)
        );
        assertEquals(Tile.STATE_UNAVAILABLE, disconnected.state);
        assertEquals(SUB_OFFLINE, disconnected.subtitle);
    }

    @Test
    public void resolveTileSpec_setupRequiredWhenAppOrPermissionMissing() {
        WatchWirelessDebugTileService.TileSpec noApp = resolve(
                new WatchBridgeClient.Snapshot(true, false, null, "Watch 8", null)
        );
        assertEquals(Tile.STATE_UNAVAILABLE, noApp.state);
        assertEquals(SUB_SETUP, noApp.subtitle);

        WatchState noPermState = new WatchState(false, true, false, false, "192.168.1.13", -1, false, 1L);
        WatchWirelessDebugTileService.TileSpec noPerm = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", noPermState)
        );
        assertEquals(Tile.STATE_UNAVAILABLE, noPerm.state);
        assertEquals(SUB_SETUP, noPerm.subtitle);
    }

    @Test
    public void resolveTileSpec_syncingWhenStateNotLoadedYet() {
        WatchWirelessDebugTileService.TileSpec syncing = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", null)
        );
        assertEquals(Tile.STATE_INACTIVE, syncing.state);
        assertEquals(SUB_SYNCING, syncing.subtitle);
    }

    @Test
    public void resolveTileSpec_activeAndInactiveAndNoWifiStates() {
        WatchState activeResolvedState = new WatchState(true, true, true, false, "192.168.1.13", 41107, false, 1L);
        WatchWirelessDebugTileService.TileSpec activeResolved = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", activeResolvedState)
        );
        assertEquals(Tile.STATE_ACTIVE, activeResolved.state);
        assertEquals("192.168.1.13:41107", activeResolved.subtitle);

        WatchState activePendingPortState = new WatchState(true, true, true, false, "192.168.1.13", -1, false, 1L);
        WatchWirelessDebugTileService.TileSpec activePendingPort = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", activePendingPortState)
        );
        assertEquals(Tile.STATE_ACTIVE, activePendingPort.state);
        assertNull(activePendingPort.subtitle);

        WatchState noWifiOffState = new WatchState(true, false, false, false, "", -1, false, 1L);
        WatchWirelessDebugTileService.TileSpec noWifiOff = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", noWifiOffState)
        );
        assertEquals(Tile.STATE_INACTIVE, noWifiOff.state);
        assertEquals(SUB_NO_WIFI, noWifiOff.subtitle);

        WatchState readyOffState = new WatchState(true, true, false, false, "192.168.1.13", -1, false, 1L);
        WatchWirelessDebugTileService.TileSpec readyOff = resolve(
                new WatchBridgeClient.Snapshot(true, true, "node1", "Watch 8", readyOffState)
        );
        assertEquals(Tile.STATE_INACTIVE, readyOff.state);
        assertNull(readyOff.subtitle);
    }

    @Test
    public void shouldUpdateTile_skipsNoOpAndDetectsChanges() {
        assertFalse(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null,
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null
        ));

        // null vs empty subtitle should be treated as equal
        assertFalse(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                "",
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null
        ));
        assertFalse(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null,
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                ""
        ));

        // State change
        assertTrue(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null,
                Tile.STATE_ACTIVE,
                "Watch Wireless",
                null
        ));

        // Label change
        assertTrue(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_INACTIVE,
                "Old Label",
                null,
                Tile.STATE_INACTIVE,
                "Watch Wireless",
                null
        ));

        // Subtitle change
        assertTrue(WatchWirelessDebugTileService.shouldUpdateTile(
                Tile.STATE_ACTIVE,
                "Watch Wireless",
                "192.168.1.13:41107",
                Tile.STATE_ACTIVE,
                "Watch Wireless",
                "192.168.1.13:41108"
        ));
    }

    @Test
    public void stateStore_coldRefresh_capabilityBeforeDataItems_waitsForBoth() {
        WatchBridgeClient.StateStore store = new WatchBridgeClient.StateStore();
        assertFalse(store.isHydrated());

        int seq = store.beginRefresh();
        assertFalse(store.onRefreshCapabilityFound(seq, "node1", "Galaxy Watch"));
        assertFalse(store.isHydrated());

        WatchState state = new WatchState(true, true, true, false, "192.168.1.13", 41107, false, 100L);
        assertTrue(store.mergeDataPayload(WatchStatePayload.encode(state)));
        assertTrue(store.onRefreshDataItemsDone(seq));
        assertTrue(store.isHydrated());

        WatchBridgeClient.Snapshot snapshot = store.getSnapshot();
        assertTrue(snapshot.anyWatchConnected);
        assertTrue(snapshot.watchAppInstalled);
        assertEquals("node1", snapshot.watchNodeId);
        assertEquals("Galaxy Watch", snapshot.watchNodeName);
        assertEquals(state, snapshot.watchState);
    }

    @Test
    public void stateStore_coldRefresh_dataItemsBeforeCapability_waitsForBoth() {
        WatchBridgeClient.StateStore store = new WatchBridgeClient.StateStore();
        assertFalse(store.isHydrated());

        int seq = store.beginRefresh();
        WatchState state = new WatchState(true, true, false, false, "192.168.1.13", -1, false, 200L);
        assertTrue(store.mergeDataPayload(WatchStatePayload.encode(state)));
        assertFalse(store.onRefreshDataItemsDone(seq));
        assertFalse(store.isHydrated());

        assertTrue(store.onRefreshCapabilityFound(seq, "node1", "Galaxy Watch"));
        assertTrue(store.isHydrated());

        WatchBridgeClient.Snapshot snapshot = store.getSnapshot();
        assertTrue(snapshot.anyWatchConnected);
        assertTrue(snapshot.watchAppInstalled);
        assertEquals(state, snapshot.watchState);
    }

    @Test
    public void stateStore_coldRefresh_offlineEvenWithPersistedDataItem() {
        WatchBridgeClient.StateStore store = new WatchBridgeClient.StateStore();
        int seq = store.beginRefresh();

        WatchState cachedItemState = new WatchState(true, true, false, false, "192.168.1.13", -1, false, 150L);
        assertTrue(store.mergeDataPayload(WatchStatePayload.encode(cachedItemState)));
        assertFalse(store.onRefreshDataItemsDone(seq));

        store.prepareRefreshConnectedNodesFallback(seq);
        assertTrue(store.onRefreshConnectedNodesResult(seq, false, null));
        assertTrue(store.isHydrated());

        WatchBridgeClient.Snapshot snapshot = store.getSnapshot();
        assertFalse(snapshot.anyWatchConnected);
        assertFalse(snapshot.watchAppInstalled);
        assertNull(snapshot.watchNodeId);

        WatchWirelessDebugTileService.TileSpec spec = resolve(snapshot);
        assertEquals(Tile.STATE_UNAVAILABLE, spec.state);
        assertEquals(SUB_OFFLINE, spec.subtitle);
    }

    @Test
    public void stateStore_seedAndLiveMessageHydration_rejectsOlderDataItem() {
        WatchState initial = new WatchState(true, true, false, false, "192.168.1.13", -1, false, 100L);
        WatchBridgeClient.Snapshot warmSeed = new WatchBridgeClient.Snapshot(
                true, true, "node1", "Galaxy Watch", initial
        );

        WatchBridgeClient.StateStore seededStore = new WatchBridgeClient.StateStore();
        seededStore.seed(warmSeed);
        assertTrue(seededStore.isHydrated());
        assertEquals(initial, seededStore.getSnapshot().watchState);

        WatchBridgeClient.StateStore liveStore = new WatchBridgeClient.StateStore();
        assertFalse(liveStore.isHydrated());

        WatchState newerLive = new WatchState(true, true, true, false, "192.168.1.13", 41107, false, 500L);
        assertTrue(liveStore.onLiveStateMessage(WatchStatePayload.encode(newerLive), "node1"));
        assertTrue(liveStore.isHydrated());
        assertNotNull(liveStore.getSnapshot().watchState);
        assertEquals(41107, liveStore.getSnapshot().watchState.wifiPort);

        WatchState staleDataItem = new WatchState(true, true, false, false, "192.168.1.13", -1, false, 300L);
        assertFalse(liveStore.mergeDataPayload(WatchStatePayload.encode(staleDataItem)));
        assertEquals(newerLive, liveStore.getSnapshot().watchState);
    }
}
