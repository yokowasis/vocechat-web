package id.web.bimasoft.vocechat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.json.JSONObject;

/** Handles notification action buttons that do not need an activity (Decline). */
public class CallActionReceiver extends BroadcastReceiver {

    static final String ACTION_DECLINE = "id.web.bimasoft.vocechat.CALL_DECLINE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        if (ACTION_DECLINE.equals(intent.getAction())) {
            JSONObject call = CallNotifications.callInfoFromIntent(intent);
            JSONObject active = CallState.getActiveCall(context);
            if ((CallNotifications.getString(call, CallNotifications.EXTRA_URL, "")).isEmpty() && active != null) {
                call = active;
            }
            CallState.savePendingAction(context, "decline", call);
            CallNotifications.cancelCallNotification(context);
            CallState.clearActiveCall(context);
            CallForegroundService.stopRinging(context);
        }
    }
}
