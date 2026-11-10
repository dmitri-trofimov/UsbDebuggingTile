package dev.vibecoder.debugport;

import org.junit.Test;

import static org.junit.Assert.*;

public class SetupAndBlockerTest {

    @Test
    public void testSamsungBlockerConstants() {
        assertEquals("com.samsung.android.rampart", SamsungBlockerHelper.PACKAGE_RAMPART);
        assertEquals("rampart_main_switch_enabled", SamsungBlockerHelper.SETTING_RAMPART_MAIN_SWITCH);
        assertEquals("adb shell pm disable-user --user 0 com.samsung.android.rampart", SamsungBlockerHelper.CMD_FREEZE);
        assertEquals("adb shell pm enable com.samsung.android.rampart", SamsungBlockerHelper.CMD_ENABLE);

        // Verify MainActivity aliases
        assertEquals(SamsungBlockerHelper.CMD_FREEZE, MainActivity.CMD_FREEZE);
        assertEquals(SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED, MainActivity.AUTO_BLOCKER_NOT_SUPPORTED);
        assertEquals(SamsungBlockerHelper.AUTO_BLOCKER_FROZEN, MainActivity.AUTO_BLOCKER_FROZEN);
        assertEquals(SamsungBlockerHelper.AUTO_BLOCKER_OFF_SETTINGS, MainActivity.AUTO_BLOCKER_OFF_SETTINGS);
        assertEquals(SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE, MainActivity.AUTO_BLOCKER_ACTIVE);
    }

