"use client";

import { useResource } from "@/hooks/useResource";
import { api } from "@/lib/api";
import { useSession } from "@/lib/auth";
import { Empty, ErrorState, Loading } from "./State";

type Standing = { rank: number; userId: string; name: string; points: number };

export function Leaderboard({ matchId, refreshKey }: { matchId: string; refreshKey: string }) {
  const session = useSession();
  const board = useResource(
    async () => (await api<{ leaderboard: Standing[] }>(`/api/matches/${matchId}/leaderboard`)).leaderboard,
    refreshKey,
  );

  if (!board.data) {
    return board.error ? <ErrorState message={board.error} onRetry={board.reload} /> : <Loading label="the leaderboard" />;
  }
  if (board.data.length === 0) return <Empty>No points yet. Predict an over to get on the board.</Empty>;

  return (
    <div className="card !p-2">
      {board.error && <ErrorState message={board.error} onRetry={board.reload} />}
      <table className="w-full text-sm">
        <caption className="sr-only">Prediction leaderboard</caption>
        <thead>
          <tr className="text-left">
            <th scope="col" className="p-2">Rank</th>
            <th scope="col" className="p-2">Fan</th>
            <th scope="col" className="p-2 text-right">Points</th>
          </tr>
        </thead>
        <tbody>
          {board.data.map((row) => {
            const me = row.userId === session?.user.id;
            return (
              <tr key={row.userId} className={`border-t border-ink/30 ${me ? "bg-extra font-black" : ""}`}>
                <td className="p-2 tabular-nums">{row.rank}</td>
                <td className="p-2 break-all">
                  {row.name}
                  {me && " (you)"}
                </td>
                <td className="p-2 text-right tabular-nums">{row.points}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
