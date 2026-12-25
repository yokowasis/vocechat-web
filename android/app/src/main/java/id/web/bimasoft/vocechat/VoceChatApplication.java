package id.web.bimasoft.vocechat;

import android.app.Application;

public class VoceChatApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        CallNotifications.ensureChannels(this);
    }
}
