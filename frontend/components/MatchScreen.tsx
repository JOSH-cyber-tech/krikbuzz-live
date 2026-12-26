"use client";

import Link from "next/link";
import { useState } from "react";
import { useMatchSocket } from "@/hooks/useMatchSocket";
import { setSession, useSession } from "@/lib/auth";
import { Ask, type Exchange } from "./Ask";
import { Chat } from "./Chat";
import { Leaderboard } from "./Leaderboard";
import { LiveFeed } from "./LiveFeed";
import { Mascot } from "./Mascot";
import { Predict } from "./Predict";
import { Scorecard } from "./Scorecard";
import { Scoreboard } from "./Scoreboard";
import { ErrorState, Loading } from "./State";
import { Tabs } from "./Tabs";
import { WicketAlerts } from "./WicketAlerts";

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
    <div className="mx-auto w-full max-w-2xl px-2 pb-8 lg:max-w-5xl">
      <a href="#views" className="sr-only focus:not-sr-only focus:absolute focus:z-20 focus:bg-paper focus:p-2">
        Skip to match views
      </a>
      <header className="flex items-center justify-between py-2">
        <p className="flex items-center gap-2 whitespace-nowrap text-xl font-black tracking-tight">
          <Mascot who="batsman" size={36} />
          Krikbuzz Live
          <Mascot who="bee" size={28} />
        </p>
        <WicketAlerts matchId={matchId} />
        {session ? (
          <button type="button" className="btn !py-1 text-xs" onClick={() => setSession(null)}>
            Sign out<span className="sr-only"> {session.user.name}</span>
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
        {/* One column on phones; scoreboard beside the views on wide screens. */}
        {match.scoreboard ? (
          <div className="lg:grid lg:grid-cols-[24rem_1fr] lg:items-start lg:gap-4">
            <div className="sticky top-0 z-10 space-y-2 bg-cream pt-1 lg:contents">
              <div className="lg:sticky lg:top-2 lg:row-span-2">
                <Scoreboard board={match.scoreboard} />
              </div>
              <div id="views">
                <Tabs tabs={TABS} active={tab} onChange={setTab} />
              </div>
            </div>
            <div role="tabpanel" id={`panel-${tab}`} aria-labelledby={`tab-${tab}`} tabIndex={0} className="pt-3 lg:col-start-2">
              {tab === "live" && (
                <>
                  <Scorecard
                    matchId={matchId}
                    refreshKey={`${match.scoreboard.gameNo}-${match.scoreboard.innings}-${match.scoreboard.score.overs.split(".")[0]}-${match.scoreboard.score.wickets}`}
                  />
                  <LiveFeed balls={match.balls} summary={match.summary} />
                </>
              )}
              {tab === "predict" && (
                <Predict matchId={matchId} open={match.scoreboard.openOver} result={match.overResult} />
              )}
              {tab === "chat" && <Chat matchId={matchId} messages={match.chat} addChat={match.addChat} live={match.connection === "live"} />}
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
          </div>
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
