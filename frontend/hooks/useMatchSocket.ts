"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import { api, socketUrl } from "@/lib/api";
import { INITIAL, MatchStream, type SocketLike } from "@/lib/matchStream";
import type { Ball, Scoreboard } from "@/lib/types";

/** Owns the match connection for a screen. */
export function useMatchSocket(matchId: string) {
  const [stream] = useState(
    () =>
      new MatchStream({
        loadScoreboard: () => api<Scoreboard>(`/api/matches/${matchId}`),
        loadBalls: async (since) => (await api<{ balls: Ball[] }>(`/api/matches/${matchId}/balls?since=${since}`)).balls,
        openSocket: (since) => new WebSocket(socketUrl(matchId, since)) as unknown as SocketLike,
      }),
  );
  const state = useSyncExternalStore(stream.subscribe, stream.getSnapshot, () => INITIAL);

  useEffect(() => {
    void stream.start();
    const visible = () => document.visibilityState === "visible" && stream.resync();
    const online = () => stream.resync();
    const offline = () => stream.offline();
    document.addEventListener("visibilitychange", visible);
    window.addEventListener("online", online);
    window.addEventListener("offline", offline);
    return () => {
      document.removeEventListener("visibilitychange", visible);
      window.removeEventListener("online", online);
      window.removeEventListener("offline", offline);
      stream.stop();
    };
  }, [stream]);

  return { ...state, retry: () => void stream.start(), addChat: stream.addChat.bind(stream) };
}
