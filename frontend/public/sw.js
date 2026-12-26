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

// Where a response is kept, or null if it is not kept. Balls share one key whatever `since` was:
// the latest page is what matters offline.
function cacheKey(href) {
  const url = new URL(href);
  if (/^\/api\/matches(\/[\w-]+(\/(balls|scorecard))?)?$/.test(url.pathname)) return url.origin + url.pathname;
  return url.origin === self.location.origin && !url.pathname.startsWith("/api/") ? href : null;
}

async function keep(key, response) {
  if (response.ok) await (await caches.open(CACHE)).put(key, response.clone());
}

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET" || request.headers.has("Authorization")) return;
  const key = cacheKey(request.url);
  if (!key) return;
  event.respondWith(
    fetch(request)
      .then((response) => {
        event.waitUntil(keep(key, response.clone()));
        return response;
      })
      .catch(async () => (await caches.match(key)) ?? Response.error()),
  );
});

// A first visit loads the page before this worker controls it, and the full scorecard is only
// requested when opened. The page asks for both to be saved once the worker is ready.
async function warm(loaded) {
  const save = async (href) => {
    const key = cacheKey(href);
    if (!key) return null;
    const response = await fetch(href);
    await keep(key, response);
    return response;
  };
  const match = `${api}/api/matches/demo`;
  const board = async () => {
    const snapshot = await save(match);
    if (!snapshot.ok) return;
    const { lastSeq } = await snapshot.json();
    await save(`${match}/balls?since=${Math.max(0, lastSeq - 100)}`);
  };
  const shell = loaded.filter((href) => new URL(href).origin === self.location.origin);
  await Promise.allSettled([board(), save(`${match}/scorecard`), ...shell.map(save)]);
}

self.addEventListener("message", (event) => {
  if (event.data?.type === "warm") event.waitUntil(warm(event.data.loaded));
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
