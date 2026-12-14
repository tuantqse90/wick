import { cached, fetchJson, HttpError, TTL, num, nz, pmap, SOL_MINT, USDC_MINT, isMint } from "./lib";
import { cg } from "./cg";

async function rpc(method: string, params: unknown[]): Promise<any> {
  const url = process.env.SOLANA_RPC_URL;
  if (!url) throw new HttpError(503, "Solana RPC is not configured");
  const d = await fetchJson(url, { label: "Solana RPC", method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }) });
  if (d?.error) throw new HttpError(400, String(d.error.message ?? "rpc error").slice(0, 200));
  return d?.result;
}

const PROGRAMS = ["TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"];

/** Mint and freeze authority read straight from the mint account. null means the lookup failed. */
export async function getAuthorities(mint: string): Promise<{ mint: "closed" | "open"; freeze: "closed" | "open" } | null> {
  return cached(`auth:${mint}`, 10 * 60_000, async () => {
    const r = await rpc("getAccountInfo", [mint, { encoding: "jsonParsed" }]).catch(() => null);
    const info = r?.value?.data?.parsed?.info;
    if (!info || r.value.data.parsed.type !== "mint") return null;
    return { mint: info.mintAuthority ? "open" : "closed", freeze: info.freezeAuthority ? "open" : "closed" } as const;
  });
}

/** Where a sent transaction stands: pending until the cluster confirms it, failed if it reverted. */
export async function getTxStatus(sig: string): Promise<{ status: "pending" | "confirmed" | "failed" }> {
  if (!/^[1-9A-HJ-NP-Za-km-z]{64,90}$/.test(sig)) throw new HttpError(400, "signature is invalid");
  const r = await rpc("getSignatureStatuses", [[sig], { searchTransactionHistory: true }]);
  const s = r?.value?.[0];
  if (!s) return { status: "pending" };
  if (s.err) return { status: "failed" };
  return { status: s.confirmationStatus === "processed" ? "pending" : "confirmed" };
}

export async function getDecimals(mint: string): Promise<number> {
  if (mint === SOL_MINT) return 9;
  return cached(`dec:${mint}`, 24 * 3600_000, async () => {
    const r = await rpc("getAccountInfo", [mint, { encoding: "jsonParsed" }]);
    const dec = num(r?.value?.data?.parsed?.info?.decimals);
    if (dec === null) throw new HttpError(400, "unknown token mint");
    return dec;
  });
}

export type Wallet = {
  totalUsd: number; sol: { amount: number; usd: number }; usdc: { amount: number; usd: number };
  holdings: { mint: string; symbol: string; name: string; logo: string | null; amount: number; price: number; usd: number; change24h: number }[];
};

export async function getWallet(pubkey: string): Promise<Wallet> {
  if (!isMint(pubkey)) throw new HttpError(400, "invalid wallet address");
  return cached(`wallet:${pubkey}`, TTL.wallet, async () => {
    const [bal, ...accs] = await Promise.all([
      rpc("getBalance", [pubkey]),
      ...PROGRAMS.map((p) => rpc("getTokenAccountsByOwner", [pubkey, { programId: p }, { encoding: "jsonParsed" }])),
    ]);
    const lamports = nz(bal?.value);
    const amounts = new Map<string, number>();
    for (const r of accs) for (const a of r?.value ?? []) {
      const i = a.account?.data?.parsed?.info;
      const ui = num(i?.tokenAmount?.uiAmount);
      if (!i?.mint || !ui || ui <= 0) continue;
      amounts.set(i.mint, (amounts.get(i.mint) ?? 0) + ui);
    }
    const mints = [...new Set([SOL_MINT, USDC_MINT, ...amounts.keys()])].slice(0, 150);
    const chunks: string[][] = [];
    for (let i = 0; i < mints.length; i += 30) chunks.push(mints.slice(i, i + 30));
    const prices = new Map<string, { price: number; ch: number }>();
    const meta = new Map<string, any>();
    await pmap(chunks, 4, async (ch) => {
      const list = ch.join(",");
      const [pr, mt] = await Promise.all([
        cached(`px:${list}`, TTL.wallet, () => cg(`/onchain/simple/networks/solana/token_price/${list}?include_24hr_price_change=true`)).catch(() => null),
        cached(`meta:${list}`, TTL.token, () => cg(`/onchain/networks/solana/tokens/multi/${list}`)).catch(() => null),
      ]);
      const attrs = pr?.data?.attributes ?? {};
      for (const m of ch) {
        const p = num(attrs.token_prices?.[m]);
        if (p !== null) prices.set(m, { price: p, ch: nz(attrs.h24_price_change_percentage?.[m]) });
      }
      for (const t of mt?.data ?? []) meta.set(t.attributes?.address, t.attributes);
    });
    const solPrice = prices.get(SOL_MINT)?.price ?? 0;
    const solAmt = lamports / 1e9;
    const usdcAmt = amounts.get(USDC_MINT) ?? 0;
    const usdcPrice = prices.get(USDC_MINT)?.price ?? 1;
    const holdings: Wallet["holdings"] = [];
    for (const [mint, amount] of amounts) {
      if (mint === USDC_MINT) continue; // cash is reported on its own
      const px = prices.get(mint);
      if (!px) continue;
      const usd = amount * px.price;
      if (!Number.isFinite(usd) || usd < 0.01) continue;
      const m = meta.get(mint) ?? {};
      const img = typeof m.image_url === "string" && m.image_url.startsWith("http") && !m.image_url.includes("missing") ? m.image_url : null;
      holdings.push({ mint, symbol: String(m.symbol ?? mint.slice(0, 4)), name: String(m.name ?? m.symbol ?? mint.slice(0, 6)), logo: img, amount, price: px.price, usd, change24h: px.ch });
    }
    holdings.sort((a, b) => b.usd - a.usd);
    const solUsd = solAmt * solPrice, usdcUsd = usdcAmt * usdcPrice;
    const total = solUsd + usdcUsd + holdings.reduce((s, h) => s + h.usd, 0);
    return { totalUsd: total, sol: { amount: solAmt, usd: solUsd }, usdc: { amount: usdcAmt, usd: usdcUsd }, holdings };
  });
}

