"use client";

import { useEffect, useRef, useState } from "react";
import { useResource } from "@/hooks/useResource";
import { ApiError, api } from "@/lib/api";
import { useSession } from "@/lib/auth";
import type { ChatMessage } from "@/lib/types";
import { SignInPrompt } from "./SignInPrompt";
import { Empty, ErrorState, Loading } from "./State";

export function Chat({
  matchId,
  messages,
  addChat,
  live,
}: {
  matchId: string;
  messages: ChatMessage[];
  addChat: (m: ChatMessage[]) => void;
  live: boolean;
}) {
  const session = useSession();
  const history = useResource(async () => {
    const data = await api<{ messages: ChatMessage[] }>(`/api/matches/${matchId}/chat`);
    addChat(data.messages);
    return true;
  }, `${matchId}:${live}`);
  const [text, setText] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const list = useRef<HTMLUListElement>(null);

  useEffect(() => {
    list.current?.scrollTo({ top: list.current.scrollHeight });
  }, [messages]);

  async function send(e: React.FormEvent) {
    e.preventDefault();
    if (!session || !text.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const data = await api<{ message: ChatMessage }>(`/api/matches/${matchId}/chat`, {
        token: session.token,
        body: { text },
      });
      addChat([data.message]);
      setText("");
    } catch (err) {
      const status = (err as ApiError).status;
      setError(
        status === 429 ? "Slow down: 5 messages every 10 seconds. Try again shortly."
        : status === 422 ? "Not sent: that message looks abusive. Keep it friendly."
        : (err as Error).message,
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-3">
      {history.error && <ErrorState message={history.error} onRetry={history.reload} />}
      {!history.data && !history.error && <Loading label="the chat" />}
      {history.data && messages.length === 0 && <Empty>No messages yet. Say hello.</Empty>}
      {messages.length > 0 && (
        <ul ref={list} aria-label="Chat messages" className="card max-h-[45dvh] space-y-2 overflow-y-auto !p-3">
          {messages.map((m) => (
            <li key={m.id} className="text-sm break-words">
              <strong className={m.userId === session?.user.id ? "text-grass" : ""}>{m.name}: </strong>
              {m.text}
            </li>
          ))}
        </ul>
      )}
      {session ? (
        <form onSubmit={send} className="card space-y-2 !p-3">
          <label className="block text-sm font-bold" htmlFor="chat-text">
            Your message
          </label>
          <div className="flex gap-2">
            <input
              id="chat-text"
              className="field"
              value={text}
              onChange={(e) => setText(e.target.value)}
              maxLength={300}
              autoComplete="off"
              aria-describedby="chat-error"
            />
            <button type="submit" className="btn" disabled={busy || !text.trim()}>
              Send
            </button>
          </div>
          <p id="chat-error" role="alert" className="text-sm font-bold text-danger">
            {error}
          </p>
        </form>
      ) : (
        <SignInPrompt to="chat" />
      )}
    </div>
  );
}
