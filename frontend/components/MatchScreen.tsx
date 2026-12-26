"use client";

import Link from "next/link";
import { useState } from "react";
import { useMatchSocket } from "@/hooks/useMatchSocket";
import { setSession, useSession } from "@/lib/auth";
import { Ask, type Exchange } from "./Ask";
import { Chat } from "./Chat";
import { Leaderboard } from "./Leaderboard";
import { LiveFeed } from "./LiveFeed";
import { Predict } from "./Predict";
import { Scoreboard } from "./Scoreboard";
import { ErrorState, Loading } from "./State";
import { Tabs } from "./Tabs";

const TABS = [
  { id: "live", label: "Live" },
  { id: "predict", label: "Predict" },
  { id: "board", label: "Leaderboard" },
  { id: "chat", label: "Chat" },
  { id: "ask", label: "Ask" },
] as const;
type TabId = (typeof TABS)[number]["id"];

export function MatchScreen({ matchId }: { matchId: string }) {
  const match = useMatchSocket(matchId);
  const session = useSession();
  const [tab, setTab] = useState<TabId>("live");
  const [answers, setAnswers] = useState<Exchange[]>([]);

  return (
    <div className="mx-auto w-full max-w-2xl px-2 pb-8">
      <header className="flex items-center justify-between py-2">
        <p className="text-xl font-black tracking-tight">Krikbuzz Live</p>
        {session ? (
          <button type="button" className="btn !py-1 text-xs" onClick={() => setSession(null)}>
            Sign out {session.user.name}
          </button>
        ) : (
          <Link className="btn !py-1 text-xs" href="/sign-in">
            Sign in
          </Link>
        )}
      </header>

      <main>
        {match.connection === "reconnecting" && (
          <p role="status" className="mb-2 rounded-lg border-2 border-ink bg-extra px-3 py-1 text-center text-sm font-black">
            Reconnecting…
          </p>
        )}
        {match.scoreboard ? (
          <>
            <div className="sticky top-0 z-10 space-y-2 bg-cream pt-1">
              <Scoreboard board={match.scoreboard} />
              <Tabs tabs={TABS} active={tab} onChange={setTab} />
            </div>
            <div role="tabpanel" id={`panel-${tab}`} aria-labelledby={`tab-${tab}`} className="pt-3">
              {tab === "live" && <LiveFeed balls={match.balls} summary={match.summary} />}
              {tab === "predict" && (
                <Predict matchId={matchId} open={match.scoreboard.openOver} result={match.overResult} />
              )}
              {tab === "chat" && <Chat matchId={matchId} messages={match.chat} addChat={match.addChat} />}
              {tab === "ask" && (
                <Ask matchId={matchId} history={answers} onAnswer={(e) => setAnswers((a) => [...a, e].slice(-30))} />
              )}
              {tab === "board" && (
                <Leaderboard
                  matchId={matchId}
                  refreshKey={match.overResult ? `${match.overResult.gameNo}-${match.overResult.innings}-${match.overResult.over}` : ""}
                />
              )}
            </div>
          </>
        ) : match.connection === "error" ? (
          <ErrorState message={match.error ?? "Could not load the match"} onRetry={match.retry} />
        ) : (
          <Loading label="the match" />
        )}
      </main>
      <p aria-live="polite" className="sr-only">
        {match.announcement}
      </p>
    </div>
  );
}
