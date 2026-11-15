package dev.vibecoder.debugport.wear;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WatchAdbHelperTest {

    @Test
    public void didEnableRevert_onlyTrueWhenEnableAttemptRevertedToOff() {
        assertTrue(WatchAdbHelper.didEnableRevert(true, false));
        assertFalse(WatchAdbHelper.didEnableRevert(true, true));
        assertFalse(WatchAdbHelper.didEnableRevert(false, false));
        assertFalse(WatchAdbHelper.didEnableRevert(false, true));
    }

    @Test
    public void isDirectWifiOrEthernet_handlesNullSafely() {
        assertFalse(WatchAdbHelper.isDirectWifiOrEthernet(null));
    }

    @Test
    public void shouldTriggerAutoRecover_requiresPriorWifiAndDropAndCooldown() {
        long cooldown = WatchWifiWakeManager.AUTO_RECOVER_COOLDOWN_MS;
        // Initial connection (never had Wi-Fi or never dropped) must not trigger restart
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, false, false, 10_000L, 0L, cooldown));
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, true, false, 10_000L, 0L, cooldown));
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, false, true, 10_000L, 0L, cooldown));

        // Disabled toggles must suppress recovery
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(false, true, true, true, 10_000L, 0L, cooldown));
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(true, false, true, true, 10_000L, 0L, cooldown));

        // First drop recovery succeeds
        assertTrue(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, true, true, 20_000L, 0L, cooldown));

        // Within cooldown window is blocked; after cooldown succeeds
        assertFalse(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, true, true, 25_000L, 20_000L, cooldown));
        assertTrue(WatchWifiWakeManager.shouldTriggerAutoRecover(true, true, true, true, 20_000L + cooldown, 20_000L, cooldown));
    }
}
