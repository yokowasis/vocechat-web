import { useEffect } from "react";
import { useNavigate, type NavigateFunction } from "react-router-dom";
import { App } from "@capacitor/app";
import { PushNotifications } from "@capacitor/push-notifications";
import { shallowEqual } from "react-redux";

import { isNative } from "@/app/config";
import store, { useAppSelector } from "@/app/store";
import {
  CALL_HISTORY_MAX_AGE_MS,
  CALL_INVITE_MAX_AGE_MS,
  checkIncomingCallFromHistory,
  dismissCall,
  parsePushTarget,
  parseVocespaceInviteUrl,
  restoreActiveCall,
  showIncomingCall,
  PushChatTarget,
} from "./call";
import { CallRinging, NotificationExtras } from "./native";

let consumingAction = false;

const getCallPath = (url: string, context?: string, targetId?: number) => {
  const params = new URLSearchParams({ url });
  if (context) params.set("context", context);
  if (targetId) params.set("targetId", `${targetId}`);
  return `/call?${params.toString()}`;
};

const consumePendingAction = async (navigate: NavigateFunction) => {
  if (!isNative() || consumingAction) return;
  consumingAction = true;
  try {
    const pending = await CallRinging.getPendingAction();
    if (!pending || !pending.action) return;
    const stateInvite = store.getState().incomingCall.invite;
    const url = pending.url || stateInvite?.url;
    dismissCall();
    if (pending.action === "accept" && url) {
      navigate(getCallPath(url, pending.context, pending.targetId));
    }
  } catch (err) {
    console.warn("consumePendingAction failed", err);
  } finally {
    consumingAction = false;
  }
};

const restoreNativeCallIfNeeded = async () => {
  if (!isNative()) return;
  try {
    const call = await CallRinging.getActiveCall();
    if (call && call.url && call.mid && !store.getState().incomingCall.active) {
      restoreActiveCall(call);
    }
  } catch (err) {
    console.warn("restoreActiveCall failed", err);
  }
};

/**
 * Bridges Android native push/call events into the web app.
 * Must be mounted inside the HashRouter.
 */
const IncomingCallBridge = () => {
  const navigate = useNavigate();
  const uid = useAppSelector((store) => store.authData.user?.uid ?? 0, shallowEqual);

  // Keep the WebView/SSE process alive while logged in so incoming calls can ring
  // even when the app is in the background.
  useEffect(() => {
    if (!isNative()) return;
    if (uid) {
      CallRinging.startKeepAlive().catch((err) =>
        console.warn("startKeepAlive failed", err)
      );
    } else {
      CallRinging.stopKeepAlive().catch((err) => console.warn("stopKeepAlive failed", err));
    }
  }, [uid]);

  useEffect(() => {
    if (!isNative()) return;
    let disposed = false;
    let lastTapKey = "";
    let lastTapAt = 0;

    const handleNotificationTap = async (extras?: NotificationExtras | null) => {
      if (disposed || !extras) return;
      const target: PushChatTarget = parsePushTarget(extras);
      const key = target.path || target.messageId || "";
      const now = Date.now();
      if (key && key === lastTapKey && now - lastTapAt < 2000) return;
      lastTapKey = key;
      lastTapAt = now;
      if (target.path) {
        navigate(target.path);
      }
      if (target.context && target.id) {
        await checkIncomingCallFromHistory({
          context: target.context,
          id: target.id,
          maxAge: CALL_HISTORY_MAX_AGE_MS,
        });
      }
    };

    const onVisibilityChange = () => {
      if (document.visibilityState !== "visible") return;
      consumePendingAction(navigate);
      restoreNativeCallIfNeeded();
    };
    document.addEventListener("visibilitychange", onVisibilityChange);

    const setup = async () => {
      const handles: Array<{ remove: () => Promise<void> }> = [];
      try {
        const pushReceived = await PushNotifications.addListener(
          "pushNotificationReceived",
          async (notification) => {
            if (disposed) return;
            const data = (notification.data || {}) as NotificationExtras;
            const callUrl = data.vocechat_call_url;
            if (typeof callUrl === "string" && callUrl.startsWith("https://")) {
              const createdAt = Number(data.vocechat_call_created_at) || Date.now();
              const fromUid = Number(data.vocechat_from_uid) || 0;
              const targetId = Number(data.vocechat_call_target_id) || fromUid;
              showIncomingCall(
                {
                  mid: createdAt,
                  url: callUrl,
                  fromUid,
                  context: data.vocechat_call_context === "channel" ? "channel" : "dm",
                  targetId,
                  createdAt,
                  callerName:
                    typeof data.vocechat_call_caller_name === "string"
                      ? data.vocechat_call_caller_name
                      : undefined,
                },
                // The custom Android FCM service already started native ringing.
                { startNative: false }
              );
              return;
            }
            const body = (notification.body || data.content || "") as string;
            if (!parseVocespaceInviteUrl(body)) return;
            const target = parsePushTarget(data);
            if (target.context && target.id) {
              await checkIncomingCallFromHistory({
                context: target.context,
                id: target.id,
                maxAge: CALL_INVITE_MAX_AGE_MS,
              });
            }
          }
        );
        handles.push(pushReceived);
        const pushAction = await PushNotifications.addListener(
          "pushNotificationActionPerformed",
          (action) => {
            const notification = action.notification;
            const data = {
              ...((notification.data || {}) as NotificationExtras),
              "google.message_id": notification.id || "",
            };
            handleNotificationTap(data);
          }
        );
        handles.push(pushAction);
        const tapHandle = await CallRinging.addListener("notificationTap", (extras) => {
          handleNotificationTap(extras);
        });
        handles.push(tapHandle);
        const actionHandle = await CallRinging.addListener("callAction", () => {
          consumePendingAction(navigate);
        });
        handles.push(actionHandle);
        const appStateHandle = await App.addListener("appStateChange", ({ isActive }) => {
          if (!isActive) return;
          consumePendingAction(navigate);
          restoreNativeCallIfNeeded();
        });
        handles.push(appStateHandle);
      } catch (err) {
        console.warn("Failed to register native push/call listeners", err);
      }

      if (disposed) {
        handles.forEach((h) => h.remove().catch(() => {}));
        return handles;
      }

      // Cold start / retained events
      CallRinging.getInitialNotification()
        .then((extras) => {
          if (extras && !disposed) handleNotificationTap(extras);
        })
        .catch((err) => console.warn("getInitialNotification failed", err));
      consumePendingAction(navigate);
      restoreNativeCallIfNeeded();
      return handles;
    };

    let handles: Array<{ remove: () => Promise<void> }> = [];
    setup().then((h) => {
      handles = h;
    });

    return () => {
      disposed = true;
      document.removeEventListener("visibilitychange", onVisibilityChange);
      handles.forEach((h) => h.remove().catch(() => {}));
    };
  }, [navigate]);

  return null;
};

export default IncomingCallBridge;
