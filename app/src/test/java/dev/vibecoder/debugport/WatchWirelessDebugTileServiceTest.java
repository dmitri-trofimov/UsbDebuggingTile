package dev.vibecoder.debugport;

import android.service.quicksettings.Tile;

import org.junit.Test;

import dev.vibecoder.debugport.shared.WatchState;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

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
}
