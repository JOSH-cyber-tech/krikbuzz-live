import Link from "next/link";

export function SignInPrompt({ to }: { to: string }) {
  return (
    <div className="card text-center">
      <p className="mb-3 font-bold">Sign in to {to}. Watching needs no account.</p>
      <Link className="btn" href="/sign-in">
        Sign in or sign up
      </Link>
    </div>
  );
}