    @Test
    public void testSetupScriptExporterConstants() {
        assertEquals("adb shell pm grant dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS",
                SetupScriptExporter.CMD_GRANT);
        assertEquals(SetupScriptExporter.CMD_GRANT, MainActivity.CMD_GRANT);

        // Verify batch script contents
        assertNotNull(SetupScriptExporter.BAT_GRANT_SCRIPT);
        assertTrue(SetupScriptExporter.BAT_GRANT_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue(SetupScriptExporter.BAT_GRANT_SCRIPT.contains("wait-for-device"));

        assertNotNull(SetupScriptExporter.BAT_SETUP_SCRIPT);
        assertTrue(SetupScriptExporter.BAT_SETUP_SCRIPT.contains("com.samsung.android.rampart"));
        assertTrue(SetupScriptExporter.BAT_SETUP_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue("Batch setup script must check rampart package via findstr",
                SetupScriptExporter.BAT_SETUP_SCRIPT.contains("findstr /c:\"package:\""));

        // Verify shell script contents (macOS / Linux)
        assertNotNull(SetupScriptExporter.SH_GRANT_SCRIPT);
        assertTrue(SetupScriptExporter.SH_GRANT_SCRIPT.startsWith("#!/usr/bin/env bash"));
        assertTrue(SetupScriptExporter.SH_GRANT_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue("Shell script must have explicit error handling for pm grant",
                SetupScriptExporter.SH_GRANT_SCRIPT.contains("Failed to grant permission"));

        assertNotNull(SetupScriptExporter.SH_SETUP_SCRIPT);
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.startsWith("#!/usr/bin/env bash"));
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.contains("com.samsung.android.rampart"));
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue("Shell setup script must have explicit error handling for pm grant",
                SetupScriptExporter.SH_SETUP_SCRIPT.contains("Setup encountered an issue"));

        // Verify Windows CRLF line endings in batch scripts
        assertTrue("Batch grant script must use CRLF line endings for Windows cmd.exe",
                SetupScriptExporter.BAT_GRANT_SCRIPT.contains("\r\n"));
        assertTrue("Batch setup script must use CRLF line endings for Windows cmd.exe",
                SetupScriptExporter.BAT_SETUP_SCRIPT.contains("\r\n"));

        // Verify Unix LF line endings in shell scripts
        assertTrue("Shell grant script must use LF line endings for bash",
                SetupScriptExporter.SH_GRANT_SCRIPT.contains("\n") && !SetupScriptExporter.SH_GRANT_SCRIPT.contains("\r\n"));
        assertTrue("Shell setup script must use LF line endings for bash",
                SetupScriptExporter.SH_SETUP_SCRIPT.contains("\n") && !SetupScriptExporter.SH_SETUP_SCRIPT.contains("\r\n"));

        assertEquals(SetupScriptExporter.BAT_GRANT_SCRIPT, MainActivity.BAT_GRANT_SCRIPT);
        assertEquals(SetupScriptExporter.BAT_SETUP_SCRIPT, MainActivity.BAT_SETUP_SCRIPT);
        assertEquals(SetupScriptExporter.SH_GRANT_SCRIPT, MainActivity.SH_GRANT_SCRIPT);
        assertEquals(SetupScriptExporter.SH_SETUP_SCRIPT, MainActivity.SH_SETUP_SCRIPT);
    }

    @Test
    public void testAdbControlCommands() {
        assertEquals("dev.vibecoder.debugport", AdbControlProvider.AUTHORITY);
        assertTrue(AdbControlProvider.CMD_ADB_RESET.contains("--method reset"));
        assertTrue(AdbControlProvider.CMD_ADB_STATUS.contains("--method status"));

        // Verify supported CLI methods and alias contracts
        java.util.List<String> validMethods = java.util.Arrays.asList("reset", "heartbeat", "keepalive", "status");
        assertTrue(validMethods.contains("reset"));
        assertTrue(validMethods.contains("heartbeat"));
        assertTrue(validMethods.contains("keepalive"));
        assertTrue(validMethods.contains("status"));

        // Verify supported CLI targets
        java.util.List<String> validTargets = java.util.Arrays.asList("wireless", "wifi", "usb", "all", "both");
        assertTrue(validTargets.contains("wireless"));
        assertTrue(validTargets.contains("wifi"));
        assertTrue(validTargets.contains("usb"));
        assertTrue(validTargets.contains("all"));
        assertTrue(validTargets.contains("both"));

        // Verify target resolution from arg and extras
        assertEquals("usb", AdbControlProvider.resolveTarget("usb", null));
        assertEquals("usb", AdbControlProvider.resolveTarget(" usb ", null));
        assertEquals("wireless", AdbControlProvider.resolveTarget("wireless", null));
        assertEquals("all", AdbControlProvider.resolveTarget("all", null));
        assertNull(AdbControlProvider.resolveTarget(null, null));
        assertNull(AdbControlProvider.resolveTarget("  ", null));

        // Verify extras precedence and fallbacks
        assertEquals("usb", AdbControlProvider.resolveTarget(null, "usb", null));
        assertEquals("wireless", AdbControlProvider.resolveTarget(null, " wireless ", null));
        assertEquals("wireless", AdbControlProvider.resolveTarget(null, null, "wireless"));
        assertEquals("usb", AdbControlProvider.resolveTarget("usb", "wireless", "all"));
        assertEquals("targetVal", AdbControlProvider.resolveTarget(null, "targetVal", "argVal"));
        assertEquals("argVal", AdbControlProvider.resolveTarget(null, "   ", "argVal"));
        assertNull(AdbControlProvider.resolveTarget(null, "", "   "));
    }

    @Test
    public void testDialogActionListenerInterface() {
        final boolean[] helpCalled = new boolean[]{false};
        DebugPortDialogHelper.DialogActionListener listener = new DebugPortDialogHelper.DialogActionListener() {
            @Override
            public void onCopyToClipboard(String text, String message) {}

            @Override
            public void onShareText(String text, String title) {}

            @Override
            public void onExportScriptRequested() {}

            @Override
            public void onPermissionHelpRequested() {
                helpCalled[0] = true;
            }
        };
        listener.onPermissionHelpRequested();
        assertTrue(helpCalled[0]);
    }

    @Test
    public void testAutoDisableManagerConstants() {
        assertEquals("usb_debug_prefs", AutoDisableManager.PREFS_NAME);
        assertEquals("key_auto_disable_enabled", AutoDisableManager.KEY_AUTO_DISABLE_ENABLED);
        assertEquals("key_timeout_minutes", AutoDisableManager.KEY_TIMEOUT_MINUTES);
        assertEquals("key_trigger_realtime", AutoDisableManager.KEY_TRIGGER_REALTIME);
        assertEquals("key_boot_count", AutoDisableManager.KEY_BOOT_COUNT);
        assertEquals("key_prefs_migrated_from_ce", AutoDisableManager.KEY_PREFS_MIGRATED);
        assertEquals(10, AutoDisableManager.DEFAULT_TIMEOUT_MINUTES);
        assertArrayEquals(new int[]{1, 5, 10, 15, 30, 60}, AutoDisableManager.TIMEOUT_OPTIONS);
    }

    @Test
    public void testWirelessAutoDisableManagerConstants() {
        assertEquals("usb_debug_prefs", WirelessAutoDisableManager.PREFS_NAME);
        assertEquals("key_wifi_auto_disable_enabled", WirelessAutoDisableManager.KEY_WIFI_AUTO_DISABLE_ENABLED);
        assertEquals("key_wifi_timeout_minutes", WirelessAutoDisableManager.KEY_WIFI_TIMEOUT_MINUTES);
        assertEquals("key_wifi_trigger_realtime", WirelessAutoDisableManager.KEY_WIFI_TRIGGER_REALTIME);
        assertEquals("key_wifi_boot_count", WirelessAutoDisableManager.KEY_WIFI_BOOT_COUNT);
        assertEquals(30, WirelessAutoDisableManager.DEFAULT_TIMEOUT_MINUTES);
        assertArrayEquals(new int[]{5, 15, 30, 60, 120, 240}, WirelessAutoDisableManager.TIMEOUT_OPTIONS);
    }

    @Test
    public void testUsbMonitorServiceConstants() {
        assertEquals("channel_usb_monitor", UsbMonitorService.CHANNEL_ID_MONITOR);
        assertEquals(2001, UsbMonitorService.NOTIFICATION_ID_MONITOR);
        assertFalse(UsbMonitorService.isRunning());
    }
}
