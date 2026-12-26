"use client";

import { useCallback, useEffect, useState } from "react";

/** Loads something, keeps the last good value while refreshing, and offers a retry. */
export function useResource<T>(load: () => Promise<T>, key: string) {
  const [result, setResult] = useState<{ data?: T; error?: string }>({});
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let current = true;
    load().then(
      (data) => current && setResult({ data }),
      (e: Error) => current && setResult((r) => ({ data: r.data, error: e.message })),
    );
    return () => {
      current = false;
    };
    // `load` is rebuilt on every render; `key` says when its inputs change.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  return { ...result, reload };
}
