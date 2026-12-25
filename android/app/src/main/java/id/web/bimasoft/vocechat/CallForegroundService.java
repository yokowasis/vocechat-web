package id.web.bimasoft.vocechat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;

/**
 * Single foreground service that keeps the WebView connection alive and handles the
 * ringing state (ringtone, vibration, full-screen notification).
 */
public class CallForegroundService extends Service {

    static final String ACTION_START_KEEPALIVE = "id.web.bimasoft.vocechat.START_KEEPALIVE";
    static final String ACTION_STOP_KEEPALIVE = "id.web.bimasoft.vocechat.STOP_KEEPALIVE";
    static final String ACTION_START_RINGING = "id.web.bimasoft.vocechat.START_RINGING";
    static final String ACTION_STOP_RINGING = "id.web.bimasoft.vocechat.STOP_RINGING";

    private static final long RING_TIMEOUT_MS = 120000L;

    private boolean ringing = false;
    private boolean keepAlive = false;
    private boolean isForeground = false;
    private MediaPlayer ringtonePlayer;
    private Vibrator vibrator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStopRinging = () -> {
        if (ringing) {
            stopRingingInternal();
        }
    };

    private NotificationManager notificationManager() {
        return (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CallNotifications.ensureChannels(this);
        keepAlive = CallState.isKeepAliveEnabled(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        // startForegroundService() requires startForeground() even for a quick stop action.
        if (!isForeground) {
            startForegroundCompat(
                CallNotifications.KEEPALIVE_NOTIFICATION_ID,
                CallNotifications.buildKeepAliveNotification(this),
                false
            );
            isForeground = true;
        }

        if (action == null) {
            if (keepAlive) {
                startForegroundCompat(
                    CallNotifications.KEEPALIVE_NOTIFICATION_ID,
                    CallNotifications.buildKeepAliveNotification(this),
                    false
                );
                return START_STICKY;
            }
            stopSelf();
            return START_NOT_STICKY;
        }

        switch (action) {
            case ACTION_START_KEEPALIVE:
                keepAlive = true;
                CallState.setKeepAliveEnabled(this, true);
                if (!ringing) {
                    startForegroundCompat(
                        CallNotifications.KEEPALIVE_NOTIFICATION_ID,
                        CallNotifications.buildKeepAliveNotification(this),
                        false
                    );
                }
                return START_STICKY;
            case ACTION_STOP_KEEPALIVE:
                keepAlive = false;
                CallState.setKeepAliveEnabled(this, false);
                if (!ringing) {
                    finishService();
                }
                return START_NOT_STICKY;
            case ACTION_START_RINGING: {
                JSONObject call = CallNotifications.callInfoFromIntent(intent);
                String url = CallNotifications.getString(call, CallNotifications.EXTRA_URL, "");
                if (url == null || url.isEmpty()) {
                    if (!keepAlive) {
                        finishService();
                    }
                    return START_NOT_STICKY;
                }
                CallState.saveActiveCall(this, call);
                ensureChannels();
                startRingingSoundAndVibration();
                ringing = true;
                startForegroundCompat(
                    CallNotifications.CALL_NOTIFICATION_ID,
                    CallNotifications.buildCallNotification(this, call),
                    true
                );
                NotificationManager manager = notificationManager();
                if (manager != null) {
                    manager.cancel(CallNotifications.KEEPALIVE_NOTIFICATION_ID);
                }
                handler.removeCallbacks(autoStopRinging);
                handler.postDelayed(autoStopRinging, RING_TIMEOUT_MS);
                return START_STICKY;
            }
            case ACTION_STOP_RINGING:
                stopRingingInternal();
                return keepAlive ? START_STICKY : START_NOT_STICKY;
            default:
                if (!keepAlive && !ringing) {
                    finishService();
                }
                return START_STICKY;
        }
    }

    private void ensureChannels() {
        CallNotifications.ensureChannels(this);
    }

    private void startForegroundCompat(int id, Notification notification, boolean call) {
        int type = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            type = call
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
        }
        ServiceCompat.startForeground(this, id, notification, type);
        isForeground = true;
    }

    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        isForeground = false;
    }

    private void finishService() {
        stopForegroundCompat();
        NotificationManager manager = notificationManager();
        if (manager != null) {
            manager.cancel(CallNotifications.KEEPALIVE_NOTIFICATION_ID);
            manager.cancel(CallNotifications.CALL_NOTIFICATION_ID);
        }
        stopSelf();
    }

    private void stopRingingInternal() {
        handler.removeCallbacks(autoStopRinging);
        stopRingingSoundAndVibration();
        ringing = false;
        CallState.clearActiveCall(this);
        NotificationManager manager = notificationManager();
        if (manager != null) {
            manager.cancel(CallNotifications.CALL_NOTIFICATION_ID);
        }
        if (keepAlive) {
            startForegroundCompat(
                CallNotifications.KEEPALIVE_NOTIFICATION_ID,
                CallNotifications.buildKeepAliveNotification(this),
                false
            );
        } else {
            finishService();
        }
    }

    private void startRingingSoundAndVibration() {
        stopRingingSoundAndVibration();
        try {
            ringtonePlayer = new MediaPlayer();
            ringtonePlayer.setAudioAttributes(
                new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            );
            ringtonePlayer.setDataSource(this, Settings.System.DEFAULT_RINGTONE_URI);
            ringtonePlayer.setLooping(true);
            ringtonePlayer.prepare();
            ringtonePlayer.start();
        } catch (Exception e) {
            releaseRingtonePlayer();
        }

        try {
            vibrator = getVibrator();
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = new long[] { 0L, 1000L, 1000L };
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
                } else {
                    vibrator.vibrate(pattern, 0);
                }
            }
        } catch (Exception e) {
            vibrator = null;
        }
    }

    private Vibrator getVibrator() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return manager != null ? manager.getDefaultVibrator() : null;
        }
        return (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
    }

    private void releaseRingtonePlayer() {
        if (ringtonePlayer != null) {
            try {
                if (ringtonePlayer.isPlaying()) {
                    ringtonePlayer.stop();
                }
            } catch (Exception e) {
                // ignore
            }
            try {
                ringtonePlayer.release();
            } catch (Exception e) {
                // ignore
            }
            ringtonePlayer = null;
        }
    }

    private void stopRingingSoundAndVibration() {
        releaseRingtonePlayer();
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Exception e) {
                // ignore
            }
            vibrator = null;
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(autoStopRinging);
        stopRingingSoundAndVibration();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---- Static helpers used by the plugin/activity/receiver ----

    static void startService(Context context, Intent intent) {
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (Exception e) {
            try {
                context.startService(intent);
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    static void startKeepAlive(Context context) {
        CallState.setKeepAliveEnabled(context, true);
        Intent intent = new Intent(context, CallForegroundService.class);
        intent.setAction(ACTION_START_KEEPALIVE);
        startService(context, intent);
    }

    static void stopKeepAlive(Context context) {
        CallState.setKeepAliveEnabled(context, false);
        Intent intent = new Intent(context, CallForegroundService.class);
        intent.setAction(ACTION_STOP_KEEPALIVE);
        startService(context, intent);
    }

    static void startRinging(Context context, JSONObject call) {
        Intent intent = new Intent(context, CallForegroundService.class);
        intent.setAction(ACTION_START_RINGING);
        CallNotifications.putCallExtras(intent, call);
        startService(context, intent);
    }

    static void stopRinging(Context context) {
        Intent intent = new Intent(context, CallForegroundService.class);
        intent.setAction(ACTION_STOP_RINGING);
        startService(context, intent);
    }
}
