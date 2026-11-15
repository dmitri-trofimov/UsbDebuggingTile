package dev.vibecoder.debugport.wear;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Foreground service on Wear OS that keeps the DebugPort process alive while Watch Wireless
 * Debugging is active with Keep Wi-Fi Awake enabled, preventing ConnectivityManager from dropping
 * the TRANSPORT_WIFI request and WifiLock when the watch screen turns off.
 */
public class WatchWifiWakeService extends Service {

    private static final String TAG = "WatchWifiWakeService";
    public static final String CHANNEL_ID = "channel_watch_wifi_wake";
    public static final int NOTIFICATION_ID = 3001;
    private static final int REQ_CODE_OPEN_APP = 403;
    private static final int REQ_CODE_MANUAL_DISABLE = 402;

    private static volatile boolean isServiceRunning = false;
    private static volatile String lastPostedSubtitle = null;

    public static boolean isRunning() {
        return isServiceRunning;
    }

    public static boolean shouldKeepServiceRunning(Context context) {
        if (context == null || !WatchWifiWakeManager.isKeepWifiAwakeEnabled(context)) {
            return false;
        }
        if (WatchAdbHelper.isWirelessAdbEnabled(context) || WatchAdbCycleHelper.isRestarting()) {
            return true;
        }
        return WatchWifiWakeManager.isSessionActive(context) && WatchWifiWakeManager.isWaitingForWifiReconnect();
    }

    public static void syncServiceState(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        boolean shouldRun = shouldKeepServiceRunning(appContext);

        Intent intent = new Intent(appContext, WatchWifiWakeService.class);
        if (shouldRun) {
            WatchWifiWakeManager.acquire(appContext);
            if (!isServiceRunning) {
                try {
                    ContextCompat.startForegroundService(appContext, intent);
                } catch (Exception e) {
                    Log.w(TAG, "Unable to start WatchWifiWakeService in background; keeping in-process wake lock", e);
                }
            } else {
                updateNotificationIfRunning(appContext);
            }
        } else {
            WatchWifiWakeManager.release(appContext);
            isServiceRunning = false;
            try {
                appContext.stopService(intent);
            } catch (Exception e) {
                Log.w(TAG, "Unable to stop WatchWifiWakeService", e);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        Notification notification = buildNotification(this, resolveSubtitle(this));
        try {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            );
            isServiceRunning = true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to startForeground; aborting WatchWifiWakeService", e);
            isServiceRunning = false;
            stopSelf();
            return;
        }

        WatchWifiWakeManager.acquire(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isServiceRunning || !shouldKeepServiceRunning(this)) {
            isServiceRunning = false;
            WatchWifiWakeManager.release(this);
            stopSelf();
            return START_NOT_STICKY;
        }

        WatchWifiWakeManager.acquire(this);
        updateNotificationIfRunning(this);
        return START_STICKY;
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wear_notif_wifi_awake_title),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.wear_notif_wifi_awake_sub));
        channel.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    private static String resolveSubtitle(Context context) {
        return WatchWifiWakeManager.isAutoRecoverAdbEnabled(context)
                ? context.getString(R.string.wear_notif_wifi_awake_sub_recover)
                : context.getString(R.string.wear_notif_wifi_awake_sub);
    }

    private static Notification buildNotification(Context context, String subtitle) {
        Intent openIntent = new Intent(context, WearMainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                context,
                REQ_CODE_OPEN_APP,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent disableIntent = new Intent(context, WatchAutoDisableReceiver.class);
        disableIntent.setAction(WatchAutoDisableManager.ACTION_WATCH_MANUAL_DISABLE);
        disableIntent.setPackage(context.getPackageName());
        PendingIntent pendingDisable = PendingIntent.getBroadcast(
                context,
                REQ_CODE_MANUAL_DISABLE,
                disableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        lastPostedSubtitle = subtitle;

        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_wireless_adb)
                .setContentTitle(context.getString(R.string.wear_notif_wifi_awake_title))
                .setContentText(subtitle)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingOpen)
                .addAction(0, context.getString(R.string.wear_notif_action_turn_off), pendingDisable)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    public static void updateNotificationIfRunning(Context context) {
        if (!isServiceRunning || context == null) {
            return;
        }
        String subtitle = resolveSubtitle(context);
        if (subtitle.equals(lastPostedSubtitle)) {
            return;
        }
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID, buildNotification(context, subtitle));
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        isServiceRunning = false;
        lastPostedSubtitle = null;
        if (!shouldKeepServiceRunning(this)) {
            WatchWifiWakeManager.release(this);
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ID);
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