// ---------------- Jupiter ----------------
const JUP = ["https://api.jup.ag/swap/v1", "https://lite-api.jup.ag/swap/v1"];

async function jup(path: string, init: RequestInit & { label: string }): Promise<any> {
  const key = process.env.JUPITER_API_KEY;
  let lastStatus = 0;
  for (const base of key ? [JUP[0]] : JUP) {
    const res = await fetch(base + path, {
      ...init,
      headers: { "user-agent": "wick-server", accept: "application/json", ...(init.method === "POST" ? { "content-type": "application/json" } : {}), ...(key ? { "x-api-key": key } : {}) },
      signal: AbortSignal.timeout(15_000),
    }).catch(() => null);
    if (!res) { lastStatus = 502; continue; }
    lastStatus = res.status;
    if (res.status === 401 || res.status === 403 || res.status === 429) continue;
    const text = await res.text();
    let body: any = null;
    try { body = JSON.parse(text); } catch {}
    if (!res.ok) throw new HttpError(res.status >= 500 ? 502 : 422, String(body?.error ?? body?.message ?? `Jupiter error ${res.status}`).slice(0, 300));
    return body;
  }
  if (lastStatus === 401 || lastStatus === 403 || lastStatus === 429)
    throw new HttpError(503, "Jupiter swap API rejected the keyless request; set JUPITER_API_KEY (free key from developers.jup.ag/portal)");
  throw new HttpError(502, "Jupiter unreachable");
}

export async function getQuote(inMint: string, outMint: string, amount: string, slippageBps: number) {
  if (!isMint(inMint) || !isMint(outMint)) throw new HttpError(400, "in and out must be mint addresses");
  if (!/^\d+$/.test(amount) || amount === "0") throw new HttpError(400, "amount must be a positive integer in raw units");
  const bps = Number.isFinite(slippageBps) ? Math.min(Math.max(Math.round(slippageBps), 1), 5000) : 100;
  const q = await cached(`quote:${inMint}:${outMint}:${amount}:${bps}`, 5_000, () =>
    jup(`/quote?inputMint=${inMint}&outputMint=${outMint}&amount=${amount}&slippageBps=${bps}&restrictIntermediateTokens=true`, { label: "Jupiter" }),
  );
  const [inDecimals, outDecimals] = await Promise.all([getDecimals(inMint), getDecimals(outMint)]);
  return {
    inAmount: String(q.inAmount), outAmount: String(q.outAmount), inDecimals, outDecimals,
    priceImpactPct: nz(q.priceImpactPct), route: String(q.routePlan?.[0]?.swapInfo?.label ?? "Jupiter"), raw: q,
  };
}

export async function buildSwap(quote: unknown, userPublicKey: string) {
  if (!quote || typeof quote !== "object") throw new HttpError(400, "quote is required");
  if (!isMint(userPublicKey)) throw new HttpError(400, "userPublicKey is invalid");
  const r = await jup("/swap", { label: "Jupiter", method: "POST", body: JSON.stringify({ quoteResponse: quote, userPublicKey, wrapAndUnwrapSol: true, dynamicComputeUnitLimit: true, prioritizationFeeLamports: "auto" }) });
  if (typeof r?.swapTransaction !== "string") throw new HttpError(502, "Jupiter returned no transaction");
  return { transaction: r.swapTransaction as string };
}
