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
}
