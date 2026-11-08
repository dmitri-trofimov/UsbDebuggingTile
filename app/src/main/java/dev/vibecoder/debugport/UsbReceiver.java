package dev.vibecoder.debugport;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class UsbReceiver extends BroadcastReceiver {

    private static final String TAG = "UsbReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Log.d(TAG, "Received system broadcast: " + action);

        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            // AlarmManager clears all alarms across a reboot; re-arm active timers from scratch
            AutoDisableManager.onBootCompleted(context);
            WirelessAutoDisableManager.onBootCompleted(context);
            return;
        }

        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            AutoDisableManager.updateAutoDisableState(context);
            WirelessAutoDisableManager.updateAutoDisableState(context, false);
            return;
        }

        Log.w(TAG, "Ignoring unrecognized broadcast action: " + action);
    }
}
