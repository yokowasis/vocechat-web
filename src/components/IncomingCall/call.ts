import AudioJoin from "@/assets/join.wav";
import BASE_URL, { isNative, KEY_UID, tokenHeader } from "@/app/config";
import {
  dismissIncomingCall,
  IncomingCallInvite,
  receiveIncomingCall,
} from "@/app/slices/call";
import store from "@/app/store";
import { ChatContext } from "@/types/common";
import { ChatEvent } from "@/types/sse";
import { getLocalAuthData } from "@/utils";
import { CallRinging, NativeCallInfo, NotificationExtras } from "./native";

// Live SSE events should only ring for very recent invites.
export const CALL_INVITE_MAX_AGE_MS = 5 * 60 * 1000;
// When recovering from a notification tap / cold start, allow a slightly larger window.
export const CALL_HISTORY_MAX_AGE_MS = 10 * 60 * 1000;

const INVITE_RE = /Join\s+Vocespace\s+Meeting\s*:\s*(https?:\/\/[^\s]+)/i;

const handledMids = new Set<number>();
const markHandled = (mid: number) => {
  handledMids.add(mid);
  if (handledMids.size > 300) {
    const first = handledMids.values().next().value;
    if (typeof first === "number") handledMids.delete(first);
  }
};

export const parseVocespaceInviteUrl = (content?: string | null): string | null => {
  if (!content || typeof content !== "string") return null;
  const match = content.match(INVITE_RE);
  if (!match) return null;
  return match[1].replace(/[),.;]+$/, "");
};

const isFresh = (createdAt: number, maxAge: number) => {
  if (!createdAt || Number.isNaN(createdAt)) return false;
  const now = Date.now();
  // Server timestamps are milliseconds. Guard against future clock skew.
  return createdAt <= now + 60 * 1000 && now - createdAt <= maxAge;
};

const toNumber = (value: unknown): number | undefined => {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "") {
    const n = Number(value);
    if (Number.isFinite(n)) return n;
  }
  return undefined;
};

export const resolveCallerName = (fromUid: number, fallback?: string) => {
  try {
    const state = store.getState();
    const remark = (state.footprint as any)?.remarkMap?.[fromUid];
    const user = state.users?.byId?.[fromUid];
    return remark || user?.name || fallback || "Unknown caller";
  } catch {
    return fallback || "Unknown caller";
  }
};

export const buildInviteFromChatEvent = (
  data: ChatEvent,
  loginUid: number,
  maxAge = CALL_INVITE_MAX_AGE_MS
): IncomingCallInvite | null => {
  if (!data || data.from_uid === loginUid) return null;
  const detail = data.detail as any;
  if (!detail || detail.type === "reaction") return null;
  const url = parseVocespaceInviteUrl(detail.content);
  if (!url) return null;
  if (!isFresh(data.created_at, maxAge)) return null;
  const isChannel = !!data.target && "gid" in data.target;
  const context: ChatContext = isChannel ? "channel" : "dm";
  const targetId = isChannel
    ? (data.target as { gid: number }).gid
    : data.from_uid;
  return {
    mid: data.mid ?? detail.mid,
    url,
    fromUid: data.from_uid,
    context,
    targetId,
    createdAt: data.created_at,
  };
};

let webAudio: HTMLAudioElement | null = null;
const playWebRingtone = () => {
  try {
    if (!webAudio) {
      webAudio = new Audio(AudioJoin);
      webAudio.loop = true;
    }
    webAudio.currentTime = 0;
    webAudio.play().catch(() => {});
  } catch (err) {
    console.warn("Unable to play web ringtone", err);
  }
};

const stopWebRingtone = () => {
  try {
    if (webAudio) {
      webAudio.pause();
      webAudio.currentTime = 0;
    }
  } catch {}
};

export const showIncomingCall = (
  invite: IncomingCallInvite,
  options: { skipHandled?: boolean; startNative?: boolean } = {}
) => {
  const { skipHandled = false, startNative = true } = options;
  if (!skipHandled && handledMids.has(invite.mid)) return false;
  const existing = store.getState().incomingCall;
  if (
    existing.active &&
    (existing.invite?.mid === invite.mid || existing.invite?.url === invite.url)
  ) {
    return false;
  }
  if (!skipHandled) markHandled(invite.mid);
  const fullInvite: IncomingCallInvite = {
    ...invite,
    callerName: invite.callerName || resolveCallerName(invite.fromUid),
  };
  store.dispatch(receiveIncomingCall(fullInvite));
  if (isNative()) {
    if (startNative) {
      CallRinging.startRinging({
        url: fullInvite.url,
        callerName: fullInvite.callerName,
        fromUid: fullInvite.fromUid,
        context: fullInvite.context,
        targetId: fullInvite.targetId,
        mid: fullInvite.mid,
        createdAt: fullInvite.createdAt,
      }).catch((err) => console.warn("startRinging failed", err));
    }
  } else {
    playWebRingtone();
  }
  return true;
};

