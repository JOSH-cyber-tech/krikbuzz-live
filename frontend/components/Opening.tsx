"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import { Mascot } from "./Mascot";

const KEY = "krikbuzz.opening-seen";
const LENGTH_MS = 3600;

let decision: boolean | null = null;

// Decided once per page load, then remembered so it never plays again.
function shouldPlay(): boolean {
  if (decision === null) {
    try {
      decision = !localStorage.getItem(KEY) && !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    } catch {
      decision = false;
    }
  }
  return decision;
}

/** A short title card above the sign-in form. It sits in the page, so it covers nothing. */
export function Opening() {
  const play = useSyncExternalStore(
    () => () => {},
    shouldPlay,
    () => false,
  );
  const [done, setDone] = useState(false);
  const finish = () => {
    decision = false;
    setDone(true);
  };

  useEffect(() => {
    if (!play) return;
    try {
      localStorage.setItem(KEY, "1");
    } catch {
      // Private mode: it may play again, which is harmless.
    }
    const timer = setTimeout(() => {
      decision = false;
      setDone(true);
    }, LENGTH_MS);
    return () => clearTimeout(timer);
  }, [play]);

  if (!play || done) return null;

  return (
    <section aria-label="Opening sequence" className="card opening relative overflow-hidden !p-3">
      <svg viewBox="0 0 320 140" className="w-full" aria-hidden="true">
        <path className="draw" d="M6 118 C 60 112, 120 124, 180 116 S 280 112, 314 120" />
        <path className="draw late" d="M232 116 L236 62 M248 117 L250 60 M264 116 L263 63 M232 62 C 242 56, 256 66, 266 60" />
        <path className="draw dashes" d="M40 96 Q 130 -6 238 78" />
        <circle className="flying-ball" r="7" />
        <text x="160" y="28" textAnchor="middle" className="title-text">
          Krikbuzz Live!
        </text>
      </svg>
      <Mascot who="batsman" size={64} className="walk-in absolute bottom-4 left-4" />
      <Mascot who="bee" size={40} className="buzz-in absolute right-6 top-10" />
      <button type="button" className="btn absolute bottom-2 right-2 !py-1 text-xs" onClick={finish}>
        Skip intro
      </button>
    </section>
  );
}
