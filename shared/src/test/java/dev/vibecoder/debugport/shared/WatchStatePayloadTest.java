package dev.vibecoder.debugport.shared;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WatchStatePayloadTest {

    @Test
    public void encodeDecode_roundTripsAllFields() {
        WatchState original = new WatchState(
                true,
                true,
                true,
                false,
                "192.168.1.13",
                41107,
                true,
                1731523200000L,
                true,
                60,
                1850000L
        );
        byte[] encoded = WatchStatePayload.encode(original);
        WatchState decoded = WatchStatePayload.decode(encoded);
        assertEquals(original, decoded);
        assertTrue(decoded.hasEndpoint());
        assertTrue(decoded.autoDisableEnabled);
        assertEquals(60, decoded.autoDisableMinutes);
        assertEquals(1850000L, decoded.autoDisableRemainingMs);
        assertEquals("192.168.1.13:41107", decoded.getFormattedEndpoint());
        assertEquals("adb connect 192.168.1.13:41107", decoded.getConnectCommand());
    }

    @Test
    public void encodeDecode_sanitizesNewlinesInIp() {
        WatchState original = new WatchState(
                false,
                false,
                false,
                true,
                "10.0.0.5\nperm=1",
                -1,
                false,
                42L
        );
        WatchState decoded = WatchStatePayload.decode(WatchStatePayload.encode(original));
        assertEquals(new WatchState(false, false, false, true, "10.0.0.5perm=1", -1, false, 42L), decoded);
        assertFalse(decoded.hasEndpoint());
        assertNull(decoded.getFormattedEndpoint());
        assertNull(decoded.getConnectCommand());
    }

    @Test
    public void formatHostAddress_wrapsIpv6AndStripsZone() {
        assertEquals("[fe80::1]", WatchState.formatHostAddress("fe80::1%wlan0"));
        assertEquals("192.168.1.13", WatchState.formatHostAddress("192.168.1.13"));
    }

    @Test
    public void decode_returnsNullOnNullEmptyOrGarbage() {
        assertNull(WatchStatePayload.decode(null));
        assertNull(WatchStatePayload.decode(new byte[0]));
        assertNull(WatchStatePayload.decode("not-a-payload".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void encodeDecode_roundTripsWifiKeepAliveAndBatteryFlags() {
        WatchState original = new WatchState(
                true,
                true,
                true,
                false,
                "192.168.1.44",
                42001,
                false,
                1731523200123L,
                true,
                30,
                900000L,
                true,
                true,
                true
        );
        WatchState decoded = WatchStatePayload.decode(WatchStatePayload.encode(original));
        assertEquals(original, decoded);
        assertTrue(decoded.keepWifiAwakeEnabled);
        assertTrue(decoded.autoRecoverAdbEnabled);
        assertTrue(decoded.ignoringBatteryOptimizations);
        assertFalse(decoded.notificationPermissionGranted);
        assertFalse(decoded.wakeServiceBlocked);
    }

    @Test
    public void encodeDecode_roundTripsNotificationAndWakeBlockedFlags() {
        WatchState original = new WatchState(
                true,
                true,
                true,
                false,
                "192.168.1.44",
                42001,
                false,
                1731523200999L,
                true,
                30,
                900000L,
                true,
                true,
                false,
                true,
                true
        );
        WatchState decoded = WatchStatePayload.decode(WatchStatePayload.encode(original));
        assertEquals(original, decoded);
        assertFalse(decoded.ignoringBatteryOptimizations);
        assertTrue(decoded.notificationPermissionGranted);
        assertTrue(decoded.wakeServiceBlocked);
    }

    @Test
    public void decode_legacyPayloadDefaultsNewFlagsToFalse() {
        String legacyPayload = "perm=1\n"
                + "wifi=1\n"
                + "wireless=1\n"
                + "usb=0\n"
                + "ipv4=192.168.1.13\n"
                + "port=41107\n"
                + "reverted=0\n"
                + "ts=1731523200000\n"
                + "auto_off=1\n"
                + "auto_off_min=30\n"
                + "auto_off_rem=120000";
        WatchState decoded = WatchStatePayload.decode(legacyPayload.getBytes(StandardCharsets.UTF_8));
        assertEquals(
                new WatchState(
                        true,
                        true,
                        true,
                        false,
                        "192.168.1.13",
                        41107,
                        false,
                        1731523200000L,
                        true,
                        30,
                        120000L,
                        false,
                        false,
                        false
                ),
                decoded
        );
        assertFalse(decoded.keepWifiAwakeEnabled);
        assertFalse(decoded.autoRecoverAdbEnabled);
        assertFalse(decoded.ignoringBatteryOptimizations);
        assertFalse(decoded.notificationPermissionGranted);
        assertFalse(decoded.wakeServiceBlocked);
    }
}
