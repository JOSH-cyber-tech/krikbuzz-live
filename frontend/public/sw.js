// Offline scorecard: the app shell and the last scoreboard stay readable without a network.
// Always network first, so nothing stale is shown while online. Writes are never cached.
const CACHE = "krikbuzz-v1";
const api = new URL(self.location.href).searchParams.get("api") || self.location.origin;

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET" || request.headers.has("Authorization")) return;
  const url = new URL(request.url);
  const scorecard = /^\/api\/matches(\/[\w-]+(\/(balls|scorecard))?)?$/.test(url.pathname);
  const shell = url.origin === self.location.origin && !url.pathname.startsWith("/api/");
  if (!scorecard && !shell) return;
  // Balls are cached under one key whatever `since` was: the latest page is what matters offline.
  const key = scorecard ? url.origin + url.pathname : request.url;
  event.respondWith(
    fetch(request)
      .then((response) => {
        if (response.ok) {
          const copy = response.clone();
          event.waitUntil(caches.open(CACHE).then((cache) => cache.put(key, copy)));
        }
        return response;
      })
      .catch(async () => (await caches.match(key)) ?? Response.error()),
  );
});

self.addEventListener("push", (event) => {
  event.waitUntil(
    (async () => {
      let body = "A wicket has fallen.";
      try {
        const board = await (await fetch(`${api}/api/matches/demo`)).json();
        const out = [...board.lastBalls].reverse().find((b) => b.wicket);
        if (out) body = `${out.wicket.playerOut} is out. ${out.score.runs}/${out.score.wickets} (${out.score.overs}).`;
      } catch {
        // Show the plain message.
      }
      await self.registration.showNotification("Wicket!", { body, tag: "wicket", icon: "/icon.svg" });
    })(),
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  event.waitUntil(self.clients.openWindow("/"));
});
