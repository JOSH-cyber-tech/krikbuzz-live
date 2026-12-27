# Krikbuzz Live

A mobile-first, real-time cricket match centre. A simulator bowls a demo match forever; fans get every ball in order, predict overs, chat and ask questions about the match.

## Run it with Docker

Needs Docker with Compose.

```bash
cp .env.example .env
```

Fill in `POSTGRES_PASSWORD`, `JWT_SECRET` (`openssl rand -hex 32`), and `ADMIN_EMAIL` / `ADMIN_PASSWORD`. Then:

```bash
docker compose up -d --build
```

Open http://localhost:8088. The two backends are also reachable at `:8081` and `:8082`.

## Run it for development

Needs JDK 21+, Maven, Node 22+, and Postgres and Redis binaries (Homebrew paths are the default; override with `PG_BIN`, `REDIS_BIN`, `JAVA_HOME`).

```bash
./scripts/run-backend.sh
```

```bash
npm --prefix frontend install
```

```bash
npm --prefix frontend run dev
```

The frontend is at http://localhost:3000 and talks to the backend on `:8080`.

## Tests

```bash
./scripts/dev-services.sh
```

```bash
mvn -f backend/pom.xml verify
```

```bash
npm --prefix frontend test
```

GitHub Actions (`.github/workflows/ci.yml`) runs the backend and frontend checks on every push.

Against a running server:

```bash
BASE_URL=http://localhost:8088 ADMIN_EMAIL=you@example.com ADMIN_PASSWORD=yourpassword scripts/contract-test
```

```bash
BASE_URL=http://localhost:8088 SOCKETS=500 SECONDS=60 node scripts/load-test.mjs
```

## Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | local dev | Postgres (JDBC URL) |
| `REDIS_URL` | `redis://localhost:63799` | Locks, pub/sub, rate limits. Required |
| `JWT_SECRET` | random per start | 32+ characters; must match on all instances |
| `JWT_TTL_HOURS` | 72 | Token lifetime |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | none | Seeded admin |
| `LLM_PROVIDER` | `none` | `gemini`, `groq` or `none` |
| `LLM_MODEL` | `gemini-3.5-flash-lite` / `openai/gpt-oss-20b` | Model |
| `LLM_API_KEY`, `LLM_BASE_URL` | none | Key; optional API host |
| `LLM_COMMENTARY_PER_MINUTE` | 8 | Model calls commentary may use each minute |
| `CORS_ORIGINS` | `http://localhost:3000` | Browser origins allowed to call the API |
| `NEXT_PUBLIC_API_URL` | `http://localhost:8080` | Frontend build time; empty means same origin |
| `SIMULATOR_ENABLED`, `TICK_MS`, `SIM_SEED` | true, 2500, random | Simulator |
| `WS_QUEUE_SIZE` | 1024 | Messages a slow client may fall behind |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | none | Wicket alerts (`node scripts/vapid-keys.mjs`) |
| `WEB_PORT`, `POSTGRES_PASSWORD` | 8088, none | Compose only |

## Architecture

```mermaid
flowchart LR
  phone[Fans' phones] -->|HTTP + WebSocket| proxy[Caddy]
  proxy --> web[Next.js]
  proxy --> b1[Backend 1]
  proxy --> b2[Backend 2]
  b1 <-->|leader lease, write lock,\npub/sub, rate limit| redis[(Redis)]
  b2 <--> redis
  b1 --> pg[(Postgres: balls are the truth)]
  b2 --> pg
  b1 -.->|optional, with timeouts| llm[Gemini or Groq]
  b2 -.-> llm
```

A ball's path: the leader takes the match lock, inserts the ball and bumps `last_seq` in one transaction, then publishes it to Redis. Each instance forwards it to its own sockets. A reconnecting fan sends `since=<seq>` and is replayed from Postgres before joining the live stream.

## Demo script

1. Open the app on a phone-sized window without signing in: the demo match is live.
2. Turn the network off, wait, turn it on: "Reconnecting" shows, then every missed ball appears.
3. Create an account. Predict the next over; watch it lock, then score on the leaderboard.
4. Chat. Send six messages quickly (rate limit), then an abusive one (refused).
5. Ask "Who is the top scorer?" and "Who will win?".
6. Admin, to fast-forward an innings:
   ```bash
   TOKEN=$(curl -s localhost:8088/api/auth/login -H 'Content-Type: application/json' -d '{"email":"ADMIN_EMAIL","password":"ADMIN_PASSWORD"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')
   curl -s -X POST localhost:8088/api/matches/demo/simulate -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"balls":120}'
   ```
7. `docker compose kill backend1` (or `backend2`): the other takes over and no ball is lost.

## Deploy (Vercel frontend, always-on backend)

The backend holds sockets and runs the simulator, so it needs a host that never sleeps (a VM, Fly.io, Railway, Render paid tier).

1. Create managed Postgres and Redis near the backend. Redis must support Lua scripts and pub/sub.
2. Deploy `backend/` from its Dockerfile. Set `DATABASE_URL` (as `jdbc:postgresql://...`), `DATABASE_USER`, `DATABASE_PASSWORD`, `REDIS_URL` (`rediss://` for TLS), `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `LLM_*`, and `CORS_ORIGINS=https://your-app.vercel.app`. Health check: `/api/health`. The host must allow WebSocket upgrades.
3. In Vercel, import the repository with **Root Directory** `frontend`, keep "include files outside the root directory" on (for `assets/mascot`), and set `NEXT_PUBLIC_API_URL=https://your-backend-host`. Deploy.
4. Run `scripts/contract-test` with `BASE_URL` set to the backend URL.

These steps have not been run: no hosting accounts were available.

## Deploy on Render's free tier instead

`render.yaml` creates the backend, Postgres and Redis. In Render choose **New > Blueprint**, pick this repository, and fill in the values it asks for: `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `CORS_ORIGINS` (the Vercel address) and, optionally, the LLM and VAPID settings. Then deploy `frontend/` to Vercel as in step 3 above.

**Live:** site https://krikbuzz-live-gamma-one.vercel.app, API https://krikbuzz-backend-omrb.onrender.com

Measured on the live API on 2026-12-26 with 50 clients, 60 s a run, from one machine:

- No ball was missed or duplicated.
- p99 latency was 153 to 390 ms in four runs. The first run, minutes after a deploy, was 1140 ms.
- Replaying the whole history (274 balls) to 50 clients at once took up to 6.4 s.
- The free service sleeps after 15 minutes without traffic. The free database expires after 30 days.

Also run on the live deployment the same day:

- `scripts/contract-test`: 26 checks passed, covering signup, login, replay, predictions, chat abuse and rate limit, Ask and the fan 403. The admin simulate check was not run (no admin password given to the script).
- After a single visit, the scoreboard and full scorecard loaded with no network in headless Chrome.
- Not tested live: admin sign-in, the signed-in screens, push alerts, voice input.

With Gemini (`gemini-3.5-flash-lite`) switched on, same day:

- Ask answered two questions that keyword matching would refuse, and still refused "Who will win?".
- In 90 s, 14 of 36 commentary lines came from the model and the rest from templates (the per-minute budget).
- Moderation refused an insult the blocklist misses (422). Two earlier attempts let it through, at least one because Gemini returned 503; the server now retries once.
- 50 clients, three 60 s runs: no ball missed or duplicated; p99 1069 ms (first run after a deploy), 193 ms and 644 ms.

## Mascot artwork

See [assets/mascot/README.md](assets/mascot/README.md). Until the files exist the app shows its ball icon and no bee.
