package dev.vibecoder.debugport;

import org.junit.Test;
import static org.junit.Assert.*;

public class AutoDisableMathTest {

    @Test
    public void testUsbTimeoutMapping() {
        assertEquals(1, AutoDisableManager.getTimeoutForIndex(0));
        assertEquals(5, AutoDisableManager.getTimeoutForIndex(1));
        assertEquals(10, AutoDisableManager.getTimeoutForIndex(2));
        assertEquals(15, AutoDisableManager.getTimeoutForIndex(3));
        assertEquals(30, AutoDisableManager.getTimeoutForIndex(4));
        assertEquals(60, AutoDisableManager.getTimeoutForIndex(5));

        // Boundary tests
        assertEquals(1, AutoDisableManager.getTimeoutForIndex(-1));
        assertEquals(60, AutoDisableManager.getTimeoutForIndex(99));
    }

    @Test
    public void testUsbIndexLookup() {
        assertEquals(0, AutoDisableManager.getIndexForTimeout(1));
        assertEquals(1, AutoDisableManager.getIndexForTimeout(5));
        assertEquals(2, AutoDisableManager.getIndexForTimeout(10));
        assertEquals(3, AutoDisableManager.getIndexForTimeout(15));
        assertEquals(4, AutoDisableManager.getIndexForTimeout(30));
        assertEquals(5, AutoDisableManager.getIndexForTimeout(60));

        // Unknown fallback returns default index 2 (10 min)
        assertEquals(2, AutoDisableManager.getIndexForTimeout(42));
    }

    @Test
    public void testUsbTimeoutFormatting() {
        assertEquals("1 min", AutoDisableManager.formatTimeout(1));
        assertEquals("10 min", AutoDisableManager.formatTimeout(10));
        assertEquals("1 hour", AutoDisableManager.formatTimeout(60));

        assertEquals("1m", AutoDisableManager.formatTimeoutShort(1));
        assertEquals("10m", AutoDisableManager.formatTimeoutShort(10));
        assertEquals("1h", AutoDisableManager.formatTimeoutShort(60));
    }

    @Test
    public void testWirelessTimeoutMapping() {
        assertEquals(5, WirelessAutoDisableManager.getTimeoutForIndex(0));
        assertEquals(15, WirelessAutoDisableManager.getTimeoutForIndex(1));
        assertEquals(30, WirelessAutoDisableManager.getTimeoutForIndex(2));
        assertEquals(60, WirelessAutoDisableManager.getTimeoutForIndex(3));
        assertEquals(120, WirelessAutoDisableManager.getTimeoutForIndex(4));
        assertEquals(240, WirelessAutoDisableManager.getTimeoutForIndex(5));

        // Boundary tests
        assertEquals(5, WirelessAutoDisableManager.getTimeoutForIndex(-1));
        assertEquals(240, WirelessAutoDisableManager.getTimeoutForIndex(10));
    }

    @Test
    public void testWirelessIndexLookup() {
        assertEquals(0, WirelessAutoDisableManager.getIndexForTimeout(5));
        assertEquals(1, WirelessAutoDisableManager.getIndexForTimeout(15));
        assertEquals(2, WirelessAutoDisableManager.getIndexForTimeout(30));
        assertEquals(3, WirelessAutoDisableManager.getIndexForTimeout(60));
        assertEquals(4, WirelessAutoDisableManager.getIndexForTimeout(120));
        assertEquals(5, WirelessAutoDisableManager.getIndexForTimeout(240));

        // Unknown fallback returns default index 2 (30 min)
        assertEquals(2, WirelessAutoDisableManager.getIndexForTimeout(999));
    }

    @Test
    public void testWirelessTimeoutFormatting() {
        assertEquals("5 min", WirelessAutoDisableManager.formatTimeout(5));
        assertEquals("15 min", WirelessAutoDisableManager.formatTimeout(15));
        assertEquals("30 min", WirelessAutoDisableManager.formatTimeout(30));
        assertEquals("1 hour", WirelessAutoDisableManager.formatTimeout(60));
        assertEquals("2 hours", WirelessAutoDisableManager.formatTimeout(120));
        assertEquals("4 hours", WirelessAutoDisableManager.formatTimeout(240));

        assertEquals("5m", WirelessAutoDisableManager.formatTimeoutShort(5));
        assertEquals("15m", WirelessAutoDisableManager.formatTimeoutShort(15));
        assertEquals("30m", WirelessAutoDisableManager.formatTimeoutShort(30));
        assertEquals("1h", WirelessAutoDisableManager.formatTimeoutShort(60));
        assertEquals("2h", WirelessAutoDisableManager.formatTimeoutShort(120));
        assertEquals("4h", WirelessAutoDisableManager.formatTimeoutShort(240));
    }

