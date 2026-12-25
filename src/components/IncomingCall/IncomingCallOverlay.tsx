import { useEffect, useState } from "react";
import { shallowEqual } from "react-redux";
import { useNavigate } from "react-router-dom";

import { isNative } from "@/app/config";
import { useAppSelector } from "@/app/store";
import { dismissCall, stopIncomingCall } from "./call";

const MAX_RING_MS = 90 * 1000;

const IncomingCallOverlay = () => {
  const navigate = useNavigate();
  const active = useAppSelector((store) => store.incomingCall.active, shallowEqual);
  const invite = useAppSelector((store) => store.incomingCall.invite, shallowEqual);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!active || !invite) {
      setBusy(false);
      return;
    }
    const remaining = Math.max(3000, MAX_RING_MS - (Date.now() - invite.createdAt));
    const timer = setTimeout(() => {
      dismissCall();
    }, Math.min(MAX_RING_MS, remaining));
    return () => clearTimeout(timer);
  }, [active, invite?.mid]);

  if (!active || !invite) return null;

  const caller = invite.callerName || "Unknown caller";
  const initial = caller.trim().charAt(0).toUpperCase() || "?";
  const contextLabel = invite.context === "channel" ? "Channel call" : "Direct call";

  const handleAccept = async () => {
    if (busy) return;
    setBusy(true);
    const url = invite.url;
    stopIncomingCall();
    try {
      if (isNative()) {
        const params = new URLSearchParams({
          url,
          context: invite.context,
          targetId: `${invite.targetId}`,
        });
        navigate(`/call?${params.toString()}`);
      } else {
        window.open(url, "_blank", "noopener,noreferrer");
      }
    } catch (err) {
      console.warn("Unable to open call url", err);
      window.open(url, "_blank", "noopener,noreferrer");
    } finally {
      dismissCall();
    }
  };

  const handleDecline = () => {
    if (busy) return;
    setBusy(true);
    dismissCall();
  };

  return (
    <div className="fixed inset-0 z-[9999] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-sm overflow-hidden rounded-3xl bg-neutral-900 text-white shadow-2xl ring-1 ring-white/10">
        <div className="flex flex-col items-center px-6 pb-6 pt-8">
          <div className="relative mb-5 flex h-24 w-24 items-center justify-center">
            <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-400 opacity-20" />
            <span className="absolute inline-flex h-20 w-20 rounded-full bg-emerald-500/20" />
            <span className="relative flex h-16 w-16 items-center justify-center rounded-full bg-emerald-500 text-2xl font-bold text-white">
              {initial}
            </span>
          </div>
          <p className="mb-1 text-xs font-medium uppercase tracking-widest text-emerald-400">
            Incoming Vocespace call
          </p>
          <h2 className="max-w-full truncate text-2xl font-semibold">{caller}</h2>
          <p className="mt-1 text-sm text-neutral-400">{contextLabel}</p>
        </div>
        <div className="grid grid-cols-2 gap-3 border-t border-white/10 p-4">
          <button
            type="button"
            onClick={handleDecline}
            disabled={busy}
            className="flex items-center justify-center gap-2 rounded-2xl bg-red-500 px-4 py-3 font-semibold text-white transition hover:bg-red-600 active:scale-[0.98] disabled:opacity-60"
          >
            <svg viewBox="0 0 24 24" className="h-5 w-5 fill-current" aria-hidden="true">
              <path d="M21.71 15.29a1 1 0 0 0-1.42 0l-2.59 2.59a1 1 0 0 1-1.06.22 13.44 13.44 0 0 1-4.09-2.66 13.44 13.44 0 0 1-2.66-4.09 1 1 0 0 1 .22-1.06l2.59-2.59a1 1 0 0 0 0-1.42L9.41 2a1 1 0 0 0-1.41 0L5.59 4.41A3 3 0 0 0 4.7 6.7a19.36 19.36 0 0 0 4.4 8.2 19.36 19.36 0 0 0 8.2 4.4 3 3 0 0 0 2.29-.89L22 16.71a1 1 0 0 0-.29-1.42Z" />
            </svg>
            Decline
          </button>
          <button
            type="button"
            onClick={handleAccept}
            disabled={busy}
            className="flex items-center justify-center gap-2 rounded-2xl bg-emerald-500 px-4 py-3 font-semibold text-white transition hover:bg-emerald-600 active:scale-[0.98] disabled:opacity-60"
          >
            <svg viewBox="0 0 24 24" className="h-5 w-5 fill-current" aria-hidden="true">
              <path d="M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2a1 1 0 0 1 1.01-.24 11.36 11.36 0 0 0 3.58.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1 11.36 11.36 0 0 0 .57 3.58 1 1 0 0 1-.25 1.01Z" />
            </svg>
            Accept
          </button>
        </div>
      </div>
    </div>
  );
};

export default IncomingCallOverlay;
