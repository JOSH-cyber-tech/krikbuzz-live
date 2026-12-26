"use client";

import { useState } from "react";
import { useResource } from "@/hooks/useResource";
import { api } from "@/lib/api";
import { useSession } from "@/lib/auth";

/** Opt-in only: permission is asked when the fan presses the button, never before. */
export function WicketAlerts({ matchId }: { matchId: string }) {
  const session = useSession();
  const setup = useResource(async () => {
    if (!("serviceWorker" in navigator) || !("PushManager" in window)) return null;
    const { publicKey } = await api<{ publicKey: string }>("/api/push/key");
    // Waits for the worker: on a first visit it is still being registered when this runs.
    const registration = await navigator.serviceWorker.ready;
    if (!publicKey) return null;
    return { publicKey, registration, subscribed: !!(await registration.pushManager.getSubscription()) };
  }, "push");
  const [error, setError] = useState<string | null>(null);

  if (!session || !setup.data) return null;
  const { publicKey, registration, subscribed } = setup.data;

  async function toggle() {
    setError(null);
    try {
      const path = `/api/matches/${matchId}/push`;
      const current = await registration.pushManager.getSubscription();
      if (current) {
        await api(path, { token: session!.token, method: "DELETE", body: { endpoint: current.endpoint } });
        await current.unsubscribe();
      } else {
        const next = await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: publicKey });
        await api(path, { token: session!.token, body: { endpoint: next.endpoint } });
      }
      setup.reload();
    } catch (e) {
      setError((e as Error).message);
    }
  }

  return (
    <span className="ml-auto mr-2">
      <button type="button" className="btn !px-2 !py-1 text-xs" aria-pressed={subscribed} onClick={toggle}>
        {subscribed ? "Alerts on" : "Wicket alerts"}
      </button>
      <span role="alert" className="sr-only">
        {error}
      </span>
    </span>
  );
}