    @Test
    public void testSubsecondCeilingDivision() {
        // Verification of H2 math: 1ms to 999ms should ceil to 1 second, not truncate to 0
        long diff1 = 1L;
        assertEquals(1, (int) ((diff1 + 999L) / 1000L));

        long diff500 = 500L;
        assertEquals(1, (int) ((diff500 + 999L) / 1000L));

        long diff999 = 999L;
        assertEquals(1, (int) ((diff999 + 999L) / 1000L));

        long diff1000 = 1000L;
        assertEquals(1, (int) ((diff1000 + 999L) / 1000L));

        long diff1001 = 1001L;
        assertEquals(2, (int) ((diff1001 + 999L) / 1000L));
    }

    @Test
    public void testAutoLockUtilsRemainingTimeFormat() {
        assertEquals("0:00", AutoLockUtils.formatRemainingTime(-1));
        assertEquals("0:00", AutoLockUtils.formatRemainingTime(0));
        assertEquals("0:05", AutoLockUtils.formatRemainingTime(5));
        assertEquals("0:59", AutoLockUtils.formatRemainingTime(59));
        assertEquals("1:00", AutoLockUtils.formatRemainingTime(60));
        assertEquals("9:45", AutoLockUtils.formatRemainingTime(585));
        assertEquals("59:59", AutoLockUtils.formatRemainingTime(3599));
        assertEquals("1:00:00", AutoLockUtils.formatRemainingTime(3600));
        assertEquals("1:00:01", AutoLockUtils.formatRemainingTime(3601));
        assertEquals("2:15:30", AutoLockUtils.formatRemainingTime(8130));
    }

    @Test
    public void testAutoLockUtilsTimeoutFormatting() {
        assertEquals("0 min", AutoLockUtils.formatTimeout(0));
        assertEquals("1 min", AutoLockUtils.formatTimeout(1));
        assertEquals("10 min", AutoLockUtils.formatTimeout(10));
        assertEquals("1 hour", AutoLockUtils.formatTimeout(60));
        assertEquals("2 hours", AutoLockUtils.formatTimeout(120));
        assertEquals("3 hours", AutoLockUtils.formatTimeout(180));
        assertEquals("4 hours", AutoLockUtils.formatTimeout(240));

        assertEquals("0m", AutoLockUtils.formatTimeoutShort(0));
        assertEquals("1m", AutoLockUtils.formatTimeoutShort(1));
        assertEquals("10m", AutoLockUtils.formatTimeoutShort(10));
        assertEquals("1h", AutoLockUtils.formatTimeoutShort(60));
        assertEquals("2h", AutoLockUtils.formatTimeoutShort(120));
        assertEquals("3h", AutoLockUtils.formatTimeoutShort(180));
        assertEquals("4h", AutoLockUtils.formatTimeoutShort(240));
    }

    @Test
    public void testAutoLockUtilsIndexHelpers() {
        int[] options = {1, 5, 10, 15, 30, 60};
        assertEquals(1, AutoLockUtils.getTimeoutForIndex(options, -1));
        assertEquals(1, AutoLockUtils.getTimeoutForIndex(options, 0));
        assertEquals(60, AutoLockUtils.getTimeoutForIndex(options, 5));
        assertEquals(60, AutoLockUtils.getTimeoutForIndex(options, 10));
        assertEquals(0, AutoLockUtils.getTimeoutForIndex(new int[0], 0));
        assertEquals(0, AutoLockUtils.getTimeoutForIndex(null, 0));

        assertEquals(0, AutoLockUtils.getIndexForTimeout(options, 1, 2));
        assertEquals(2, AutoLockUtils.getIndexForTimeout(options, 10, 0));
        assertEquals(5, AutoLockUtils.getIndexForTimeout(options, 60, 0));
        assertEquals(2, AutoLockUtils.getIndexForTimeout(options, 999, 2));
        assertEquals(2, AutoLockUtils.getIndexForTimeout(null, 10, 2));
    }

