package dev.vibecoder.debugport.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives the scheduled Watch Session Auto-Lock alarm and turns off Watch Wireless Debugging.
 */
public class WatchAutoDisableReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (WatchAutoDisableManager.ACTION_WATCH_AUTO_DISABLE.equals(intent.getAction())) {
            WatchAutoDisableManager.executeAutoDisable(context);
        }
    }
}
