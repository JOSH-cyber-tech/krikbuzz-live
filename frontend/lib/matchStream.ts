import type { Ball, ChatMessage, InningsSummary, OverResult, Scoreboard, ServerEvent } from "./types";

export type Connection = "loading" | "live" | "reconnecting" | "error";

export type MatchSnapshot = {
  connection: Connection;
  error: string | null;
  scoreboard: Scoreboard | null;
  /** Oldest first, capped. */
  balls: Ball[];
  chat: ChatMessage[];
  overResult: OverResult | null;
  summary: InningsSummary | null;
  announcement: string;
};

export const INITIAL: MatchSnapshot = {
  connection: "loading",
  error: null,
  scoreboard: null,
  balls: [],
  chat: [],
  overResult: null,
  summary: null,
  announcement: "",
};

export const MAX_BALLS = 200;
const MAX_CHAT = 100;
const HISTORY = 60;
const SILENCE_MS = 15_000;

export type SocketLike = {
  onopen: (() => void) | null;
  onmessage: ((e: { data: string }) => void) | null;
  onclose: (() => void) | null;
  close(): void;
};

export type Deps = {
  loadScoreboard: () => Promise<Scoreboard>;
  loadBalls: (since: number) => Promise<Ball[]>;
  openSocket: (since: number) => SocketLike;
  random?: () => number;
};

/** 1s, 2s, 4s, 8s, then 10s, each stretched by up to 30% and never above 10s. */
export function backoffMs(attempt: number, random: number): number {
  return Math.min(10_000, Math.min(10_000, 1000 * 2 ** attempt) * (1 + 0.3 * random));
}

/** Text for screen readers: wickets, boundaries and over totals only. */
export function announce(ball: Ball): string {
  const parts: string[] = [];
  if (ball.wicket) parts.push(`Wicket! ${ball.wicket.playerOut} is out.`);
  if (ball.batRuns === 4) parts.push(`Four by ${ball.striker}.`);
  if (ball.batRuns === 6) parts.push(`Six by ${ball.striker}.`);
  const legal = ball.extraType !== "wide" && ball.extraType !== "noball";
  if (legal && ball.ballInOver === 6) {
    parts.push(`End of over ${ball.over}: ${ball.score.runs} for ${ball.score.wickets}.`);
  }
  return parts.join(" ");
}

/**
 * The connection to one match: snapshot, then a socket from the last seq seen. Balls are applied strictly in
 * order; a duplicate is ignored and a gap forces a reconnect, which replays what was missed.
 */
export class MatchStream {
  private state: MatchSnapshot = INITIAL;
  private listeners = new Set<() => void>();
  private socket: SocketLike | null = null;
  private lastSeq = 0;
  private attempt = 0;
  private generation = 0;
  private retry: ReturnType<typeof setTimeout> | undefined;
  private watchdog: ReturnType<typeof setTimeout> | undefined;
  private pendingCommentary = new Map<number, string>();

  constructor(private deps: Deps) {}

  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  getSnapshot = () => this.state;

  private set(patch: Partial<MatchSnapshot>) {
    this.state = { ...this.state, ...patch };
    this.listeners.forEach((l) => l());
  }

  async start() {
    const generation = ++this.generation;
    this.clearTimers();
    this.set({ connection: "loading", error: null });
    try {
      const scoreboard = await this.deps.loadScoreboard();
      const history = await this.deps.loadBalls(Math.max(0, scoreboard.lastSeq - HISTORY));
      if (generation !== this.generation) return;
      this.lastSeq = history.length ? history[history.length - 1].seq : scoreboard.lastSeq;
      this.set({ scoreboard, balls: history.slice(-MAX_BALLS) });
      this.connect();
    } catch (e) {
      if (generation !== this.generation) return;
      this.set({ connection: "error", error: e instanceof Error ? e.message : "Could not load the match" });
    }
  }

  stop() {
    this.generation++;
    this.clearTimers();
    this.drop();
  }

  /** Called when the tab becomes visible or the network returns: a sleeping socket cannot be trusted. */
  resync() {
    if (this.state.connection === "loading") return;
    if (this.state.connection === "error") {
      void this.start();
      return;
    }
    this.attempt = 0;
    this.clearTimers();
    this.drop();
    this.connect();
  }

  offline() {
    if (this.state.connection !== "live") return;
    this.drop();
    this.scheduleReconnect();
  }

  private clearTimers() {
    clearTimeout(this.retry);
    clearTimeout(this.watchdog);
  }

  private drop() {
    const socket = this.socket;
    this.socket = null;
    if (socket) {
      socket.onopen = socket.onmessage = socket.onclose = null;
      socket.close();
    }
  }

  private connect() {
    this.drop();
    const socket = this.deps.openSocket(this.lastSeq);
    this.socket = socket;
    socket.onopen = () => {
      this.set({ connection: "live", error: null });
      this.watch();
    };
    socket.onmessage = (e) => {
      this.attempt = 0;
      this.watch();
      this.receive(JSON.parse(e.data) as ServerEvent);
    };
    socket.onclose = () => {
      this.socket = null;
      this.scheduleReconnect();
    };
    this.watch();
  }

  // The demo bowls every few seconds, so a long silence means a dead connection.
  private watch() {
    clearTimeout(this.watchdog);
    this.watchdog = setTimeout(() => {
      this.drop();
      this.scheduleReconnect();
    }, SILENCE_MS);
  }

  private scheduleReconnect() {
    this.clearTimers();
    this.set({ connection: "reconnecting" });
    const delay = backoffMs(this.attempt++, (this.deps.random ?? Math.random)());
    this.retry = setTimeout(() => this.connect(), delay);
  }

  private receive(event: ServerEvent) {
    switch (event.type) {
      case "ball": {
        if (event.seq <= this.lastSeq) return;
        if (event.seq > this.lastSeq + 1) {
          this.drop();
          this.clearTimers();
          this.set({ connection: "reconnecting" });
          this.connect();
          return;
        }
        this.lastSeq = event.seq;
        const commentary = this.pendingCommentary.get(event.seq) ?? event.commentary;
        this.pendingCommentary.delete(event.seq);
        const balls = [...this.state.balls, { ...event, commentary }].slice(-MAX_BALLS);
        // Balls replayed after an absence are not read out one by one.
        const text = Date.now() - event.ts < 10_000 ? announce(event) : "";
        this.set({ balls, ...(text ? { announcement: text } : {}) });
        return;
      }
      case "commentary": {
        const i = this.state.balls.findIndex((b) => b.seq === event.ballSeq);
        if (i < 0) {
          if (event.ballSeq > this.lastSeq) this.pendingCommentary.set(event.ballSeq, event.text);
          return;
        }
        const balls = this.state.balls.slice();
        balls[i] = { ...balls[i], commentary: event.text };
        this.set({ balls });
        return;
      }
      case "scoreboard":
        if (!this.state.scoreboard || event.lastSeq >= this.state.scoreboard.lastSeq) this.set({ scoreboard: event });
        return;
      case "chat":
        this.addChat([event]);
        return;
      case "over_result":
        this.set({ overResult: event });
        return;
      case "innings_summary":
        this.set({ summary: event });
        return;
    }
  }

  addChat(messages: ChatMessage[]) {
    const byId = new Map(this.state.chat.map((m) => [m.id, m]));
    messages.forEach((m) => byId.set(m.id, m));
    this.set({ chat: [...byId.values()].sort((a, b) => a.id - b.id).slice(-MAX_CHAT) });
  }
}
