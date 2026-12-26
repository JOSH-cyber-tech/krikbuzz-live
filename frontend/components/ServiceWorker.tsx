"use client";

import { useEffect } from "react";
import { API_URL } from "@/lib/api";

/** Registers the offline scorecard worker in production builds. */
export function ServiceWorker() {
  useEffect(() => {
    if (process.env.NODE_ENV !== "production" || !("serviceWorker" in navigator)) return;
    navigator.serviceWorker.register(`/sw.js?api=${encodeURIComponent(API_URL)}`).catch(() => {});
    navigator.serviceWorker.ready.then((registration) => {
      const loaded = [location.href, ...performance.getEntriesByType("resource").map((e) => e.name)];
      registration.active?.postMessage({ type: "warm", loaded });
    });
  }, []);
  return null;
}
