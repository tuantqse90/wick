export class HttpError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

type Entry = { v: unknown; exp: number };
const store = new Map<string, Entry>();
const inflight = new Map<string, Promise<unknown>>();

/** TTL cache + in-flight de-dup. On upstream failure serves stale data when present. */
export async function cached<T>(key: string, ttlMs: number, fn: () => Promise<T>): Promise<T> {
  const hit = store.get(key);
  const now = Date.now();
  if (hit && hit.exp > now) return hit.v as T;
  const running = inflight.get(key);
  if (running) return running as Promise<T>;
  const p = (async () => {
    try {
      const v = await fn();
      store.set(key, { v, exp: Date.now() + ttlMs });
      if (store.size > 5000) {
        for (const [k, e] of store) if (e.exp < Date.now() - 3600_000) store.delete(k);
      }
      return v;
    } catch (e) {
      if (hit && !(e instanceof HttpError && e.status === 404)) return hit.v as T;
      throw e;
    } finally {
      inflight.delete(key);
    }
  })();
  inflight.set(key, p);
  return p;
}

export const TTL = { markets: 60_000, token: 30_000, ohlcv: 20_000, wallet: 15_000, spark: 300_000, long: 6 * 3600_000 };

export async function pmap<T, R>(items: T[], limit: number, fn: (x: T, i: number) => Promise<R>): Promise<R[]> {
  const out: R[] = new Array(items.length);
  let next = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (next < items.length) {
      const i = next++;
      out[i] = await fn(items[i], i);
    }
  });
  await Promise.all(workers);
  return out;
}

/** finite number or null */
export function num(x: unknown): number | null {
  if (x === null || x === undefined || x === "") return null;
  const n = typeof x === "number" ? x : Number(x);
  return Number.isFinite(n) ? n : null;
}
export const nz = (x: unknown): number => num(x) ?? 0;

export const SOL_MINT = "So11111111111111111111111111111111111111112";
export const USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
export const isMint = (s: string) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(s);

export function sleep(ms: number) {
  return new Promise((r) => setTimeout(r, ms));
}

export async function fetchJson(url: string, init: RequestInit & { label: string; retries?: number }): Promise<any> {
  const { label, retries = 2, ...rest } = init;
  let last: HttpError | null = null;
  for (let attempt = 0; attempt <= retries; attempt++) {
    try {
      const res = await fetch(url, {
        ...rest,
        headers: { "user-agent": "wick-server", accept: "application/json", ...(rest.headers as any) },
        signal: AbortSignal.timeout(15_000),
      });
      if (res.status === 429 || res.status >= 500) {
        last = new HttpError(502, `${label} unavailable (${res.status})`);
        await sleep(400 * (attempt + 1));
        continue;
      }
      const text = await res.text();
      let body: any = null;
      try {
        body = text ? JSON.parse(text) : null;
      } catch {}
      if (!res.ok) {
        const msg = body?.error ?? body?.message ?? body?.status?.error_message ?? `${label} error ${res.status}`;
        throw new HttpError(res.status === 404 ? 404 : res.status === 401 || res.status === 403 ? 502 : 400, String(msg).slice(0, 300));
      }
      return body;
    } catch (e) {
      if (e instanceof HttpError) {
        if (e.status === 404 || e.status === 400) throw e;
        last = e;
      } else {
        last = new HttpError(502, `${label} unreachable`);
      }
      await sleep(300);
    }
  }
  throw last ?? new HttpError(502, `${label} failed`);
}
