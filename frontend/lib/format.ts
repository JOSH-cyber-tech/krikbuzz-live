import type { Ball } from "./types";

export function ballLabel(b: Ball): string {
  if (b.wicket) return "W";
  if (b.extraType === "wide") return b.extraRuns > 1 ? `${b.extraRuns}wd` : "wd";
  if (b.extraType === "noball") return b.batRuns ? `${b.batRuns}nb` : "nb";
  if (b.extraType === "bye") return `${b.extraRuns}b`;
  if (b.extraType === "legbye") return `${b.extraRuns}lb`;
  return b.batRuns === 0 ? "•" : String(b.batRuns);
}

/** Cricket notation counts completed overs, so the fourth ball of the fifth over is 4.4. `over` is 1-based. */
export function ballNumber(b: Ball): string {
  return `${b.over - 1}.${b.ballInOver}`;
}

export function ballName(b: Ball): string {
  const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? "" : "s"}`;
  if (b.wicket) return `Wicket, ${b.wicket.playerOut} ${b.wicket.type === "runout" ? "run out" : b.wicket.type}`;
  if (b.extraType === "wide") return plural(b.extraRuns, "wide");
  if (b.extraType === "noball") return `No ball, ${plural(b.batRuns + b.extraRuns, "run")}`;
  if (b.extraType === "bye") return plural(b.extraRuns, "bye");
  if (b.extraType === "legbye") return plural(b.extraRuns, "leg bye");
  if (b.batRuns === 0) return "Dot ball";
  if (b.batRuns === 4) return "Four";
  if (b.batRuns === 6) return "Six";
  return plural(b.batRuns, "run");
}

export function ballClass(b: Ball): string {
  if (b.wicket) return "bg-danger text-white";
  if (b.batRuns === 6) return "bg-six text-white";
  if (b.batRuns === 4) return "bg-four text-white";
  if (b.extraType) return "bg-extra";
  return "bg-paper";
}
