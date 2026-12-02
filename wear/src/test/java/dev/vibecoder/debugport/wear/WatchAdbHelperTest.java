package dev.vibecoder.debugport.wear;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

    @Test
    public void shouldTriggerProbeRecovery_enforcesPreconditionsRetriesAndCooldown() {
        long cooldown = WatchWifiWakeManager.AUTO_RECOVER_COOLDOWN_MS;
        int maxRetries = WatchWifiWakeManager.MAX_CONSECUTIVE_PROBE_RECOVERIES;

        // Happy path on first timeout
        assertTrue(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));

        // Disabled toggles block recovery
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                false, true, true, true, false, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, false, true, true, false, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));

        // Disconnected Wi-Fi or Wireless ADB off or in-flight transitions block recovery
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, false, true, false, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, false, false, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, false, 0, maxRetries, 20_000L, 0L, cooldown
        ));
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, true, 0, maxRetries, 20_000L, 0L, cooldown
        ));

        // Retry cap enforced
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, false, maxRetries, maxRetries, 100_000L, 0L, cooldown
        ));

        // Cooldown enforced
        assertFalse(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, false, 1, maxRetries, 25_000L, 20_000L, cooldown
        ));
        assertTrue(WatchWifiWakeManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, false, 1, maxRetries, 20_000L + cooldown, 20_000L, cooldown
        ));
    }

    @Test
    public void didWifiIpChange_detectsActualIpv4TransitionsOnly() {
        assertFalse(WatchWifiWakeManager.didWifiIpChange(null, "192.168.1.10"));
        assertFalse(WatchWifiWakeManager.didWifiIpChange("", "192.168.1.10"));
        assertFalse(WatchWifiWakeManager.didWifiIpChange("192.168.1.10", null));
        assertFalse(WatchWifiWakeManager.didWifiIpChange("192.168.1.10", ""));
        assertFalse(WatchWifiWakeManager.didWifiIpChange("192.168.1.10", "192.168.1.10"));
        assertTrue(WatchWifiWakeManager.didWifiIpChange("192.168.1.10", "192.168.1.25"));
    }

    @Test
    public void didWifiIpAppear_detectsInitialDhcpAssignmentAfterOnAvailable() {
        assertTrue(WatchWifiWakeManager.didWifiIpAppear(null, "192.168.1.13"));
        assertTrue(WatchWifiWakeManager.didWifiIpAppear("", "192.168.1.13"));
        assertFalse(WatchWifiWakeManager.didWifiIpAppear("192.168.1.13", "192.168.1.13"));
        assertFalse(WatchWifiWakeManager.didWifiIpAppear("192.168.1.13", "192.168.1.20"));
        assertFalse(WatchWifiWakeManager.didWifiIpAppear(null, null));
        assertFalse(WatchWifiWakeManager.didWifiIpAppear(null, ""));
    }

    @Test
    public void deriveFallbackGatewayIpv4_derivesStandardRouterHostSafely() {
        assertEquals("192.168.1.1", WatchAdbHelper.deriveFallbackGatewayIpv4("192.168.1.13"));
        assertEquals("10.0.0.254", WatchAdbHelper.deriveFallbackGatewayIpv4("10.0.0.1"));
        assertNull(WatchAdbHelper.deriveFallbackGatewayIpv4(null));
        assertNull(WatchAdbHelper.deriveFallbackGatewayIpv4(""));
        assertNull(WatchAdbHelper.deriveFallbackGatewayIpv4("fe80::1"));
        assertNull(WatchAdbHelper.deriveFallbackGatewayIpv4("192.168.1.999"));
    }

    @Test
    public void adbInstancePrefix_matchesStableDeviceSerialAcrossPortCycles() {
        String prefix = WatchEndpointResolver.extractAdbInstancePrefix("adb-RFAY70QJCCD-0Vw61P");
        assertEquals("adb-RFAY70QJCCD-", prefix);
        assertTrue(WatchEndpointResolver.matchesOwnServicePrefix("adb-RFAY70QJCCD-9xYz12", prefix));
        assertFalse(WatchEndpointResolver.matchesOwnServicePrefix("adb-R5CW12R7S5L-0ok29a", prefix));
        assertFalse(WatchEndpointResolver.matchesOwnServicePrefix(null, prefix));
        assertNull(WatchEndpointResolver.extractAdbInstancePrefix(null));
        assertNull(WatchEndpointResolver.extractAdbInstancePrefix("   "));
    }
}
