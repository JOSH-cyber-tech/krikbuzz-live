import { ballClass, ballLabel, ballName } from "@/lib/format";
import type { Scoreboard as Board } from "@/lib/types";

export function Scoreboard({ board }: { board: Board }) {
  return (
    <section aria-label="Scoreboard" className="card !p-3">
      <div className="flex items-baseline justify-between gap-2">
        <h1 className="text-sm font-bold leading-tight">
          {board.teamA} v {board.teamB}
        </h1>
        <span className="shrink-0 rounded-full border-2 border-ink bg-danger px-2 text-xs font-black uppercase text-white">
          {board.status}
        </span>
      </div>

      <div className="mt-1 flex items-end justify-between gap-2">
        <p>
          <span className="block text-xs font-bold uppercase text-ink-soft">{board.battingTeam}</span>
          <span className="text-4xl font-black tabular-nums">
            {board.score.runs}/{board.score.wickets}
          </span>
          <span className="ml-2 text-base font-bold tabular-nums">({board.score.overs} ov)</span>
        </p>
        <dl className="text-right text-xs font-bold tabular-nums">
          <div>
            <dt className="inline text-ink-soft">Run rate </dt>
            <dd className="inline">{board.score.runRate.toFixed(2)}</dd>
          </div>
          {board.target !== null && (
            <>
              <div>
                <dt className="inline text-ink-soft">Target </dt>
                <dd className="inline">{board.target}</dd>
              </div>
              <div>
                <dt className="inline text-ink-soft">Required </dt>
                <dd className="inline">{board.requiredRunRate?.toFixed(2)}</dd>
              </div>
            </>
          )}
        </dl>
      </div>

      {board.target !== null && (
        <p className="text-xs font-bold">
          {board.runsNeeded === 0 ? "Target reached" : `Need ${board.runsNeeded} from ${board.ballsRemaining} balls`}
        </p>
      )}

      <div className="mt-2 grid grid-cols-[3fr_2fr] gap-2 border-t-2 border-dashed border-ink/40 pt-2 text-xs">
        <ul aria-label="Batters">
          {board.batters.map((b) => (
            <li key={b.name} className="flex justify-between gap-1">
              <span className="truncate font-bold">
                {b.name}
                {b.onStrike && (
                  <>
                    <span aria-hidden="true">*</span>
                    <span className="sr-only"> on strike</span>
                  </>
                )}
              </span>
              <span className="tabular-nums">
                {b.runs} ({b.balls})
              </span>
            </li>
          ))}
        </ul>
        {board.bowler && (
          <p className="border-l-2 border-dashed border-ink/40 pl-2">
            <span className="block truncate font-bold">
              <span className="sr-only">Bowler </span>
              {board.bowler.name}
            </span>
            <span className="tabular-nums">
              {board.bowler.wickets}/{board.bowler.runs} ({board.bowler.overs})
            </span>
          </p>
        )}
      </div>

      <div className="mt-2 flex items-center gap-2">
        <ol aria-label="Last six balls, oldest first" className="flex gap-1">
          {board.lastBalls.map((b) => (
            <li key={b.seq} className={`ball-dot ${ballClass(b)}`}>
              <span aria-hidden="true">{ballLabel(b)}</span>
              <span className="sr-only">{ballName(b)}</span>
            </li>
          ))}
        </ol>
        {board.freeHit && <strong className="text-xs uppercase text-danger">Free hit</strong>}
      </div>
    </section>
  );
}
