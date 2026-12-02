package dev.vibecoder.debugport.wear;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

import dev.vibecoder.debugport.shared.WatchBridgeContract;

/**
 * Background Wearable Data Layer receiver on the watch that responds to
 * status requests, permission prompts, and Wireless Debugging toggle commands from the paired phone.
 */
public class WatchDataLayerListenerService extends WearableListenerService {

    private static final String TAG = "WatchDataListenerSvc";
    private static final long ENABLE_VERIFY_DELAY_MS = 700L;
    private static final long STATUS_STALE_REPROBE_MS = 60_000L;

    public static final String CHANNEL_ID_SETUP = "channel_watch_setup_prompts";
    public static final int NOTIFICATION_ID_SETUP = 3002;
    private static final int REQ_CODE_SETUP_PROMPT = 404;

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static Runnable pendingVerifyRunnable;

    @Override
    public void onMessageReceived(@NonNull MessageEvent messageEvent) {
        String path = messageEvent.getPath();
        String sourceNodeId = messageEvent.getSourceNodeId();

        if (WatchBridgeContract.PATH_REQUEST_STATUS.equals(path)) {
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            if (WatchAdbHelper.isWirelessAdbEnabled(this)
                    && WatchAdbHelper.isWifiConnected(this)
                    && !WatchAdbCycleHelper.isRestarting()
                    && !WatchWifiWakeManager.isPendingWifiEnable()) {
                long ageMs = SystemClock.elapsedRealtime() - WatchEndpointResolver.getLastResolvedAtElapsedMs();
                if (WatchEndpointResolver.getCachedPort() <= 0 || ageMs >= STATUS_STALE_REPROBE_MS) {
                    WatchWifiWakeManager.probeAndRecoverIfNeeded(getApplicationContext(), sourceNodeId);
                }
            }
            return;
        }

        if (WatchBridgeContract.PATH_TOGGLE_WIRELESS_ADB.equals(path)) {
            boolean currentlyActive = WatchAdbHelper.isWirelessAdbEnabled(this)
                    || WatchAdbCycleHelper.isRestarting()
                    || WatchWifiWakeManager.isPendingWifiEnable();
            applyWirelessAdbState(!currentlyActive, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_WIRELESS_ADB.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            boolean targetState = "1".equals(payload) || "true".equalsIgnoreCase(payload);
            applyWirelessAdbState(targetState, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_AUTO_DISABLE.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            applyAutoDisableConfig(payload, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_SET_WIFI_KEEP_ALIVE.equals(path)) {
            byte[] data = messageEvent.getData();
            String payload = data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
            applyWifiKeepAliveConfig(payload, sourceNodeId);
            return;
        }

        if (WatchBridgeContract.PATH_RESTART_WIRELESS_ADB.equals(path)) {
            WatchWifiWakeManager.resetProbeRecoveryCounter();
            if (!WatchAdbCycleHelper.restartWirelessAdb(this, sourceNodeId, null)) {
                WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            }
            return;
        }

        if (WatchBridgeContract.PATH_REQUEST_PERMISSIONS.equals(path)) {
            handleRequestPermissions(sourceNodeId);
        }
    }

    private void handleRequestPermissions(String sourceNodeId) {
        Intent intent = new Intent(this, WearMainActivity.class);
        intent.putExtra(WearMainActivity.EXTRA_REQUEST_MISSING_PERMS, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        postSetupPromptNotification(intent);

        try {
            startActivity(intent);
        } catch (Exception e) {
            Log.i(TAG, "Background activity launch blocked; setup notification posted instead", e);
        }

        WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
    }

    private void postSetupPromptNotification(Intent openIntent) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;

            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID_SETUP,
                    getString(R.string.wear_notif_setup_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription(getString(R.string.wear_notif_setup_body));
            nm.createNotificationChannel(channel);

            PendingIntent pendingOpen = PendingIntent.getActivity(
                    this,
                    REQ_CODE_SETUP_PROMPT,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID_SETUP)
                    .setSmallIcon(R.drawable.ic_qs_wireless_adb)
                    .setContentTitle(getString(R.string.wear_notif_setup_title))
                    .setContentText(getString(R.string.wear_notif_setup_body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setContentIntent(pendingOpen)
                    .setAutoCancel(true);

            nm.notify(NOTIFICATION_ID_SETUP, builder.build());
        } catch (Exception e) {
            Log.w(TAG, "Unable to post setup prompt notification", e);
        }
    }

    private void applyWifiKeepAliveConfig(String payload, String sourceNodeId) {
        String[] parts = payload.split(",", 2);
        boolean keepWifiAwake = parts.length > 0
                ? ("1".equals(parts[0].trim()) || "true".equalsIgnoreCase(parts[0].trim()))
                : WatchBridgeContract.DEFAULT_KEEP_WIFI_AWAKE;
        boolean autoRecoverAdb = parts.length > 1
                ? ("1".equals(parts[1].trim()) || "true".equalsIgnoreCase(parts[1].trim()))
                : WatchWifiWakeManager.isAutoRecoverAdbEnabled(this);
        WatchWifiWakeManager.setConfig(this, keepWifiAwake, autoRecoverAdb);
        WatchWifiWakeService.syncServiceState(this);
        WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
    }

    private void applyAutoDisableConfig(String payload, String sourceNodeId) {
        String[] parts = payload.split(",", 2);
        boolean enabled = parts.length > 0 && ("1".equals(parts[0].trim()) || "true".equalsIgnoreCase(parts[0].trim()));
        int minutes = WatchAutoDisableManager.getTimeoutMinutes(this);
        if (parts.length > 1) {
            try {
                int parsed = Integer.parseInt(parts[1].trim());
                if (parsed > 0) {
                    minutes = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        WatchAutoDisableManager.setConfig(this, enabled, minutes);
        WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
    }

    private void applyWirelessAdbState(boolean targetState, String sourceNodeId) {
        if (!WatchAdbHelper.hasSecureSettingsPermission(this)) {
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        }

        cancelPendingVerify();
        WatchAdbCycleHelper.cancelRestart();
        WatchWifiWakeManager.cancelPendingWifiEnable();

        if (!targetState) {
            WatchEndpointResolver.stopActiveProbe();
            WatchEndpointResolver.clearCache();
            WatchWifiWakeManager.onExplicitDisable(this);
            WatchWifiWakeService.syncServiceState(this);
            WatchAutoDisableManager.cancelTimeout(this);
        } else if (!WatchAdbHelper.isWifiConnected(this) && WatchWifiWakeManager.isKeepWifiAwakeEnabled(this)) {
            WatchWifiWakeManager.beginPendingWifiEnable(getApplicationContext(), sourceNodeId, null);
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        }

        try {
            WatchAdbHelper.setWirelessAdbEnabled(this, targetState);
        } catch (SecurityException e) {
            Log.w(TAG, "WRITE_SECURE_SETTINGS missing while handling remote toggle", e);
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        } catch (Exception e) {
            Log.e(TAG, "Failed to update adb_wifi_enabled", e);
            WatchStateSyncHelper.syncStateToPhone(this, false, sourceNodeId);
            return;
        }

        boolean immediateReverted = WatchAdbHelper.didEnableRevert(
                targetState,
                WatchAdbHelper.isWirelessAdbEnabled(this)
        );
        final Context appContext = getApplicationContext();
        if (targetState && !immediateReverted) {
            WatchWifiWakeManager.resetProbeRecoveryCounter();
            WatchWifiWakeManager.onWirelessAdbIntendedOn(appContext);
            WatchWifiWakeService.syncServiceState(appContext);
            WatchAutoDisableManager.updateAutoDisableState(appContext, true);
        }
        WatchStateSyncHelper.syncStateToPhone(this, immediateReverted, sourceNodeId);

        if (targetState && !immediateReverted) {
            if (WatchAdbHelper.isWifiConnected(appContext)
                    || !WatchWifiWakeManager.isKeepWifiAwakeEnabled(appContext)) {
                WatchWifiWakeManager.probeAndRecoverIfNeeded(appContext, sourceNodeId);
            }
            synchronized (WatchDataLayerListenerService.class) {
                pendingVerifyRunnable = () -> {
                    boolean reverted = WatchAdbHelper.didEnableRevert(
                            true,
                            WatchAdbHelper.isWirelessAdbEnabled(appContext)
                    );
                    if (reverted) {
                        WatchEndpointResolver.stopActiveProbe();
                        WatchEndpointResolver.clearCache();
                        WatchWifiWakeManager.onExplicitDisable(appContext);
                        WatchWifiWakeService.syncServiceState(appContext);
                        WatchAutoDisableManager.cancelTimeout(appContext);
                        WatchStateSyncHelper.syncStateToPhone(appContext, true, sourceNodeId);
                    }
                };
                mainHandler.postDelayed(pendingVerifyRunnable, ENABLE_VERIFY_DELAY_MS);
            }
        }
    }

    private static synchronized void cancelPendingVerify() {
        if (pendingVerifyRunnable != null) {
            mainHandler.removeCallbacks(pendingVerifyRunnable);
            pendingVerifyRunnable = null;
        }
    }
}
