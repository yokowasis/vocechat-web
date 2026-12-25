package id.web.bimasoft.vocechat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import org.json.JSONObject;
import java.util.Map;

final class CallNotifications {

    static final String CHANNEL_KEEPALIVE = "vocechat_keepalive";
    static final String CHANNEL_CALL = "vocechat_incoming_call";
    static final String CHANNEL_MESSAGES = "vocechat_messages";

    static final int KEEPALIVE_NOTIFICATION_ID = 7101;
    static final int CALL_NOTIFICATION_ID = 7102;

    static final String EXTRA_URL = "url";
    static final String EXTRA_CALLER_NAME = "callerName";
    static final String EXTRA_FROM_UID = "fromUid";
    static final String EXTRA_CONTEXT = "context";
    static final String EXTRA_TARGET_ID = "targetId";
    static final String EXTRA_MID = "mid";
    static final String EXTRA_CREATED_AT = "createdAt";
    static final String EXTRA_CALL_ACTION = "call_action";

    static final int REQUEST_CONTENT = 7201;
    static final int REQUEST_ACCEPT = 7202;
    static final int REQUEST_DECLINE = 7203;

    private CallNotifications() {}

    static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        if (manager.getNotificationChannel(CHANNEL_KEEPALIVE) == null) {
            NotificationChannel keepAlive = new NotificationChannel(
                CHANNEL_KEEPALIVE,
                "Connection",
                NotificationManager.IMPORTANCE_LOW
            );
            keepAlive.setDescription("Keeps VoceChat connected for calls and messages");
            keepAlive.setShowBadge(false);
            keepAlive.setSound(null, null);
            keepAlive.enableVibration(false);
            manager.createNotificationChannel(keepAlive);
        }

        if (manager.getNotificationChannel(CHANNEL_CALL) == null) {
            NotificationChannel call = new NotificationChannel(
                CHANNEL_CALL,
                "Incoming calls",
                NotificationManager.IMPORTANCE_HIGH
            );
            call.setDescription("Incoming Vocespace calls");
            call.setShowBadge(true);
            // Ringtone and vibration are driven by CallForegroundService so they can loop.
            call.setSound(null, null);
            call.enableVibration(false);
            call.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(call);
        }