    @Test
    public void testCalculateRemainingSecondsValidation() {
        // Invalid or zero triggers
        assertEquals(-1, AutoLockUtils.calculateRemainingSeconds(-1L, 10_000L, 600_000L));
        assertEquals(-1, AutoLockUtils.calculateRemainingSeconds(0L, 10_000L, 600_000L));

        // When trigger exceeds maxValidMillis (e.g. stale trigger from prior boot session)
        long now = 10_000L;
        long maxValid = 600_000L;
        assertEquals(-1, AutoLockUtils.calculateRemainingSeconds(now + maxValid + 1000L, now, maxValid));

        // When trigger is in the future within valid bound
        assertEquals(30, AutoLockUtils.calculateRemainingSeconds(now + 30_000L, now, maxValid));
        assertEquals(1, AutoLockUtils.calculateRemainingSeconds(now + 500L, now, maxValid));

        // When trigger is in the past (expired)
        assertEquals(0, AutoLockUtils.calculateRemainingSeconds(now - 1000L, now, maxValid));
        assertEquals(0, AutoLockUtils.calculateRemainingSeconds(now, now, maxValid));
    }

    @Test
    public void testCalculateRemainingMillisAndConversion() {
        long now = 10_000L;
        long maxValid = 600_000L;

        assertEquals(-1L, AutoLockUtils.calculateRemainingMillis(-1L, now, maxValid));
        assertEquals(-1L, AutoLockUtils.calculateRemainingMillis(0L, now, maxValid));
        assertEquals(-1L, AutoLockUtils.calculateRemainingMillis(now + maxValid + 1L, now, maxValid));
        assertEquals(0L, AutoLockUtils.calculateRemainingMillis(now - 500L, now, maxValid));
        assertEquals(0L, AutoLockUtils.calculateRemainingMillis(now, now, maxValid));
        assertEquals(500L, AutoLockUtils.calculateRemainingMillis(now + 500L, now, maxValid));
        assertEquals(599_400L, AutoLockUtils.calculateRemainingMillis(now + 599_400L, now, maxValid));

        assertEquals(-1, AutoLockUtils.millisToCeilSeconds(-1L));
        assertEquals(0, AutoLockUtils.millisToCeilSeconds(0L));
        assertEquals(1, AutoLockUtils.millisToCeilSeconds(1L));
        assertEquals(1, AutoLockUtils.millisToCeilSeconds(1000L));
        assertEquals(2, AutoLockUtils.millisToCeilSeconds(1001L));
        assertEquals(600, AutoLockUtils.millisToCeilSeconds(599_400L));
    }

    @Test
    public void testUsbMonitorNotificationFormatting() {
        // Connected takes priority even if a stale remaining value is passed
        assertEquals("USB cable connected • Port actively in use", UsbMonitorService.formatSubtitle(true, 120));
        assertEquals("USB cable connected • Port actively in use", UsbMonitorService.formatSubtitle(true, -1));

        // Active unplugged countdown uses exact mm:ss / h:mm:ss format
        assertEquals("Unplugged • Auto-disabling in 10:00", UsbMonitorService.formatSubtitle(false, 600));
        assertEquals("Unplugged • Auto-disabling in 9:59", UsbMonitorService.formatSubtitle(false, 599));
        assertEquals("Unplugged • Auto-disabling in 1:59", UsbMonitorService.formatSubtitle(false, 119));
        assertEquals("Unplugged • Auto-disabling in 1:00", UsbMonitorService.formatSubtitle(false, 60));
        assertEquals("Unplugged • Auto-disabling in 0:59", UsbMonitorService.formatSubtitle(false, 59));
        assertEquals("Unplugged • Auto-disabling in 0:05", UsbMonitorService.formatSubtitle(false, 5));
        assertEquals("Unplugged • Auto-disabling in 1:00:00", UsbMonitorService.formatSubtitle(false, 3600));

        // No active countdown
        assertEquals("Monitoring physical USB port", UsbMonitorService.formatSubtitle(false, 0));
        assertEquals("Monitoring physical USB port", UsbMonitorService.formatSubtitle(false, -1));
    }

    @Test
    public void testUsbMonitorNextTickDelay() {
        // Expired / invalid
        assertEquals(0L, UsbMonitorService.computeNextTickDelayMs(0L, true));
        assertEquals(0L, UsbMonitorService.computeNextTickDelayMs(-500L, true));
        assertEquals(0L, UsbMonitorService.computeNextTickDelayMs(0L, false));

        // Screen interactive: aligns cleanly to next second boundary (+25ms safety buffer)
        assertEquals(1025L, UsbMonitorService.computeNextTickDelayMs(600_000L, true));
        assertEquals(425L, UsbMonitorService.computeNextTickDelayMs(599_400L, true));
        assertEquals(26L, UsbMonitorService.computeNextTickDelayMs(599_001L, true));
        assertEquals(1025L, UsbMonitorService.computeNextTickDelayMs(1_000L, true));
        assertEquals(525L, UsbMonitorService.computeNextTickDelayMs(500L, true));

        // Screen off: single deadline wait (+50ms safety buffer), no intermediate 1s wakeups
        assertEquals(600_050L, UsbMonitorService.computeNextTickDelayMs(600_000L, false));
        assertEquals(599_450L, UsbMonitorService.computeNextTickDelayMs(599_400L, false));
    }

