export type Score = { runs: number; wickets: number; overs: string; runRate: number };

export type Ball = {
  type: "ball";
  seq: number;
  matchId: string;
  gameNo: number;
  innings: number;
  over: number;
  ballInOver: number;
  striker: string;
  nonStriker: string;
  bowler: string;
  batRuns: number;
  extraRuns: number;
  extraType: "wide" | "noball" | "bye" | "legbye" | null;
  wicket: { type: string; playerOut: string } | null;
  score: Score;
  ts: number;
  commentary?: string;
};

export type OverRef = { gameNo: number; innings: number; over: number };

export type Scoreboard = {
  type: "scoreboard";
  matchId: string;
  teamA: string;
  teamB: string;
  status: string;
  gameNo: number;
  innings: number;
  battingTeam: string;
  bowlingTeam: string;
  score: Score;
  target: number | null;
  runsNeeded: number | null;
  ballsRemaining: number | null;
  requiredRunRate: number | null;
  batters: { name: string; runs: number; balls: number; fours: number; sixes: number; onStrike: boolean }[];
  bowler: { name: string; overs: string; runs: number; wickets: number } | null;
  freeHit: boolean;
  lastBalls: Ball[];
  openOver: OverRef | null;
  lastSeq: number;
};

export type ChatMessage = { type: "chat"; id: number; userId: string; name: string; text: string; createdAt: number };

export type OverResult = { type: "over_result"; gameNo: number; innings: number; over: number; runs: number; bucket: string };

export type InningsSummary = {
  type: "innings_summary";
  gameNo: number;
  innings: number;
  team: string;
  score: string;
  highlights: string[];
};

export type ServerEvent =
  | Ball
  | Scoreboard
  | ChatMessage
  | OverResult
  | InningsSummary
  | { type: "commentary"; ballSeq: number; text: string };

export type User = { id: string; email: string; name: string; role: "fan" | "admin" };
