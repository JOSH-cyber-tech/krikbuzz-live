"use client";

import { useState } from "react";
import { useResource } from "@/hooks/useResource";
import { api } from "@/lib/api";
import { Empty, ErrorState, Loading } from "./State";

type Innings = {
  innings: number;
  team: string;
  runs: number;
  wickets: number;
  overs: string;
  batting: { name: string; runs: number; balls: number; fours: number; sixes: number; howOut: string }[];
  bowling: { name: string; overs: string; runs: number; wickets: number }[];
  extras: { wides: number; noballs: number; byes: number; legbyes: number; total: number };
  fallOfWickets: { wicket: number; runs: number; over: string; player: string }[];
};

/** Fetched only while open, and again at each over or wicket rather than each ball. */
export function Scorecard({ matchId, refreshKey }: { matchId: string; refreshKey: string }) {
  const [open, setOpen] = useState(false);
  return (
    <details className="card mb-3 !p-2" onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="cursor-pointer p-1 text-sm font-black">Full scorecard</summary>
      {open && <Card matchId={matchId} refreshKey={refreshKey} />}
    </details>
  );
}

function Card({ matchId, refreshKey }: { matchId: string; refreshKey: string }) {
  const card = useResource(
    async () => (await api<{ innings: Innings[] }>(`/api/matches/${matchId}/scorecard`)).innings,
    refreshKey,
  );
  if (!card.data) {
    return card.error ? <ErrorState message={card.error} onRetry={card.reload} /> : <Loading label="the scorecard" />;
  }
  if (card.data.length === 0) return <Empty>No balls bowled yet.</Empty>;

  return (
    <div className="space-y-4 pt-2 text-xs sm:text-sm">
      {card.error && <ErrorState message={card.error} onRetry={card.reload} />}
      {card.data.map((inn) => (
        <section key={inn.innings} aria-label={`${inn.team} innings`}>
          <h3 className="font-black">
            {inn.team} {inn.runs}/{inn.wickets} ({inn.overs})
          </h3>
          <table className="mt-1 w-full tabular-nums">
            <thead>
              <tr className="border-b-2 border-ink text-right">
                <th scope="col" className="text-left">Batter</th>
                <th scope="col">R</th>
                <th scope="col">B</th>
                <th scope="col">4s</th>
                <th scope="col">6s</th>
              </tr>
            </thead>
            <tbody>
              {inn.batting.map((b) => (
                <tr key={b.name} className="border-b border-ink/20 text-right">
                  <th scope="row" className="py-1 text-left font-normal">
                    <span className="font-bold">{b.name}</span>
                    <span className="block opacity-80">{b.howOut}</span>
                  </th>
                  <td className="font-black">{b.runs}</td>
                  <td>{b.balls}</td>
                  <td>{b.fours}</td>
                  <td>{b.sixes}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="py-1">
            Extras {inn.extras.total} (wd {inn.extras.wides}, nb {inn.extras.noballs}, b {inn.extras.byes}, lb{" "}
            {inn.extras.legbyes})
          </p>
          <table className="w-full tabular-nums">
            <thead>
              <tr className="border-b-2 border-ink text-right">
                <th scope="col" className="text-left">Bowler</th>
                <th scope="col">O</th>
                <th scope="col">R</th>
                <th scope="col">W</th>
              </tr>
            </thead>
            <tbody>
              {inn.bowling.map((b) => (
                <tr key={b.name} className="border-b border-ink/20 text-right">
                  <th scope="row" className="py-1 text-left font-bold">{b.name}</th>
                  <td>{b.overs}</td>
                  <td>{b.runs}</td>
                  <td>{b.wickets}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {inn.fallOfWickets.length > 0 && (
            <p className="pt-1">
              Fall of wickets:{" "}
              {inn.fallOfWickets.map((f) => `${f.wicket}-${f.runs} (${f.player}, ${f.over})`).join(", ")}
            </p>
          )}
        </section>
      ))}
    </div>
  );
}
