package id.web.bimasoft.vocechat;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Small SharedPreferences-backed store shared between the plugin, services and activities. */
final class CallState {

    private static final String PREFS = "vocechat_call_state";
    private static final String KEY_ACTIVE_CALL = "active_call";
    private static final String KEY_PENDING_ACTION = "pending_action";
    private static final String KEY_INITIAL_NOTIFICATION = "initial_notification";
    private static final String KEY_KEEP_ALIVE = "keep_alive_enabled";

    private CallState() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void saveActiveCall(Context context, JSONObject call) {
        if (call == null) return;
        prefs(context).edit().putString(KEY_ACTIVE_CALL, call.toString()).apply();
    }

    static JSONObject getActiveCall(Context context) {
        String raw = prefs(context).getString(KEY_ACTIVE_CALL, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    static void clearActiveCall(Context context) {
        prefs(context).edit().remove(KEY_ACTIVE_CALL).apply();
    }

    static void savePendingAction(Context context, String action, JSONObject callInfo) {
        try {
            JSONObject obj = callInfo != null ? new JSONObject(callInfo.toString()) : new JSONObject();
            obj.put("action", action);
            prefs(context).edit().putString(KEY_PENDING_ACTION, obj.toString()).apply();
        } catch (Exception e) {
            // ignore
        }
    }

    static JSONObject peekPendingAction(Context context) {
        String raw = prefs(context).getString(KEY_PENDING_ACTION, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    static JSONObject consumePendingAction(Context context) {
        JSONObject obj = peekPendingAction(context);
        if (obj != null) {
            prefs(context).edit().remove(KEY_PENDING_ACTION).apply();
        }
        return obj;
    }

    static void saveInitialNotification(Context context, JSONObject data) {
        if (data == null) return;
        prefs(context).edit().putString(KEY_INITIAL_NOTIFICATION, data.toString()).apply();
    }

    static JSONObject consumeInitialNotification(Context context) {
        String raw = prefs(context).getString(KEY_INITIAL_NOTIFICATION, null);
        if (raw == null || raw.isEmpty()) return null;
        prefs(context).edit().remove(KEY_INITIAL_NOTIFICATION).apply();
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    static boolean isKeepAliveEnabled(Context context) {
        return prefs(context).getBoolean(KEY_KEEP_ALIVE, false);
    }

    static void setKeepAliveEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply();
    }
}