        if (manager.getNotificationChannel(CHANNEL_MESSAGES) == null) {
            NotificationChannel messages = new NotificationChannel(
                CHANNEL_MESSAGES,
                "Messages",
                NotificationManager.IMPORTANCE_HIGH
            );
            messages.setDescription("New VoceChat messages");
            AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
            messages.setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, attrs);
            messages.enableVibration(true);
            messages.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(messages);
        }
    }

    static Notification buildKeepAliveNotification(Context context) {
        ensureChannels(context);
        Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent contentIntent = null;
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            contentIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_call_notification)
            .setContentTitle("VoceChat")
            .setContentText("Connected for calls and messages")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        if (contentIntent != null) {
            builder.setContentIntent(contentIntent);
        }
        return builder.build();
    }

    static Notification buildCallNotification(Context context, JSONObject call) {
        ensureChannels(context);
        String url = getString(call, EXTRA_URL, "");
        String callerName = getString(call, EXTRA_CALLER_NAME, "Incoming call");
        if (callerName == null || callerName.trim().isEmpty()) {
            callerName = "Incoming call";
        }

        Intent contentIntent = new Intent(context, IncomingCallActivity.class);
        contentIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        putCallExtras(contentIntent, call);
        PendingIntent contentPending = PendingIntent.getActivity(
            context,
            REQUEST_CONTENT,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent acceptIntent = new Intent(context, IncomingCallActivity.class);
        acceptIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        putCallExtras(acceptIntent, call);
        acceptIntent.putExtra(EXTRA_CALL_ACTION, "accept");
        PendingIntent acceptPending = PendingIntent.getActivity(
            context,
            REQUEST_ACCEPT,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent declineIntent = new Intent(context, CallActionReceiver.class);
        declineIntent.setAction(CallActionReceiver.ACTION_DECLINE);
        putCallExtras(declineIntent, call);
        PendingIntent declinePending = PendingIntent.getBroadcast(
            context,
            REQUEST_DECLINE,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_call_notification)
            .setContentTitle(callerName)
            .setContentText("Incoming Vocespace call")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(contentPending)
            .setFullScreenIntent(contentPending, true)
            .addAction(0, "Decline", declinePending)
            .addAction(0, "Accept", acceptPending);
        if (url == null || url.isEmpty()) {
            builder.setContentText("Incoming call");
        }
        return builder.build();
    }

    static void putCallExtras(Intent intent, JSONObject call) {
        if (call == null) return;
        intent.putExtra(EXTRA_URL, getString(call, EXTRA_URL, ""));
        intent.putExtra(EXTRA_CALLER_NAME, getString(call, EXTRA_CALLER_NAME, ""));
        intent.putExtra(EXTRA_FROM_UID, getLong(call, EXTRA_FROM_UID, 0L));
        intent.putExtra(EXTRA_CONTEXT, getString(call, EXTRA_CONTEXT, "dm"));
        intent.putExtra(EXTRA_TARGET_ID, getLong(call, EXTRA_TARGET_ID, 0L));
        intent.putExtra(EXTRA_MID, getLong(call, EXTRA_MID, 0L));
        intent.putExtra(EXTRA_CREATED_AT, getLong(call, EXTRA_CREATED_AT, System.currentTimeMillis()));
    }

    static JSONObject callInfoFromIntent(Intent intent) {
        JSONObject call = new JSONObject();
        if (intent == null) return call;
        try {
            call.put(EXTRA_URL, intent.getStringExtra(EXTRA_URL) != null ? intent.getStringExtra(EXTRA_URL) : "");
            call.put(
                EXTRA_CALLER_NAME,
                intent.getStringExtra(EXTRA_CALLER_NAME) != null ? intent.getStringExtra(EXTRA_CALLER_NAME) : ""
            );
            call.put(EXTRA_FROM_UID, intent.getLongExtra(EXTRA_FROM_UID, 0L));
            call.put(
                EXTRA_CONTEXT,
                intent.getStringExtra(EXTRA_CONTEXT) != null ? intent.getStringExtra(EXTRA_CONTEXT) : "dm"
            );
            call.put(EXTRA_TARGET_ID, intent.getLongExtra(EXTRA_TARGET_ID, 0L));
            call.put(EXTRA_MID, intent.getLongExtra(EXTRA_MID, 0L));
            call.put(EXTRA_CREATED_AT, intent.getLongExtra(EXTRA_CREATED_AT, System.currentTimeMillis()));
        } catch (Exception e) {
            // ignore
        }
        return call;
    }

    static JSONObject callInfoFromExtras(android.os.Bundle extras) {
        JSONObject call = new JSONObject();
        if (extras == null) return call;
        try {
            Object url = extras.get(EXTRA_URL);
            call.put(EXTRA_URL, url != null ? String.valueOf(url) : "");
            Object callerName = extras.get(EXTRA_CALLER_NAME);
            call.put(EXTRA_CALLER_NAME, callerName != null ? String.valueOf(callerName) : "");
            call.put(EXTRA_FROM_UID, toLong(extras.get(EXTRA_FROM_UID)));
            Object context = extras.get(EXTRA_CONTEXT);
            call.put(EXTRA_CONTEXT, context != null ? String.valueOf(context) : "dm");
            call.put(EXTRA_TARGET_ID, toLong(extras.get(EXTRA_TARGET_ID)));
            call.put(EXTRA_MID, toLong(extras.get(EXTRA_MID)));
            long createdAt = toLong(extras.get(EXTRA_CREATED_AT));
            call.put(EXTRA_CREATED_AT, createdAt > 0 ? createdAt : System.currentTimeMillis());
        } catch (Exception e) {
            // ignore
        }
        return call;
    }

    static JSONObject callInfoFromFcmData(Map<String, String> data) {
        JSONObject call = new JSONObject();
        if (data == null) return call;
        try {
            String url = data.get("vocechat_call_url");
            if (url != null) call.put(EXTRA_URL, url);
            String callerName = data.get("vocechat_call_caller_name");
            call.put(EXTRA_CALLER_NAME, callerName != null ? callerName : "Unknown caller");
            call.put(EXTRA_FROM_UID, toLong(data.get("vocechat_from_uid")));
            String context = data.get("vocechat_call_context");
            call.put(EXTRA_CONTEXT, context != null ? context : "dm");
            call.put(EXTRA_TARGET_ID, toLong(data.get("vocechat_call_target_id")));
            long createdAt = toLong(data.get("vocechat_call_created_at"));
            if (createdAt <= 0L) createdAt = System.currentTimeMillis();
            // The server does not allocate the chat mid until after sending FCM.
            // Use the invite timestamp as a stable local ID, then dedupe against
            // the later SSE/history copy by Vocespace URL in the web layer.
            call.put(EXTRA_MID, createdAt);
            call.put(EXTRA_CREATED_AT, createdAt);
        } catch (Exception ignored) {
            // Return the partial call payload; the caller validates the URL.
        }
        return call;
    }

    static String getString(JSONObject obj, String key, String def) {
        if (obj == null || obj.isNull(key)) return def;
        Object value = obj.opt(key);
        if (value == null || value == JSONObject.NULL) return def;
        return String.valueOf(value);
    }

    static long getLong(JSONObject obj, String key, long def) {
        if (obj == null || obj.isNull(key)) return def;
        Object value = obj.opt(key);
        if (value instanceof Number) return ((Number) value).longValue();
        if (value instanceof String) {
            try {
                return Long.parseLong((String) value);
            } catch (Exception e) {
                return def;
            }
        }
        return def;
    }

    static long toLong(Object value) {
        if (value instanceof Number) return ((Number) value).longValue();
        if (value instanceof String) {
            try {
                double d = Double.parseDouble((String) value);
                return (long) d;
            } catch (Exception e) {
                return 0L;
            }
        }
        return 0L;
    }

    static void cancelCallNotification(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(CALL_NOTIFICATION_ID);
        }
    }
}
