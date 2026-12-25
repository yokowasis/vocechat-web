package id.web.bimasoft.vocechat;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(CallRingingPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
