package dev.vibecoder.debugport.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restores Watch Wireless Debugging keep-alive locks, auto-disable alarms, and phone state sync
 * after watch reboot or app update (MY_PACKAGE_REPLACED).
 */
public class WatchBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }

        Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;

        WatchAdbHelper.ensureAdbAuthTimeoutDisabled(appContext);

        boolean wirelessOn = WatchAdbHelper.isWirelessAdbEnabled(appContext);
        if (wirelessOn) {
            WatchWifiWakeManager.onWirelessAdbIntendedOn(appContext);
        } else {
            WatchWifiWakeManager.onExplicitDisable(appContext);
        }

        WatchAutoDisableManager.updateAutoDisableState(appContext, false);
        WatchWifiWakeService.syncServiceState(appContext);
        WatchStateSyncHelper.syncStateToPhone(appContext, false, null);

        if (wirelessOn && WatchAdbHelper.isWifiConnected(appContext)) {
            WatchWifiWakeManager.probeAndRecoverIfNeeded(appContext, null);
        }
    }
}
