# Decisions

Choices made where the spec was silent or had to be interpreted.

## Delivery and ordering
- One write path (`MatchService.bowl`) for the tick and admin simulate. Three guards: an in-process lock, a Redis lease, and `SELECT ... FOR UPDATE` on the match row, so an expired lease cannot create two balls with one seq.
- A ball is published to Redis while the write lock is still held, so publish order equals seq order.
- The socket queue is also the replay buffer: a session is registered before its replay starts.
- If a socket sees a seq jump (a lost pub/sub message), the server backfills from Postgres. The browser does the same by reconnecting.
- A `since` larger than the match's last seq is clamped, so a client that outlived a database reset still gets balls.
- Extra WebSocket event types: `scoreboard` (batters, bowler, target, open over) after every ball, `commentary`, `chat`, `over_result`, `innings_summary`. None has a `seq` field. `scoreboard` carries `lastSeq`.
- Ball messages add `nonStriker`, `ts` (server time, used to measure latency) and, in the balls API, `commentary`.
- The latest innings summary is kept in Redis for an hour and sent on connect.
- `GET balls?since=` returns everything after `since`, as the contract says. There is no page limit, so `since=0` on a long-running demo is a large response.

## Cricket rules
- Six bowlers per side, so the four-over and no-consecutive-over limits can always be met.
- Wickets on a no-ball or free hit can only be run-outs. Wides carry no wicket in the simulator.
- A free hit lasts until the next legal delivery.
- On a catch the new batter takes the end of the dismissed one.
- `ballInOver` is the number the next legal ball would have, so a wide repeats it.
- `wicket` is `null` or `{"type","playerOut"}`; `type` is bowled, caught, lbw, stumped or runout.
- `extraType` is `null`, `wide`, `noball`, `bye` or `legbye`.

## Predictions
- No over is open while the 20th over is being bowled; over 1 of the next innings opens when the innings ends.
- Scoring runs in the same transaction as the ball that ends the over, and only updates `pending` rows.
- Added `GET /api/matches/:id/predictions/me` so the screen can show your pick, last result and points.
- Leaderboard ties share a rank; top 100.

## Chat, commentary, Ask
- A rejected (429) message does not count against the window.
- The blocklist matches whole words (with common suffixes, stretched letters, spacing and leet tricks), so words like "class" or "Scunthorpe" pass. It will miss some abuse; that is what the model check is for.
- The model is called at most with a 2 s (commentary), 3 s (moderation), 3 s (intent) or 5 s (summary) deadline, retries a server error once inside that deadline, and pauses 60 s after a quota error.
- Commentary queue is 20 deep; overflow goes to templates. No model call when no fan is connected.
- Commentary makes at most `LLM_COMMENTARY_PER_MINUTE` model calls (default 8): wickets and boundaries may use all of them, other balls half. The demo bowls 24 balls a minute, which would otherwise use up a free quota and leave none for moderation and Ask.
- A model line is dropped for a template if it mentions a number, six, four, boundary, wicket or player that the ball does not show. It cannot catch every invention.
- Questions about the future or other matches are refused before any model call.
- Keyword matching is deliberately strict: an unknown player is refused, not answered with something else.
- "Top scorer" and "best bowler" cover both innings of the current game; run rate, partnership, extras and last over cover the current innings.
- A rephrased highlight is used only if it contains exactly the same numbers as the fact.

## Scale-out
- Leader lease 2 s, renewed every 0.4 s. A crashed leader is replaced in about 2 s; measured worst gap between balls was 4.0 s. The "a ball every 3 seconds" rule is therefore missed once during a crash failover. A shorter lease would risk flapping.
- Redis is required even for one instance: one code path, no in-memory substitute.

## Accounts and web
- Passwords: 6 to 72 characters. Tokens last 72 h and are kept in `localStorage` (simple, but readable by any script on the page).
- All successful POSTs return 200.
- An account already using `ADMIN_EMAIL` is promoted to admin and takes `ADMIN_PASSWORD`.
- Ten wrong passwords for an address lock it for five minutes (429). Someone could use this to lock another fan out for that long. Ask allows 20 questions a minute per user. Sign-up has no limit.
- WebSocket accepts any origin: it is public, read-only and uses no cookies.
- Tests use a local Postgres and Redis instead of Testcontainers (disk space), started by `scripts/dev-services.sh`.

## Deployment
- The image records an AOT cache at build time (Java 25 runtime, code still targets 21) and uses the serial GC and the quick compiler only. On 0.1 CPU this cut startup from over 8 minutes to about 2.5. It trades peak throughput for startup; 500-socket results above predate it.

## Extras
- Added `GET /api/matches/:id/scorecard`: both innings of the current game, rebuilt from stored balls by the same rules as the live score.
- Push alerts send no payload, so no message encryption is needed; the service worker reads the wicket from the public API. Only known push-service hosts are accepted as endpoints.
- The offline cache is network-first and only covers the app shell and scorecard reads.
