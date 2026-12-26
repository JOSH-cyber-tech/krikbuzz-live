import { Mascot } from "./Mascot";

export function Loading({ label }: { label: string }) {
  return (
    <p role="status" className="card animate-pulse text-center">
      Loading {label}…
    </p>
  );
}

export function Empty({ children }: { children: React.ReactNode }) {
  return (
    <div className="card flex flex-col items-center gap-2 text-center text-ink-soft">
      <Mascot who="bee" size={40} />
      <p>{children}</p>
    </div>
  );
}

export function ErrorState({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div role="alert" className="card text-center">
      <p className="mb-3 font-bold text-danger">{message}</p>
      <button type="button" className="btn" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}
