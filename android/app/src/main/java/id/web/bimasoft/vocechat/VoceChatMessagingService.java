package id.web.bimasoft.vocechat;

import com.capacitorjs.plugins.pushnotifications.PushNotificationsPlugin;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Receives data-only call pushes and hands ordinary events to Capacitor. */
public class VoceChatMessagingService extends FirebaseMessagingService {

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);
        String callUrl = remoteMessage.getData().get("vocechat_call_url");
        if (callUrl != null && callUrl.startsWith("https://")) {
            CallState.saveActiveCall(
                getApplicationContext(),
                CallNotifications.callInfoFromFcmData(remoteMessage.getData())
            );
            CallForegroundService.startRinging(
                getApplicationContext(),
                CallNotifications.callInfoFromFcmData(remoteMessage.getData())
            );
        }

        // When the WebView is already alive this delivers the same payload to JS.
        // If it is cold, Capacitor retains the message until the plugin loads.
        PushNotificationsPlugin.sendRemoteMessage(remoteMessage);
    }

    @Override
    public void onNewToken(String token) {
        super.onNewToken(token);
        PushNotificationsPlugin.onNewToken(token);
    }
}