export const restoreActiveCall = (call: NativeCallInfo) => {
  if (!call || !call.url || !call.mid) return;
  const state = store.getState().incomingCall;
  if (state.active) return;
  markHandled(call.mid);
  store.dispatch(
    receiveIncomingCall({
      mid: call.mid,
      url: call.url,
      fromUid: call.fromUid ?? 0,
      context: call.context === "channel" ? "channel" : "dm",
      targetId: call.targetId ?? call.fromUid ?? 0,
      createdAt: call.createdAt ?? Date.now(),
      callerName: call.callerName || resolveCallerName(call.fromUid ?? 0),
    })
  );
};

export const stopIncomingCall = () => {
  stopWebRingtone();
  if (isNative()) {
    CallRinging.stopRinging().catch((err) => console.warn("stopRinging failed", err));
  }
};

export const dismissCall = () => {
  stopIncomingCall();
  store.dispatch(dismissIncomingCall());
};

type HistoryMessage = {
  mid?: number;
  from_uid?: number;
  created_at?: number;
  detail?: {
    mid?: number;
    type?: string;
    content?: string;
  };
};

export const checkIncomingCallFromHistory = async ({
  context,
  id,
  maxAge = CALL_HISTORY_MAX_AGE_MS,
}: {
  context: ChatContext;
  id: number;
  maxAge?: number;
}): Promise<IncomingCallInvite | null> => {
  if (!id) return null;
  const loginUid = store.getState().authData.user?.uid ?? toNumber(localStorage.getItem(KEY_UID)) ?? 0;
  if (!loginUid) return null;
  const { token } = getLocalAuthData();
  if (!token) return null;
  const endpoint =
    context === "channel"
      ? `${BASE_URL}/group/${id}/history?limit=30`
      : `${BASE_URL}/user/${id}/history?limit=30`;
  try {
    const resp = await fetch(endpoint, {
      headers: {
        [tokenHeader]: token,
      },
    });
    if (!resp.ok) {
      console.warn("history fallback failed", resp.status, endpoint);
      return null;
    }
    const messages = (await resp.json()) as HistoryMessage[];
    if (!Array.isArray(messages)) return null;
    let best: IncomingCallInvite | null = null;
    for (const msg of messages) {
      if (!msg || !msg.detail || msg.detail.type === "reaction") continue;
      if (msg.from_uid === loginUid) continue;
      const url = parseVocespaceInviteUrl(msg.detail.content);
      if (!url) continue;
      const createdAt = msg.created_at ?? 0;
      if (!isFresh(createdAt, maxAge)) continue;
      const fromUid = msg.from_uid ?? 0;
      const candidate: IncomingCallInvite = {
        mid: msg.mid ?? msg.detail.mid ?? 0,
        url,
        fromUid,
        context,
        targetId: context === "channel" ? id : fromUid,
        createdAt,
        callerName: resolveCallerName(fromUid),
      };
      if (
        !best ||
        candidate.createdAt > best.createdAt ||
        (candidate.createdAt === best.createdAt && candidate.mid > best.mid)
      ) {
        best = candidate;
      }
    }
    if (!best) return null;
    showIncomingCall(best);
    return best;
  } catch (err) {
    console.warn("history fallback error", err);
    return null;
  }
};

export type PushChatTarget = {
  fromUid?: number;
  toUid?: number;
  toGid?: number;
  messageId?: string;
  path?: string;
  context?: ChatContext;
  id?: number;
};

export const parsePushTarget = (data?: NotificationExtras | null): PushChatTarget => {
  if (!data) return {};
  const fromUid = toNumber(data.vocechat_from_uid);
  const toUid = toNumber(data.vocechat_to_uid);
  const toGid = toNumber(data.vocechat_to_gid);
  const messageId =
    (data["google.message_id"] as string | undefined) ||
    (data.google_message_id as string | undefined) ||
    (data.messageId as string | undefined);
  const loginUid = toNumber(localStorage.getItem(KEY_UID));
  if (toGid) {
    return {
      fromUid,
      toGid,
      messageId,
      path: `/chat/channel/${toGid}`,
      context: "channel",
      id: toGid,
    };
  }
  if (toUid) {
    const peer = fromUid && fromUid !== loginUid ? fromUid : toUid;
    return {
      fromUid,
      toUid,
      messageId,
      path: `/chat/dm/${peer}`,
      context: "dm",
      id: peer,
    };
  }
  return { fromUid, toUid, toGid, messageId };
};
