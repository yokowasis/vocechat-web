import { CapacitorHttp } from "@capacitor/core";
import { Room, RoomEvent, Track, type RemoteTrack, type LocalTrack } from "livekit-client";
import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import { useGetVocespaceConfigQuery } from "@/app/services/server";
import { useAppSelector } from "@/app/store";
import { isNative } from "@/app/config";

type VideoTrackEntry = {
  key: string;
  name: string;
  track: LocalTrack | RemoteTrack;
  local: boolean;
};

const normalizeConfiguredHost = (value?: string) => {
  if (!value) return "";
  const withoutScheme = value.trim().replace(/^https?:\/\//i, "").replace(/\/+$/, "");
  const webPort = withoutScheme.replace(":7880", ":3008").split("/")[0];
  try {
    return new URL(`https://${webPort}`).host.toLowerCase();
  } catch {
    return "";
  }
};

const CallVideo = ({ track, name, local }: Omit<VideoTrackEntry, "key">) => {
  const container = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = track.attach();
    element.autoplay = true;
    if (element instanceof HTMLVideoElement) {
      element.playsInline = true;
      element.muted = local;
      element.className = "h-full w-full object-cover";
    }
    container.current?.appendChild(element);
    element.play().catch(() => {});
    return () => {
      track.detach(element);
      element.remove();
    };
  }, [track, local]);

  return (
    <div className="relative min-h-0 overflow-hidden rounded-2xl bg-neutral-800">
      <div ref={container} className="absolute inset-0 flex items-center justify-center" />
      <span className="absolute bottom-3 left-3 rounded bg-black/50 px-2 py-1 text-sm text-white">
        {name}{local ? " (you)" : ""}
      </span>
    </div>
  );
};

