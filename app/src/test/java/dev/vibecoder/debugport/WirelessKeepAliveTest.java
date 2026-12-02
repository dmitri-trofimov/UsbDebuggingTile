package dev.vibecoder.debugport;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WirelessKeepAliveTest {

    @Test
    public void defaults_keepAliveAndAutoRecoverEnabledOutOfTheBox() {
        assertTrue(WirelessKeepAliveManager.DEFAULT_KEEP_ALIVE_ENABLED);
        assertTrue(WirelessKeepAliveManager.DEFAULT_AUTO_RECOVER_ENABLED);
    }

    @Test
    public void shouldTriggerAutoRecover_requiresPreconditionsAndCooldown() {
        long cooldown = WirelessKeepAliveManager.AUTO_RECOVER_COOLDOWN_MS;

        // Initial connection (never had Wi-Fi or never dropped) must not trigger restart
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, false, false, 10_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, true, false, 10_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, false, true, 10_000L, 0L, cooldown));

        // Disabled toggles or missing permission must suppress recovery
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                false, true, true, true, true, 10_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, false, true, true, true, 10_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, false, true, true, 10_000L, 0L, cooldown));

        // First drop recovery succeeds
        assertTrue(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, true, true, 20_000L, 0L, cooldown));

        // Cooldown enforced
        assertFalse(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, true, true, 25_000L, 20_000L, cooldown));
        assertTrue(WirelessKeepAliveManager.shouldTriggerAutoRecover(
                true, true, true, true, true, 20_000L + cooldown, 20_000L, cooldown));
    }

    @Test
    public void shouldTriggerProbeRecovery_enforcesPreconditionsRetriesAndCooldown() {
        long cooldown = WirelessKeepAliveManager.AUTO_RECOVER_COOLDOWN_MS;
        int maxRetries = WirelessKeepAliveManager.MAX_CONSECUTIVE_PROBE_RECOVERIES;

        // Happy path on first timeout
        assertTrue(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, false, 0, maxRetries, 20_000L, 0L, cooldown));

        // Disabled toggles or missing permission block recovery
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                false, true, true, true, true, false, 0, maxRetries, 20_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, false, true, true, true, false, 0, maxRetries, 20_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, false, true, true, false, 0, maxRetries, 20_000L, 0L, cooldown));

        // Wireless ADB off, Wi-Fi off, or restart already in-flight block recovery
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, false, true, false, 0, maxRetries, 20_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, false, false, 0, maxRetries, 20_000L, 0L, cooldown));
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, true, 0, maxRetries, 20_000L, 0L, cooldown));

        // Retry cap enforced
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, false, maxRetries, maxRetries, 100_000L, 0L, cooldown));

        // Cooldown enforced
        assertFalse(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, false, 1, maxRetries, 25_000L, 20_000L, cooldown));
        assertTrue(WirelessKeepAliveManager.shouldTriggerProbeRecovery(
                true, true, true, true, true, false, 1, maxRetries, 20_000L + cooldown, 20_000L, cooldown));
    }

    @Test
    public void didWifiIpChange_detectsActualIpv4TransitionsOnly() {
        assertFalse(WirelessKeepAliveManager.didWifiIpChange(null, "192.168.1.10"));
        assertFalse(WirelessKeepAliveManager.didWifiIpChange("", "192.168.1.10"));
        assertFalse(WirelessKeepAliveManager.didWifiIpChange("192.168.1.10", null));
        assertFalse(WirelessKeepAliveManager.didWifiIpChange("192.168.1.10", ""));
        assertFalse(WirelessKeepAliveManager.didWifiIpChange("192.168.1.10", "192.168.1.10"));
        assertTrue(WirelessKeepAliveManager.didWifiIpChange("192.168.1.10", "192.168.1.25"));
    }

    @Test
    public void formatSubtitle_reflectsPriorityOfServiceStates() {
        assertEquals("Recovering Wireless ADB…",
                WirelessKeepAliveService.formatSubtitle(true, true, true, 120));
        assertEquals("Waiting for Wi-Fi to reconnect…",
                WirelessKeepAliveService.formatSubtitle(false, true, true, 120));
        assertEquals("Keeping Wi-Fi & mDNS awake • Off in 2:00",
                WirelessKeepAliveService.formatSubtitle(false, false, true, 120));
        assertEquals("Keeping Wi-Fi & mDNS awake • Auto-recover on",
                WirelessKeepAliveService.formatSubtitle(false, false, true, -1));
        assertEquals("Keeping Wi-Fi & mDNS awake",
                WirelessKeepAliveService.formatSubtitle(false, false, false, -1));
    }

    @Test
    public void adbInstancePrefix_prioritizesOwnDeviceServiceOverOtherLanDevices() {
        String prefix = WirelessEndpointResolver.extractAdbInstancePrefix("adb-R5CW12R7S5L-0ok29a");
        assertEquals("adb-R5CW12R7S5L-", prefix);
        assertTrue(WirelessEndpointResolver.matchesOwnServicePrefix("adb-R5CW12R7S5L-AbC123", prefix));
        assertFalse(WirelessEndpointResolver.matchesOwnServicePrefix("adb-RFAY70QJCCD-0Vw61P", prefix));
        assertNull(WirelessEndpointResolver.extractAdbInstancePrefix(""));
    }
}
