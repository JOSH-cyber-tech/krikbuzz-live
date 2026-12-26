"use client";

import { useState, useSyncExternalStore } from "react";

type Recognition = {
  lang: string;
  onresult: ((e: { results: { 0: { transcript: string } }[] }) => void) | null;
  onend: (() => void) | null;
  onerror: (() => void) | null;
  start(): void;
};
type SpeechWindow = { SpeechRecognition?: new () => Recognition; webkitSpeechRecognition?: new () => Recognition };

const engine = () =>
  (window as unknown as SpeechWindow).SpeechRecognition ?? (window as unknown as SpeechWindow).webkitSpeechRecognition;

/** Dictates into the question box where the browser can; otherwise it is not shown. The fan still presses Ask. */
export function VoiceButton({ onText }: { onText: (text: string) => void }) {
  const supported = useSyncExternalStore(
    () => () => {},
    () => !!engine(),
    () => false,
  );
  const [listening, setListening] = useState(false);
  if (!supported) return null;

  function listen() {
    const recognition = new (engine()!)();
    recognition.lang = "en-IN";
    recognition.onresult = (e) => onText(e.results[0][0].transcript);
    recognition.onend = recognition.onerror = () => setListening(false);
    setListening(true);
    recognition.start();
  }

  return (
    <button type="button" className="btn !px-3" onClick={listen} disabled={listening} aria-label="Ask by voice">
      <span aria-hidden="true">{listening ? "…" : "🎤"}</span>
    </button>
  );
}
