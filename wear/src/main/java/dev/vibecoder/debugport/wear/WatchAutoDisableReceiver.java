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
        String action = intent.getAction();
        if (WatchAutoDisableManager.ACTION_WATCH_AUTO_DISABLE.equals(action)
                || WatchAutoDisableManager.ACTION_WATCH_MANUAL_DISABLE.equals(action)) {
            WatchAutoDisableManager.executeAutoDisable(context);
        }
    }
}
