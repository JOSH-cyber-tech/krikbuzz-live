"use client";

import { useState } from "react";
import { api } from "@/lib/api";
import { useSession } from "@/lib/auth";
import { SignInPrompt } from "./SignInPrompt";
import { VoiceButton } from "./VoiceButton";
import { Empty, ErrorState, Loading } from "./State";

export type Exchange = { id: number; question: string; answer: string };

const SUGGESTIONS = ["What's the score?", "Who is the top scorer?", "Who is the best bowler?", "How was the last over?", "Who was out last?"];

/** History is held by the screen so it survives switching tabs. */
export function Ask({
  matchId,
  history,
  onAnswer,
}: {
  matchId: string;
  history: Exchange[];
  onAnswer: (e: Exchange) => void;
}) {
  const session = useSession();
  const [question, setQuestion] = useState("");
  const [pending, setPending] = useState<string | null>(null);
  const [failed, setFailed] = useState<{ question: string; message: string } | null>(null);

  if (!session) return <SignInPrompt to="ask about the match" />;

  async function ask(q: string) {
    if (!q.trim() || pending) return;
    setPending(q);
    setFailed(null);
    try {
      const { answer } = await api<{ answer: string }>(`/api/matches/${matchId}/ask`, {
        token: session!.token,
        body: { question: q },
      });
      onAnswer({ id: (history.at(-1)?.id ?? 0) + 1, question: q, answer });
      setQuestion("");
    } catch (e) {
      setFailed({ question: q, message: (e as Error).message });
    } finally {
      setPending(null);
    }
  }

  return (
    <div className="space-y-3">
      <form
        className="card space-y-2 !p-3"
        onSubmit={(e) => {
          e.preventDefault();
          void ask(question);
        }}
      >
        <label className="block text-sm font-bold" htmlFor="ask-text">
          Ask about this match
        </label>
        <div className="flex gap-2">
          <input
            id="ask-text"
            className="field"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            maxLength={300}
            autoComplete="off"
          />
          <VoiceButton onText={setQuestion} />
          <button type="submit" className="btn" disabled={!!pending || !question.trim()}>
            Ask
          </button>
        </div>
        <ul className="flex flex-wrap gap-2" aria-label="Suggested questions">
          {SUGGESTIONS.map((s) => (
            <li key={s}>
              <button type="button" className="cursor-pointer rounded-full border-2 border-ink px-3 py-1 text-xs font-bold" onClick={() => ask(s)}>
                {s}
              </button>
            </li>
          ))}
        </ul>
      </form>
      {pending && <Loading label="the answer" />}
      {failed && <ErrorState message={failed.message} onRetry={() => ask(failed.question)} />}
      {history.length === 0 && !pending ? (
        <Empty>Answers come straight from the match data.</Empty>
      ) : (
        <ol className="space-y-2" aria-label="Answers, newest first" aria-live="polite">
          {history.toReversed().map((e) => (
            <li key={e.id} className="card !p-3 text-sm">
              <p className="font-bold">{e.question}</p>
              <p>{e.answer}</p>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
