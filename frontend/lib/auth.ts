"use client";

import { useSyncExternalStore } from "react";
import type { User } from "./types";

export type Session = { token: string; user: User } | null;

const KEY = "krikbuzz.session";
const listeners = new Set<() => void>();
let cachedRaw: string | null = null;
let cached: Session = null;

function read(): Session {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(KEY);
  } catch {
    // Private mode: stay signed out.
  }
  if (raw !== cachedRaw) {
    cachedRaw = raw;
    try {
      cached = raw ? (JSON.parse(raw) as Session) : null;
    } catch {
      cached = null;
    }
  }
  return cached;
}

export function setSession(session: Session) {
  if (session) localStorage.setItem(KEY, JSON.stringify(session));
  else localStorage.removeItem(KEY);
  listeners.forEach((l) => l());
}

export function useSession(): Session {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      window.addEventListener("storage", listener);
      return () => {
        listeners.delete(listener);
        window.removeEventListener("storage", listener);
      };
    },
    read,
    () => null,
  );
}