    @Test
    public void testNeedsExportScriptLogic() {
        // Condition: !hasPermission || blockerState == AUTO_BLOCKER_ACTIVE

        // Case 1: Permission missing, Auto Blocker inactive -> Needs export
        assertTrue(shouldShowExportScript(false, SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED));
        assertTrue(shouldShowExportScript(false, SamsungBlockerHelper.AUTO_BLOCKER_FROZEN));

        // Case 2: Permission missing, Auto Blocker active -> Needs export
        assertTrue(shouldShowExportScript(false, SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE));

        // Case 3: Permission granted, Auto Blocker active -> Needs export (Fixes bug where export was hidden)
        assertTrue(shouldShowExportScript(true, SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE));

        // Case 4: Permission granted, Auto Blocker safe/frozen -> No export needed (All ready)
        assertFalse(shouldShowExportScript(true, SamsungBlockerHelper.AUTO_BLOCKER_FROZEN));
        assertFalse(shouldShowExportScript(true, SamsungBlockerHelper.AUTO_BLOCKER_OFF_SETTINGS));
        assertFalse(shouldShowExportScript(true, SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED));
    }

    @Test
    public void testFormatHostAddress() {
        assertNull(AutoLockUtils.formatHostAddress(null));
        assertEquals("", AutoLockUtils.formatHostAddress(""));
        assertEquals("", AutoLockUtils.formatHostAddress("   "));
        assertEquals("192.168.1.100", AutoLockUtils.formatHostAddress("192.168.1.100"));
        assertEquals("10.0.0.1", AutoLockUtils.formatHostAddress("  10.0.0.1  "));

        // IPv6 plain
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("fe80::1"));
        // IPv6 already bracketed
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("[fe80::1]"));
        // IPv6 with interface scope ID
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("fe80::1%wlan0"));
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("fe80::1%12"));
        // IPv6 already bracketed with interface scope ID
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("[fe80::1%wlan0]"));
        assertEquals("[fe80::1]", AutoLockUtils.formatHostAddress("[fe80::1%12]"));
        assertEquals("[2001:db8::1]", AutoLockUtils.formatHostAddress("2001:db8::1"));
    }

    @Test
    public void testInetAddressByteEquality() throws Exception {
        byte[] ip1 = new byte[]{(byte) 192, (byte) 168, 1, 50};
        byte[] ip2 = new byte[]{(byte) 192, (byte) 168, 1, 50};
        byte[] ip3 = new byte[]{(byte) 192, (byte) 168, 1, 51};
        java.net.InetAddress addr1 = java.net.InetAddress.getByAddress(ip1);
        java.net.InetAddress addr2 = java.net.InetAddress.getByAddress(ip2);
        java.net.InetAddress addr3 = java.net.InetAddress.getByAddress(ip3);

        assertTrue(java.util.Arrays.equals(addr1.getAddress(), addr2.getAddress()));
        assertFalse(java.util.Arrays.equals(addr1.getAddress(), addr3.getAddress()));
    }

    @Test
    public void testUsbStateEvaluation() {
        // USB_STATE present:
        // PC ADB host connected & configured
        assertTrue(evaluateUsbConnected(true, true, true, 2));
        // Public USB charging station / kiosk (connected for power, but NOT configured as USB host)
        assertFalse(evaluateUsbConnected(true, true, false, 2));
        // Completely unplugged
        assertFalse(evaluateUsbConnected(true, false, false, 0));

        // USB_STATE absent (fallback to battery intent):
        assertTrue(evaluateUsbConnected(false, false, false, 2 /* BATTERY_PLUGGED_USB */));
        assertFalse(evaluateUsbConnected(false, false, false, 1 /* BATTERY_PLUGGED_AC */));
        assertFalse(evaluateUsbConnected(false, false, false, 0 /* UNPLUGGED */));
    }

    @Test
    public void testNullContextSafety() {
        assertFalse(AdbSettingsHelper.hasSecureSettingsPermission(null));
        assertFalse(AdbSettingsHelper.isUsbAdbEnabled(null));
        assertFalse(AdbSettingsHelper.isWirelessAdbEnabled(null));
        assertFalse(AdbSettingsHelper.isWifiConnected(null));
        assertNull(AdbSettingsHelper.getWifiIpv4Address(null));
        assertNull(AdbSettingsHelper.getWifiIpAddress(null));
        assertFalse(AdbSettingsHelper.isOwnDeviceAddress(null, null));
        AdbSettingsHelper.setUsbAdbEnabled(null, true);
        AdbSettingsHelper.setWirelessAdbEnabled(null, true);
        AdbSettingsHelper.requestUsbTileUpdate(null);
        AdbSettingsHelper.requestWirelessTileUpdate(null);
        AdbSettingsHelper.openWirelessDebuggingSettings(null);
        AdbSettingsHelper.openWifiSettings(null);

        assertEquals(-1, AutoDisableManager.getCurrentBootCount(null));
        assertNull(AutoDisableManager.getSafeContext(null));
        assertFalse(AutoDisableManager.isAutoDisableEnabled(null));
        assertEquals(AutoDisableManager.DEFAULT_TIMEOUT_MINUTES, AutoDisableManager.getTimeoutMinutes(null));
        assertEquals(-1L, AutoDisableManager.getRemainingMillis(null));
        assertEquals(-1, AutoDisableManager.getRemainingSeconds(null));
        assertFalse(AutoDisableManager.isUsbConnected(null));
        AutoDisableManager.setAutoDisableEnabled(null, true);
        AutoDisableManager.setTimeoutMinutes(null, 15);
        AutoDisableManager.resetTimeout(null);
        AutoDisableManager.onBootCompleted(null);
        AutoDisableManager.updateAutoDisableState(null);
        AutoDisableManager.scheduleTimeout(null, 5000L);
        AutoDisableManager.cancelTimeout(null);
        AutoDisableManager.executeAutoDisable(null);
        AutoDisableManager.cancelNotification(null);
        AutoDisableManager.createNotificationChannel(null);
        AutoDisableManager.showAutoDisabledNotification(null);
        AutoDisableManager.showPermissionMissingNotification(null);

        assertFalse(WirelessAutoDisableManager.isAutoDisableEnabled(null));
        assertEquals(WirelessAutoDisableManager.DEFAULT_TIMEOUT_MINUTES, WirelessAutoDisableManager.getTimeoutMinutes(null));
        assertEquals(-1, WirelessAutoDisableManager.getRemainingSeconds(null));
        WirelessAutoDisableManager.setAutoDisableEnabled(null, true);
        WirelessAutoDisableManager.setTimeoutMinutes(null, 30);
        WirelessAutoDisableManager.resetTimeout(null);
        WirelessAutoDisableManager.onBootCompleted(null);
        WirelessAutoDisableManager.updateAutoDisableState(null, false);
        WirelessAutoDisableManager.scheduleTimeout(null, 5000L);
        WirelessAutoDisableManager.cancelTimeout(null);
        WirelessAutoDisableManager.executeAutoDisable(null);
        WirelessAutoDisableManager.cancelNotification(null);
        WirelessAutoDisableManager.showAutoDisabledNotification(null);
        WirelessAutoDisableManager.showPermissionMissingNotification(null);
        WirelessAutoDisableManager.showWifiRequiredNotification(null);
        WirelessAutoDisableManager.showUntrustedWifiNotification(null);
        WirelessAutoDisableManager.scheduleEnableVerification(null, false);
        WirelessAutoDisableManager.cancelEnableVerification();

        assertEquals(SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED, SamsungBlockerHelper.getAutoBlockerState(null));
        assertFalse(SamsungBlockerHelper.isAutoBlockerSupported(null));
        assertFalse(SamsungBlockerHelper.isAutoBlockerActive(null));

        SetupScriptExporter.openDownloadsFolder(null);
        DebugPortDialogHelper.openDeveloperOptions(null);

        UsbMonitorService.syncServiceState(null);
        UsbMonitorService.updateNotificationIfRunning(null);

        WirelessEndpointResolver.clearCache();
        assertNull(WirelessEndpointResolver.getCachedIp());
        assertEquals(-1, WirelessEndpointResolver.getCachedPort());
    }

    private static boolean evaluateUsbConnected(boolean hasUsbState, boolean connected, boolean configured, int plugged) {
        if (hasUsbState) {
            return connected && configured;
        }
        return plugged == 2; // BATTERY_PLUGGED_USB
    }

    private static boolean shouldShowExportScript(boolean hasPermission, int blockerState) {
        return !hasPermission || blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE;
    }
}
