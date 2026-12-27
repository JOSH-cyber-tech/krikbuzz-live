import { ballClass, ballLabel, ballName, ballNumber } from "@/lib/format";
import type { Ball, InningsSummary } from "@/lib/types";
import { Empty } from "./State";

/** Newest first. The list is capped by the stream, and off-screen cards are not rendered by the browser. */
export function LiveFeed({ balls, summary }: { balls: Ball[]; summary: InningsSummary | null }) {
  return (
    <div className="space-y-3">
      {summary && (
        <article className="card bg-extra">
          <h2 className="font-black">
            Innings summary: {summary.team} {summary.score}
          </h2>
          <ul className="ml-4 list-disc text-sm">
            {summary.highlights.map((h, i) => (
              <li key={i}>{h}</li>
            ))}
          </ul>
        </article>
      )}
      {balls.length === 0 ? (
        <Empty>Waiting for the first ball.</Empty>
      ) : (
        <ol className="space-y-2" aria-label="Ball by ball, newest first">
          {balls.toReversed().map((b) => (
            <li key={b.seq} className="card feed-card !p-3">
              <div className="flex gap-3">
                <span aria-hidden="true" className={`ball-dot !size-10 !text-sm ${ballClass(b)}`}>
                  {ballLabel(b)}
                </span>
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-bold">
                    <span className="tabular-nums">
                      {ballNumber(b)}
                    </span>{" "}
                    {b.bowler} to {b.striker}: {ballName(b)}
                  </p>
                  <p className="text-sm">{b.commentary ?? <span className="text-ink-soft">…</span>}</p>
                  <p className="text-xs text-ink-soft tabular-nums">
                    {b.score.runs}/{b.score.wickets} after {b.score.overs} overs
                    {b.innings === 2 ? " (chase)" : ""}
                  </p>
                </div>
              </div>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
