import { Plugin, registerPlugin } from "@capacitor/core";

export type StartRingingOptions = {
  url: string;
  callerName?: string;
  fromUid?: number;
  context?: "dm" | "channel";
  targetId?: number;
  mid?: number;
  createdAt?: number;
};

export type NativeCallInfo = {
  url?: string;
  callerName?: string;
  fromUid?: number;
  context?: "dm" | "channel";
  targetId?: number;
  mid?: number;
  createdAt?: number;
  active?: boolean;
};

export type PendingCallAction = NativeCallInfo & {
  action?: "accept" | "decline";
};

export type NotificationExtras = Record<string, string | number | boolean | null | undefined>;

export interface CallRingingPlugin extends Plugin {
  startRinging(options: StartRingingOptions): Promise<void>;
  stopRinging(): Promise<void>;
  startKeepAlive(): Promise<void>;
  stopKeepAlive(): Promise<void>;
  getActiveCall(): Promise<NativeCallInfo | null>;
  getPendingAction(): Promise<PendingCallAction | null>;
  getInitialNotification(): Promise<NotificationExtras | null>;
  addListener(
    eventName: "callAction",
    listenerFunc: (data: PendingCallAction) => void
  ): Promise<import("@capacitor/core").PluginListenerHandle>;
  addListener(
    eventName: "notificationTap",
    listenerFunc: (data: NotificationExtras) => void
  ): Promise<import("@capacitor/core").PluginListenerHandle>;
}

export const CallRinging = registerPlugin<CallRingingPlugin>("CallRinging");
