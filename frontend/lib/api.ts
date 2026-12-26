// An empty NEXT_PUBLIC_API_URL means "same origin" (the reverse proxy in docker compose).
export const API_URL = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

export async function api<T>(path: string, options: { token?: string | null; body?: unknown; method?: "DELETE" } = {}): Promise<T> {
  const headers: Record<string, string> = {};
  if (options.token) headers.Authorization = `Bearer ${options.token}`;
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  let response: Response;
  try {
    response = await fetch(API_URL + path, {
      method: options.method ?? (options.body === undefined ? "GET" : "POST"),
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: AbortSignal.timeout(10_000),
    });
  } catch {
    throw new ApiError(0, "Can't reach the server. Check your connection.");
  }
  const data = await response.json().catch(() => null);
  if (!response.ok) throw new ApiError(response.status, data?.error ?? "Something went wrong");
  return data as T;
}

export function socketUrl(matchId: string, since: number): string {
  const base = API_URL || window.location.origin;
  return `${base.replace(/^http/, "ws")}/ws?matchId=${encodeURIComponent(matchId)}&since=${since}`;
}