const VocespaceCallPage = () => {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const user = useAppSelector((state) => state.authData.user);
  const urlParam = params.get("url") || "";
  const context = params.get("context") === "channel" ? "channel" : "dm";
  const targetId = Number(params.get("targetId")) || 0;
  const { data: vocespaceConfig } = useGetVocespaceConfigQuery();
  const configuredHosts = useMemo(() => {
    const hosts = new Set(["vocespace.com", "space.voce.chat"]);
    const configured = normalizeConfiguredHost(vocespaceConfig?.url);
    if (configured) hosts.add(configured);
    vocespaceConfig?.additional_domains?.forEach((healthy, domain) => {
      const host = normalizeConfiguredHost(domain);
      if (healthy && host) hosts.add(host);
    });
    return hosts;
  }, [vocespaceConfig]);

  const [room, setRoom] = useState<Room | null>(null);
  const [tracks, setTracks] = useState<VideoTrackEntry[]>([]);
  const [connecting, setConnecting] = useState(true);
  const [error, setError] = useState("");
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const roomRef = useRef<Room | null>(null);
  const audioElements = useRef<Map<RemoteTrack, HTMLMediaElement>>(new Map());

  useEffect(() => {
    if (!isNative()) {
      setError("Vocespace in-app calls are currently available in the Android app.");
      setConnecting(false);
      return;
    }
    let cancelled = false;
    let activeRoom: Room | null = null;

    const connect = async () => {
      try {
        const callUrl = new URL(urlParam);
        if (callUrl.protocol !== "https:" || !configuredHosts.has(callUrl.host.toLowerCase())) {
          throw new Error("This call link is not on the configured Vocespace server.");
        }
        const roomName = decodeURIComponent(
          callUrl.pathname.split("/").filter(Boolean).pop() || ""
        );
        if (!roomName || !user?.uid) {
          throw new Error("Call room or signed-in user is missing.");
        }

        const participantName = user.name || `VoceChat ${user.uid}`;
        const detailsResponse = await CapacitorHttp.get({
          url: new URL("/api/connection-details", callUrl.origin).toString(),
          params: {
            spaceName: roomName,
            participantName,
            identity: `vocechat-${user.uid}`,
          },
          responseType: "json",
          connectTimeout: 15000,
          readTimeout: 15000,
        });
        if (detailsResponse.status < 200 || detailsResponse.status >= 300) {
          throw new Error("Vocespace could not authorize this call.");
        }
        const details = detailsResponse.data as {
          serverUrl?: string;
          participantToken?: string;
        };
        if (!details.serverUrl || !details.participantToken) {
          throw new Error("Vocespace returned incomplete room credentials.");
        }

        const liveRoom = new Room({ adaptiveStream: true, dynacast: true });
        activeRoom = liveRoom;
        roomRef.current = liveRoom;
        const upsertVideo = (track: LocalTrack | RemoteTrack, name: string, local: boolean) => {
          if (track.kind !== Track.Kind.Video) return;
          const key = track.sid || `${local ? "local" : name}-video`;
          setTracks((current) => {
            const filtered = current.filter((item) => item.key !== key);
            return [...filtered, { key, name, track, local }];
          });
        };
        const removeTrack = (track: LocalTrack | RemoteTrack) => {
          setTracks((current) => current.filter((item) => item.track !== track));
          const remoteTrack = track as RemoteTrack;
          const audio = audioElements.current.get(remoteTrack);
          if (audio) {
            track.detach(audio);
            audio.remove();
            audioElements.current.delete(remoteTrack);
          }
        };
        const onTrackSubscribed = (track: RemoteTrack, _publication: unknown, participant: any) => {
          if (track.kind === Track.Kind.Video) {
            upsertVideo(track, participant.name || participant.identity, false);
          } else if (track.kind === Track.Kind.Audio) {
            const element = track.attach();
            element.autoplay = true;
            element.style.display = "none";
            document.body.appendChild(element);
            element.play().catch(() => {});
            audioElements.current.set(track, element);
          }
        };
        const onTrackUnsubscribed = (track: RemoteTrack) => removeTrack(track);
        const onLocalTrackPublished = (publication: any) => {
          if (publication.track && publication.kind === Track.Kind.Video) {
            upsertVideo(publication.track, participantName, true);
          }
        };
        const onParticipantDisconnected = (participant: any) => {
          setTracks((current) => current.filter((entry) => entry.name !== (participant.name || participant.identity)));
        };
        liveRoom.on(RoomEvent.TrackSubscribed, onTrackSubscribed);
        liveRoom.on(RoomEvent.TrackUnsubscribed, onTrackUnsubscribed);
        liveRoom.on(RoomEvent.LocalTrackPublished, onLocalTrackPublished);
        liveRoom.on(RoomEvent.ParticipantDisconnected, onParticipantDisconnected);

        await liveRoom.connect(details.serverUrl, details.participantToken);
        if (cancelled) {
          await liveRoom.disconnect();
          return;
        }
        setRoom(liveRoom);
        await liveRoom.localParticipant.setMicrophoneEnabled(true);
        await liveRoom.localParticipant.setCameraEnabled(true);
        liveRoom.remoteParticipants.forEach((participant) => {
          participant.trackPublications.forEach((publication) => {
            if (publication.track) {
              onTrackSubscribed(publication.track as RemoteTrack, publication, participant);
            }
          });
        });
      } catch (err) {
        console.error("Vocespace call connection failed", err);
        setError(err instanceof Error ? err.message : "Unable to connect to the call.");
      } finally {
        if (!cancelled) setConnecting(false);
      }
    };

    connect();
    return () => {
      cancelled = true;
      if (activeRoom) {
        activeRoom.removeAllListeners();
        activeRoom.disconnect();
      }
      roomRef.current = null;
      audioElements.current.forEach((element) => element.remove());
      audioElements.current.clear();
    };
  }, [configuredHosts, urlParam, user?.uid, user?.name]);

  const returnToChat = () => {
    if (roomRef.current) {
      roomRef.current.disconnect();
      roomRef.current = null;
    }
    const path = targetId
      ? context === "channel"
        ? `/chat/channel/${targetId}`
        : `/chat/dm/${targetId}`
      : "/chat";
    navigate(path, { replace: true });
  };

  const toggleMicrophone = async () => {
    if (!room) return;
    const next = !muted;
    await room.localParticipant.setMicrophoneEnabled(!next);
    setMuted(next);
  };

  const toggleCamera = async () => {
    if (!room) return;
    const next = !cameraOff;
    await room.localParticipant.setCameraEnabled(!next);
    setCameraOff(next);
  };

  return (
    <div className="fixed inset-0 z-[10000] flex flex-col bg-neutral-950 text-white">
      <header className="flex items-center justify-between px-4 py-3">
        <div className="min-w-0">
          <p className="text-xs uppercase tracking-wider text-emerald-400">Vocespace call</p>
          <p className="truncate text-sm text-neutral-300">
            {connecting ? "Connecting…" : error ? "Call unavailable" : "Connected"}
          </p>
        </div>
        <button type="button" onClick={returnToChat} className="rounded-full bg-white/10 px-4 py-2 text-sm">
          Leave
        </button>
      </header>

      {error ? (
        <div className="flex flex-1 flex-col items-center justify-center gap-4 px-8 text-center">
          <p className="text-red-300">{error}</p>
          <button type="button" onClick={returnToChat} className="rounded-xl bg-red-600 px-6 py-3 font-semibold">
            Return to chat
          </button>
        </div>
      ) : (
        <>
          <main className="grid min-h-0 flex-1 grid-cols-1 gap-3 overflow-auto p-3 sm:grid-cols-2">
            {tracks.map((entry) => (
              <CallVideo
                key={entry.key}
                track={entry.track}
                name={entry.name}
                local={entry.local}
              />
            ))}
            {!tracks.length && (
              <div className="flex min-h-64 items-center justify-center rounded-2xl bg-neutral-900 text-neutral-400">
                {connecting ? "Joining the room…" : "Waiting for the other participant…"}
              </div>
            )}
          </main>
          <footer className="flex items-center justify-center gap-5 px-4 pb-8 pt-4">
            <button
              type="button"
              onClick={() => void toggleMicrophone()}
              disabled={!room}
              className={`rounded-full px-5 py-4 font-semibold ${muted ? "bg-red-600" : "bg-neutral-700"}`}
              aria-label={muted ? "Unmute microphone" : "Mute microphone"}
            >
              {muted ? "Unmute" : "Mute"}
            </button>
            <button
              type="button"
              onClick={returnToChat}
              className="rounded-full bg-red-600 px-7 py-4 font-semibold"
              aria-label="End call"
            >
              End call
            </button>
            <button
              type="button"
              onClick={() => void toggleCamera()}
              disabled={!room}
              className={`rounded-full px-5 py-4 font-semibold ${cameraOff ? "bg-red-600" : "bg-neutral-700"}`}
              aria-label={cameraOff ? "Turn camera on" : "Turn camera off"}
            >
              {cameraOff ? "Camera on" : "Camera off"}
            </button>
          </footer>
        </>
      )}
    </div>
  );
};

export default VocespaceCallPage;
