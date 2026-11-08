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

        // Verify shell script contents (macOS / Linux)
        assertNotNull(SetupScriptExporter.SH_GRANT_SCRIPT);
        assertTrue(SetupScriptExporter.SH_GRANT_SCRIPT.startsWith("#!/usr/bin/env bash"));
        assertTrue(SetupScriptExporter.SH_GRANT_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));

        assertNotNull(SetupScriptExporter.SH_SETUP_SCRIPT);
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.startsWith("#!/usr/bin/env bash"));
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.contains("com.samsung.android.rampart"));
        assertTrue(SetupScriptExporter.SH_SETUP_SCRIPT.contains("dev.vibecoder.debugport android.permission.WRITE_SECURE_SETTINGS"));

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
    }
}
