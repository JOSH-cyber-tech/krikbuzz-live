export function Loading({ label }: { label: string }) {
  return (
    <p role="status" className="card animate-pulse text-center">
      Loading {label}…
    </p>
  );
}

export function Empty({ children }: { children: React.ReactNode }) {
  return <p className="card text-center text-ink-soft">{children}</p>;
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
