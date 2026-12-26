"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api } from "@/lib/api";
import { setSession, type Session } from "@/lib/auth";
import { Mascot } from "./Mascot";
import { Opening } from "./Opening";

export function SignInForm() {
  const router = useRouter();
  const [mode, setMode] = useState<"login" | "signup">("login");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(e.currentTarget));
    setBusy(true);
    setError(null);
    try {
      setSession(await api<Session>(`/api/auth/${mode}`, { body: data }));
      router.push("/");
    } catch (err) {
      setError((err as Error).message);
      setBusy(false);
    }
  }

  return (
    <main className="mx-auto w-full max-w-sm space-y-4 px-3 py-6">
      <Opening />
      <div className="flex items-center gap-2">
        <Mascot who="batsman" />
        <h1 className="flex-1 text-2xl font-black">{mode === "login" ? "Sign in" : "Create your account"}</h1>
        <Mascot who="bee" size={36} />
      </div>
      <form onSubmit={submit} className="card space-y-3">
        {mode === "signup" && (
          <label className="block font-bold">
            Name
            <input className="field mt-1" name="name" autoComplete="nickname" maxLength={40} required />
          </label>
        )}
        <label className="block font-bold">
          Email
          <input className="field mt-1" name="email" type="email" autoComplete="email" required />
        </label>
        <label className="block font-bold">
          Password
          <input
            className="field mt-1"
            name="password"
            type="password"
            autoComplete={mode === "login" ? "current-password" : "new-password"}
            minLength={6}
            maxLength={72}
            required
          />
        </label>
        {error && (
          <p role="alert" className="font-bold text-danger">
            {error}
          </p>
        )}
        <button type="submit" className="btn w-full" disabled={busy}>
          {busy ? "One moment…" : mode === "login" ? "Sign in" : "Sign up"}
        </button>
      </form>
      <button
        type="button"
        className="w-full cursor-pointer font-bold underline"
        onClick={() => {
          setMode(mode === "login" ? "signup" : "login");
          setError(null);
        }}
      >
        {mode === "login" ? "New here? Create an account" : "Already have an account? Sign in"}
      </button>
      <p className="text-center">
        <Link className="underline" href="/">
          Just watch the match
        </Link>
      </p>
    </main>
  );
}
