package id.web.bimasoft.vocechat;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Lock-screen capable incoming call screen. */
public class IncomingCallActivity extends Activity {

    private TextView callerView;
    private TextView subView;
    private JSONObject currentCall;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        makeFullscreenOverLockScreen();
        handleIntent(getIntent(), true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent, false);
    }

    private void makeFullscreenOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            );
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void handleIntent(Intent intent, boolean initial) {
        if (intent == null) {
            finish();
            return;
        }
        String action = intent.getStringExtra(CallNotifications.EXTRA_CALL_ACTION);
        if ("accept".equals(action)) {
            handleAccept();
            return;
        }
        if ("decline".equals(action)) {
            handleDecline();
            return;
        }
        currentCall = CallNotifications.callInfoFromIntent(intent);
        String url = CallNotifications.getString(currentCall, CallNotifications.EXTRA_URL, "");
        if (url == null || url.isEmpty()) {
            JSONObject active = CallState.getActiveCall(this);
            if (active != null && !CallNotifications.getString(active, CallNotifications.EXTRA_URL, "").isEmpty()) {
                currentCall = active;
            } else {
                finish();
                return;
            }
        }
        if (initial) {
            setContentView(buildContentView());
        } else {
            bindCallInfo();
        }
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            getResources().getDisplayMetrics()
        );
    }

    private View buildContentView() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(9, 12, 16));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(28), dp(48), dp(28), dp(40));

        View avatar = new View(this);
        GradientDrawable avatarBg = new GradientDrawable();
        avatarBg.setShape(GradientDrawable.OVAL);
        avatarBg.setColor(Color.rgb(16, 185, 129));
        avatar.setBackground(avatarBg);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(dp(96), dp(96));
        avatarLp.bottomMargin = dp(24);
        column.addView(avatar, avatarLp);

        TextView label = new TextView(this);
        label.setText("INCOMING VOCESPACE CALL");
        label.setTextColor(Color.rgb(52, 211, 153));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setLetterSpacing(0.15f);
        column.addView(label);

        callerView = new TextView(this);
        callerView.setTextColor(Color.WHITE);
        callerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        callerView.setTypeface(Typeface.DEFAULT_BOLD);
        callerView.setGravity(Gravity.CENTER);
        callerView.setMaxLines(2);
        LinearLayout.LayoutParams callerLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        callerLp.topMargin = dp(10);
        column.addView(callerView, callerLp);

        subView = new TextView(this);
        subView.setTextColor(Color.rgb(163, 163, 163));
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(8);
        column.addView(subView, subLp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        buttonsLp.topMargin = dp(44);

        Button decline = createButton("Decline", Color.rgb(239, 68, 68));
        decline.setOnClickListener(v -> handleDecline());
        LinearLayout.LayoutParams declineLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        declineLp.rightMargin = dp(8);
        buttons.addView(decline, declineLp);

        Button accept = createButton("Accept", Color.rgb(16, 185, 129));
        accept.setOnClickListener(v -> handleAccept());
        LinearLayout.LayoutParams acceptLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        acceptLp.leftMargin = dp(8);
        buttons.addView(accept, acceptLp);
        column.addView(buttons, buttonsLp);

        root.addView(
            column,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        bindCallInfo();
        return root;
    }

    private Button createButton(String text, int color) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(28));
        bg.setColor(color);
        button.setBackground(bg);
        return button;
    }

    private void bindCallInfo() {
        if (currentCall == null) return;
        String callerName = CallNotifications.getString(currentCall, CallNotifications.EXTRA_CALLER_NAME, "");
        if (callerName == null || callerName.trim().isEmpty()) {
            callerName = "Unknown caller";
        }
        String url = CallNotifications.getString(currentCall, CallNotifications.EXTRA_URL, "");
        String host = "";
        try {
            host = Uri.parse(url).getHost();
        } catch (Exception ignored) {
            // ignore
        }
        String context = CallNotifications.getString(currentCall, CallNotifications.EXTRA_CONTEXT, "dm");
        String contextLabel = "channel".equals(context) ? "Channel call" : "Direct call";
        if (callerView != null) {
            callerView.setText(callerName);
        }
        if (subView != null) {
            subView.setText(host != null && !host.isEmpty() ? contextLabel + " · Vocespace" : contextLabel);
        }
        // Update stored call info in case the notification gets re-posted.
        CallState.saveActiveCall(this, currentCall);
    }

    private void handleAccept() {
        JSONObject call = currentCall != null ? currentCall : CallNotifications.callInfoFromIntent(getIntent());
        String url = CallNotifications.getString(call, CallNotifications.EXTRA_URL, "");
        if (url == null || url.isEmpty()) {
            JSONObject active = CallState.getActiveCall(this);
            if (active != null) {
                call = active;
                url = CallNotifications.getString(call, CallNotifications.EXTRA_URL, "");
            }
        }
        if (url == null || url.isEmpty()) {
            finish();
            return;
        }
        CallState.savePendingAction(this, "accept", call);
        CallNotifications.cancelCallNotification(this);
        CallForegroundService.stopRinging(this);

        Intent main = new Intent(this, MainActivity.class);
        main.setAction(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        main.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_SINGLE_TOP |
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        );
        CallNotifications.putCallExtras(main, call);
        main.putExtra(CallNotifications.EXTRA_CALL_ACTION, "accept");
        startActivity(main);
        finish();
    }

    private void handleDecline() {
        JSONObject call = currentCall != null ? currentCall : CallNotifications.callInfoFromIntent(getIntent());
        if (CallNotifications.getString(call, CallNotifications.EXTRA_URL, "").isEmpty()) {
            JSONObject active = CallState.getActiveCall(this);
            if (active != null) {
                call = active;
            }
        }
        CallState.savePendingAction(this, "decline", call);
        CallNotifications.cancelCallNotification(this);
        CallState.clearActiveCall(this);
        CallForegroundService.stopRinging(this);
        finish();
    }

    @Override
    public void onBackPressed() {
        handleDecline();
    }
}
