#!/usr/bin/env node
// Opens many sockets on the demo match and reports how long each ball took to arrive.
//   BASE_URLS=http://localhost:8081,http://localhost:8082 SOCKETS=500 SECONDS=60 node scripts/load-test.mjs
// Latency is receive time minus the ball's server timestamp, so run it on the same machine as the server.
const bases = (process.env.BASE_URLS ?? process.env.BASE_URL ?? "http://localhost:8080").split(",");
const total = Number(process.env.SOCKETS ?? 500);
const seconds = Number(process.env.SECONDS ?? 60);

const latencies = [];
const clients = [];
let failures = 0, closedEarly = 0, finished = false;
const started = Date.now(), windows = [];

for (let i = 0; i < total; i++) {
  const base = bases[i % bases.length].replace(/^http/, "ws");
  const client = { seqs: [], open: false, live: false };
  clients.push(client);
  const ws = new WebSocket(`${base}/ws?matchId=demo`);
  client.ws = ws;
  ws.onopen = () => { client.open = true; };
  ws.onerror = () => { failures++; };
  ws.onclose = () => { if (!finished) closedEarly++; };
  ws.onmessage = (e) => {
    const now = Date.now();
    const message = JSON.parse(e.data);
    if (message.type !== "ball") return;
    client.seqs.push(message.seq);
    latencies.push(now - message.ts);
    (windows[Math.floor((now - started) / 5000)] ??= []).push(now - message.ts);
  };
  if (i % 50 === 49) await new Promise((r) => setTimeout(r, 100));
}

await new Promise((r) => setTimeout(r, seconds * 1000));
finished = true;
clients.forEach((c) => c.ws.close());

let gaps = 0, duplicates = 0;
for (const c of clients) {
  duplicates += c.seqs.length - new Set(c.seqs).size;
  for (let i = 1; i < c.seqs.length; i++) if (c.seqs[i] > c.seqs[i - 1] + 1) gaps += c.seqs[i] - c.seqs[i - 1] - 1;
}
latencies.sort((a, b) => a - b);
const at = (p) => latencies[Math.min(latencies.length - 1, Math.floor((p / 100) * latencies.length))];
windows.forEach((w, i) => { if (w && process.env.VERBOSE) { w.sort((a, b) => a - b); console.log(`  ${i * 5}s  n=${w.length} p50=${w[w.length >> 1]} max=${w.at(-1)}`); } });
const opened = clients.filter((c) => c.open).length;
console.log(`sockets opened      ${opened}/${total} across ${bases.length} server(s)`);
console.log(`errors / early close ${failures} / ${closedEarly}`);
console.log(`ball deliveries     ${latencies.length} over ${seconds}s`);
console.log(`missed / duplicated ${gaps} / ${duplicates}`);
console.log(`latency ms          p50 ${at(50)}  p95 ${at(95)}  p99 ${at(99)}  max ${latencies.at(-1)}`);
const ok = opened === total && !closedEarly && !gaps && !duplicates && latencies.length && at(99) < 1000;
console.log(ok ? "PASS: every ball within 1 second at p99" : "FAIL");
process.exit(ok ? 0 : 1);
