"use client";

import { useState } from "react";
import { useResource } from "@/hooks/useResource";
import { api } from "@/lib/api";
import { useSession } from "@/lib/auth";
import type { OverRef, OverResult } from "@/lib/types";
import { SignInPrompt } from "./SignInPrompt";
import { Empty, ErrorState, Loading } from "./State";

type Prediction = OverRef & { bucket: string; points: number; status: "pending" | "scored" | "void" };

const BUCKETS = ["0-5", "6-10", "11+"];
const sameOver = (a: OverRef, b: OverRef) => a.gameNo === b.gameNo && a.innings === b.innings && a.over === b.over;

export function Predict({ matchId, open, result }: { matchId: string; open: OverRef | null; result: OverResult | null }) {
  const session = useSession();
  const mine = useResource(
    async () =>
      session
        ? (await api<{ predictions: Prediction[] }>(`/api/matches/${matchId}/predictions/me`, { token: session.token }))
            .predictions
        : [],
    `${session?.token}:${result ? `${result.gameNo}-${result.innings}-${result.over}` : ""}`,
  );
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  if (!session) return <SignInPrompt to="predict overs" />;
  if (!mine.data) {
    return mine.error ? <ErrorState message={mine.error} onRetry={mine.reload} /> : <Loading label="your predictions" />;
  }

  const picked = open ? mine.data.find((p) => sameOver(p, open)) : undefined;
  const last = mine.data.find((p) => p.status !== "pending");
  const total = mine.data.reduce((sum, p) => sum + p.points, 0);

  async function choose(bucket: string) {
    if (!open || !session) return;
    setBusy(true);
    setMessage(null);
    try {
      await api(`/api/matches/${matchId}/predictions`, {
        token: session.token,
        body: { innings: open.innings, over: open.over, bucket },
      });
      setMessage(`Locked in ${bucket} for over ${open.over}.`);
    } catch (e) {
      setMessage((e as Error).message);
    } finally {
      setBusy(false);
      mine.reload();
    }
  }

  return (
    <div className="space-y-3">
      <section className="card">
        <h2 className="mb-2 font-black">
          {open ? `How many runs in over ${open.over}${open.innings === 2 ? " of the chase" : ""}?` : "Predictions closed"}
        </h2>
        {open ? (
          <div className="grid grid-cols-3 gap-2">
            {BUCKETS.map((b) => (
              <button
                key={b}
                type="button"
                className={`btn !py-6 text-xl ${picked?.bucket === b ? "!bg-grass !text-white" : ""}`}
                aria-pressed={picked?.bucket === b}
                disabled={busy || !!picked}
                onClick={() => choose(b)}
              >
                {b}
              </button>
            ))}
          </div>
        ) : (
          <p>The last over is being bowled. The next one opens when the innings ends.</p>
        )}
        {picked && <p className="mt-2 font-bold">Locked: you picked {picked.bucket}.</p>}
        <p role="status" className="mt-2 text-sm">
          {message}
        </p>
        <p className="text-xs text-ink-soft">Exact bucket 10 points, next bucket 3.</p>
      </section>

      {result && (
        <p className="card text-sm">
          Over {result.over} went for <strong>{result.runs}</strong> ({result.bucket}).
        </p>
      )}
      {last ? (
        <p className="card">
          <span className="font-black">Your last result:</span> over {last.over}, you picked {last.bucket}:{" "}
          {last.status === "void" ? "void, the over never started" : `${last.points} points`}. Recent total: {total}.
        </p>
      ) : (
        <Empty>No results yet. Pick a bucket before the over starts.</Empty>
      )}
    </div>
  );
}
