package id.web.bimasoft.vocechat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;

@CapacitorPlugin(name = "CallRinging")
public class CallRingingPlugin extends Plugin {

    private static final String EVENT_CALL_ACTION = "callAction";
    private static final String EVENT_NOTIFICATION_TAP = "notificationTap";

    @Override
    public void load() {
        CallNotifications.ensureChannels(getContext());
    }

    private Context appContext() {
        return getContext().getApplicationContext();
    }

    private JSObject toJSObject(JSONObject source) {
        JSObject result = new JSObject();
        if (source == null) return result;
        java.util.Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, source.opt(key));
        }
        return result;
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        if (intent == null) return;
        Bundle extras = intent.getExtras();
        if (extras == null || extras.isEmpty()) return;

        if (extras.containsKey(CallNotifications.EXTRA_CALL_ACTION)) {
            Object actionValue = extras.get(CallNotifications.EXTRA_CALL_ACTION);
            String action = actionValue != null ? String.valueOf(actionValue) : "";
            if ("accept".equals(action) || "decline".equals(action)) {
                JSONObject call = CallNotifications.callInfoFromExtras(extras);
                CallState.savePendingAction(appContext(), action, call);
                notifyListeners(EVENT_CALL_ACTION, new JSObject(), true);
            }
            return;
        }

        boolean hasVocechat =
            extras.containsKey("vocechat_from_uid") ||
            extras.containsKey("vocechat_to_uid") ||
            extras.containsKey("vocechat_to_gid");
        if (!hasVocechat) return;

        JSObject data = bundleToJSObject(extras);
        CallState.saveInitialNotification(appContext(), data);
        if (!extras.containsKey("google.message_id")) {
            // When google.message_id is present, Capacitor's PushNotifications plugin
            // also handles the tap. Otherwise we emit the tap ourselves.
            notifyListeners(EVENT_NOTIFICATION_TAP, data, true);
        }
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        if (CallState.peekPendingAction(appContext()) != null) {
            notifyListeners(EVENT_CALL_ACTION, new JSObject(), true);
        }
    }

    private JSObject bundleToJSObject(Bundle bundle) {
        JSObject obj = new JSObject();
        if (bundle == null) return obj;
        for (String key : bundle.keySet()) {
            Object value = bundle.get(key);
            if (value == null) continue;
            if (value instanceof Bundle) {
                obj.put(key, bundleToJSObject((Bundle) value));
            } else if (
                value instanceof String ||
                value instanceof Number ||
                value instanceof Boolean
            ) {
                obj.put(key, value);
            } else {
                obj.put(key, String.valueOf(value));
            }
        }
        return obj;
    }

    @PluginMethod
    public void startRinging(PluginCall call) {
        try {
            String url = call.getString("url");
            if (url == null || url.isEmpty()) {
                call.reject("Missing call url");
                return;
            }
            JSONObject info = new JSONObject();
            info.put(CallNotifications.EXTRA_URL, url);
            info.put(
                CallNotifications.EXTRA_CALLER_NAME,
                call.getString("callerName", "Unknown caller")
            );
            Integer fromUid = call.getInt("fromUid");
            info.put(CallNotifications.EXTRA_FROM_UID, fromUid != null ? fromUid.longValue() : 0L);
            String context = call.getString("context", "dm");
            info.put(CallNotifications.EXTRA_CONTEXT, context != null ? context : "dm");
            Integer targetId = call.getInt("targetId");
            info.put(CallNotifications.EXTRA_TARGET_ID, targetId != null ? targetId.longValue() : 0L);
            Integer mid = call.getInt("mid");
            info.put(CallNotifications.EXTRA_MID, mid != null ? mid.longValue() : 0L);
            Long createdAt = call.getLong("createdAt");
            info.put(
                CallNotifications.EXTRA_CREATED_AT,
                createdAt != null ? createdAt : System.currentTimeMillis()
            );
            CallForegroundService.startRinging(appContext(), info);
            call.resolve();
        } catch (Exception e) {
            call.reject("Unable to start ringing: " + e.getMessage());
        }
    }

    @PluginMethod
    public void stopRinging(PluginCall call) {
        try {
            CallForegroundService.stopRinging(appContext());
            call.resolve();
        } catch (Exception e) {
            call.reject("Unable to stop ringing: " + e.getMessage());
        }
    }

    @PluginMethod
    public void startKeepAlive(PluginCall call) {
        try {
            CallForegroundService.startKeepAlive(appContext());
            call.resolve();
        } catch (Exception e) {
            call.reject("Unable to start keep alive: " + e.getMessage());
        }
    }

    @PluginMethod
    public void stopKeepAlive(PluginCall call) {
        try {
            CallForegroundService.stopKeepAlive(appContext());
            call.resolve();
        } catch (Exception e) {
            call.reject("Unable to stop keep alive: " + e.getMessage());
        }
    }

    @PluginMethod
    public void getActiveCall(PluginCall call) {
        JSONObject active = CallState.getActiveCall(appContext());
        if (active == null) {
            call.resolve();
            return;
        }
        JSObject result = toJSObject(active);
        result.put("active", true);
        call.resolve(result);
    }

    @PluginMethod
    public void getPendingAction(PluginCall call) {
        JSONObject pending = CallState.consumePendingAction(appContext());
        if (pending == null) {
            call.resolve();
            return;
        }
        call.resolve(toJSObject(pending));
    }

    @PluginMethod
    public void getInitialNotification(PluginCall call) {
        JSONObject data = CallState.consumeInitialNotification(appContext());
        if (data == null) {
            call.resolve();
            return;
        }
        call.resolve(toJSObject(data));
    }
}
