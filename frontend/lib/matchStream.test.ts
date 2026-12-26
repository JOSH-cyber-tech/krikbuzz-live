import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MatchStream, announce, backoffMs, type SocketLike } from "./matchStream";
import type { Ball, Scoreboard } from "./types";

const ball = (seq: number, extra: Partial<Ball> = {}): Ball => ({
  type: "ball", seq, matchId: "demo", gameNo: 1, innings: 1, over: 1, ballInOver: 1, striker: "A. Rao",
  nonStriker: "V. Iyer", bowler: "K. Mehta", batRuns: 0, extraRuns: 0, extraType: null, wicket: null,
  score: { runs: 0, wickets: 0, overs: "0.1", runRate: 0 }, ts: Date.now(), ...extra,
});

function setup() {
  const sockets: (SocketLike & { since: number; closed: boolean })[] = [];
  const stream = new MatchStream({
    loadScoreboard: async () => ({ lastSeq: 2 }) as Scoreboard,
    loadBalls: async () => [ball(1), ball(2)],
    openSocket: (since) => {
      const s = {
        since, closed: false, onopen: null, onmessage: null, onclose: null,
        close() { this.closed = true; },
      } as SocketLike & { since: number; closed: boolean };
      sockets.push(s);
      return s;
    },
    random: () => 0,
  });
  const send = (message: object) => sockets.at(-1)!.onmessage!({ data: JSON.stringify(message) });
  return { stream, sockets, send, seqs: () => stream.getSnapshot().balls.map((b) => b.seq) };
}

describe("MatchStream", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it("connects from the last seq, ignores duplicates and reconnects on a gap", async () => {
    const { stream, sockets, send, seqs } = setup();
    await stream.start();
    expect(sockets[0].since).toBe(2);
    send(ball(2));
    send(ball(3));
    send(ball(3));
    expect(seqs()).toEqual([1, 2, 3]);
    send(ball(5));
    expect(sockets).toHaveLength(2);
    expect(sockets[1].since).toBe(3);
    send(ball(4));
    send(ball(5));
    expect(seqs()).toEqual([1, 2, 3, 4, 5]);
    stream.stop();
  });

  it("backs off after a close and resumes from where it was", async () => {
    const { stream, sockets, send } = setup();
    await stream.start();
    sockets[0].onopen!();
    send(ball(3));
    sockets[0].onclose!();
    expect(stream.getSnapshot().connection).toBe("reconnecting");
    vi.advanceTimersByTime(999);
    expect(sockets).toHaveLength(1);
    vi.advanceTimersByTime(1);
    expect(sockets[1].since).toBe(3);
    stream.resync();
    expect(sockets[1].closed).toBe(true);
    expect(sockets[2].since).toBe(3);
    stream.stop();
  });

  it("fills in commentary when it arrives", async () => {
    const { stream, send } = setup();
    await stream.start();
    send({ type: "commentary", ballSeq: 2, text: "Tidy." });
    expect(stream.getSnapshot().balls[1].commentary).toBe("Tidy.");
    stream.stop();
  });

  it("keeps the delay between 1 and 10 seconds", () => {
    expect(backoffMs(0, 0)).toBe(1000);
    expect(backoffMs(1, 0)).toBe(2000);
    expect(backoffMs(9, 0.99)).toBe(10_000);
  });

  it("announces only wickets, boundaries and over totals", () => {
    expect(announce(ball(1, { batRuns: 1 }))).toBe("");
    expect(announce(ball(1, { batRuns: 6 }))).toContain("Six");
    expect(announce(ball(1, { wicket: { type: "bowled", playerOut: "A. Rao" } }))).toContain("Wicket");
    expect(announce(ball(1, { ballInOver: 6 }))).toContain("End of over 1");
  });
});
