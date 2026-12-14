import { cached, fetchJson, HttpError, TTL, num, nz, pmap, SOL_MINT, USDC_MINT, isMint } from "./lib";
import { getAuthorities } from "./chain";

export type Token = {
  mint: string; symbol: string; name: string; logo: string | null; price: number; change24h: number;
  marketCap: number | null; volume24h: number | null; ageHours: number | null; spark: number[];
};

const CG = "https://pro-api.coingecko.com/api/v3";
const key = () => process.env.COINGECKO_API_KEY ?? "";
const cgHeader = () => (process.env.COINGECKO_PLAN === "demo" ? "x-cg-demo-api-key" : "x-cg-pro-api-key");

export async function cg(path: string): Promise<any> {
  if (!key()) throw new HttpError(503, "CoinGecko API key is not configured");
  return fetchJson(CG + path, { label: "CoinGecko", headers: { [cgHeader()]: key() } });
}

const logoOf = (u: any): string | null => (typeof u === "string" && u.startsWith("http") && !u.includes("missing") ? u : null);
const hoursSince = (iso: any) => {
  const t = Date.parse(iso);
  return Number.isFinite(t) ? Math.max(0, Math.round(((Date.now() - t) / 3600_000) * 10) / 10) : null;
};

// ---------- spark (24 hourly closes of the top pool) ----------
export async function sparkForPool(pool: string, token?: string): Promise<number[]> {
  return cached(`spark:${pool}`, TTL.spark, async () => {
    try {
      const d = await cg(`/onchain/networks/solana/pools/${pool}/ohlcv/hour?aggregate=1&limit=24&currency=usd${token ? `&token=${token}` : ""}`);
      const list: number[][] = d?.data?.attributes?.ohlcv_list ?? [];
      return list.map((c) => num(c[4])).filter((x): x is number => x !== null).reverse();
    } catch {
      return [] as number[];
    }
  });
}

// ---------- coin list (id -> solana mint) ----------
async function mintMap(): Promise<Map<string, string>> {
  return cached("coinlist", 6 * TTL.long, async () => {
    const list: any[] = await cg("/coins/list?include_platform=true");
    const m = new Map<string, string>();
    for (const c of list) {
      const a = c.platforms?.solana;
      if (typeof a === "string" && isMint(a)) m.set(c.id, a);
    }
    m.set("solana", SOL_MINT);
    return m;
  });
}

const STABLE_SYMS = new Set(["usdt", "usdc", "usds", "usde", "dai", "pyusd", "fdusd", "usd1", "usdy", "usdg", "usdh", "usdv", "eurc", "usdp", "tusd", "susde", "cusd", "ausd", "usdgo", "usx", "usdu", "usdai", "usyc", "ustb", "ousg", "usdtb", "jaaa", "jtrsy", "prime", "paxg", "xaut", "solvbtc", "fbtc", "cbbtc", "wbtc", "lbtc", "tbtc", "weth", "buidl", "benji", "ultra", "acred", "vbill", "syrupusdc"]);
const NOISE = /\b(wrapped|staked|liquid|bridged|restaked|stablecoin|tokenized|synthetic)\b|(^|\W)(w?sol)(\W|$).*staking|jito\s?sol|msol|bsol|jupsol|inf\b|\busd\b|usd[ct]?\b|treasury|treasuries|tokenized|\bfund\b|\bgold\b|\bbtc\b|bitcoin|credit|yield|wormhole|portal|\bwbtc\b|\bweth\b|\bwsol\b/i;
function isNoise(c: any): boolean {
  if (c.id === "solana") return false;
  const sym = String(c.symbol).toLowerCase();
  if (STABLE_SYMS.has(sym)) return true;
  const name = `${c.name} ${c.id}`;
  if (NOISE.test(name)) return true;
  if (/^(w|j|m|b|v|st|h|d|i)?sol$/.test(sym) || /^(jito|marinade|blaze|jupiter|sanctum|helius|drift|bybit|binance|coinbase|okx|lido|kraken)[\w-]*staked/i.test(name)) return true;
  return false;
}

async function markets(category: string, page: number): Promise<any[]> {
  return cached(`mk:${category}:${page}`, TTL.markets, async () =>
    cg(`/coins/markets?vs_currency=usd&category=${category}&order=market_cap_desc&per_page=250&page=${page}&sparkline=true&price_change_percentage=24h`),
  );
}

function fromCoin(c: any, mint: string): Token {
  const sp: any[] = c.sparkline_in_7d?.price ?? [];
  const spark = sp.slice(-24).map(num).filter((x): x is number => x !== null);
  return {
    mint, symbol: String(c.symbol).toUpperCase(), name: c.name, logo: logoOf(c.image),
    price: nz(c.current_price), change24h: nz(c.price_change_percentage_24h),
    marketCap: num(c.market_cap) || num(c.fully_diluted_valuation), volume24h: num(c.total_volume), ageHours: null, spark,
  };
}

export async function coinTokens(): Promise<Token[]> {
  const [ids, ...pages] = await Promise.all([
    mintMap(),
    ...["solana-ecosystem", "solana-meme-coins"].flatMap((c) => [1, 2, 3].map((p) => markets(c, p).catch(() => [] as any[]))),
    cached("mk:sol", TTL.markets, () => cg(`/coins/markets?vs_currency=usd&ids=solana&sparkline=true&price_change_percentage=24h`)).catch(() => [] as any[]),
  ]);
  const seen = new Set<string>();
  const out: Token[] = [];
  for (const c of (pages as any[][]).flat()) {
    const mint = ids.get(c.id);
    if (!mint || seen.has(mint) || isNoise(c) || !num(c.current_price)) continue;
    seen.add(mint);
    out.push(fromCoin(c, mint));
  }
  return out;
}

// ---------- onchain pools -> Token ----------
export function poolToToken(p: any, inc: Map<string, any>): { token: Token; pool: string; liq: number; fdv: number | null; vol: number } | null {
  const a = p.attributes ?? {};
  const baseId = String(p.relationships?.base_token?.data?.id ?? "");
  const mint = baseId.replace(/^solana_/, "");
  if (!mint) return null;
  const bt = inc.get(baseId)?.attributes ?? {};
  const price = num(a.base_token_price_usd);
  if (price === null) return null;
  const name = String(a.name ?? "").split(" / ")[0];
  const mcap = num(a.market_cap_usd) || num(a.fdv_usd);
  return {
    token: {
      mint, symbol: String(bt.symbol ?? name ?? "?"), name: String(bt.name ?? name ?? "?"), logo: logoOf(bt.image_url),
      price, change24h: nz(a.price_change_percentage?.h24), marketCap: mcap,
      volume24h: num(a.volume_usd?.h24), ageHours: hoursSince(a.pool_created_at), spark: [],
    },
    pool: String(a.address ?? p.id.replace(/^solana_/, "")), liq: nz(a.reserve_in_usd), fdv: num(a.fdv_usd), vol: nz(a.volume_usd?.h24),
  };
}
export const includedMap = (d: any) => new Map<string, any>((d?.included ?? []).map((i: any) => [i.id, i]));

type PoolTok = NonNullable<ReturnType<typeof poolToToken>>;
function dedupe(list: PoolTok[]): PoolTok[] {
  const m = new Map<string, PoolTok>();
  for (const x of list) {
    const cur = m.get(x.token.mint);
    if (!cur || x.liq > cur.liq) m.set(x.token.mint, x);
  }
  return [...m.values()];
}
const QUOTE_MINTS = new Set([SOL_MINT, USDC_MINT]);

async function withSparks(list: PoolTok[]): Promise<Token[]> {
  return pmap(list, 8, async (x) => ({ ...x.token, spark: await sparkForPool(x.pool, x.token.mint) }));
}

export async function deepTokens(): Promise<Token[]> {
  const base = "include=base_token&networks=solana&reserve_in_usd_min=10000&h24_volume_usd_min=50000&tx_count_h24_min=100&fdv_usd_max=1000000";
  const res = await Promise.all([
    cached("deep:vol", TTL.markets, () => cg(`/onchain/pools/megafilter?${base}&sort=h24_volume_usd_desc&page=1`)).catch(() => null),
    cached("deep:vol2", TTL.markets, () => cg(`/onchain/pools/megafilter?${base}&sort=h24_volume_usd_desc&page=2`)).catch(() => null),
    cached("deep:new", TTL.markets, () => cg(`/onchain/pools/megafilter?${base}&sort=pool_created_at_desc&page=1`)).catch(() => null),
    cached("deep:trend", TTL.markets, () => cg(`/onchain/networks/solana/trending_pools?include=base_token&duration=24h`)).catch(() => null),
    cached("deep:newpools", TTL.markets, () => cg(`/onchain/networks/solana/new_pools?include=base_token`)).catch(() => null),
  ]);
  if (res.every((r) => !r)) throw new HttpError(502, "CoinGecko onchain unavailable");
  const all: PoolTok[] = [];
  for (const d of res) {
    if (!d?.data) continue;
    const inc = includedMap(d);
    for (const p of d.data) {
      const x = poolToToken(p, inc);
      if (!x || QUOTE_MINTS.has(x.token.mint)) continue;
      if (x.liq < 10_000 || x.vol < 50_000) continue;
      if ((x.token.marketCap ?? 0) >= 1_000_000 || !x.token.marketCap) continue;
      all.push(x);
    }
  }
  const top = dedupe(all).sort((a, b) => b.vol - a.vol).slice(0, 30);
  const toks = await withSparks(top);
  return toks.sort((a, b) => b.change24h - a.change24h).slice(0, 25);
}

// ---------- bands ----------
export const BANDS = [
  { id: "majors", name: "Majors", range: "Over $100M" },
  { id: "mid", name: "Mid", range: "$10M to $100M" },
  { id: "tail", name: "Tail", range: "$1M to $10M" },
  { id: "deep", name: "Deep", range: "Under $1M" },
] as const;
export type BandId = (typeof BANDS)[number]["id"];
export type Bands = { updatedAt: string; bands: { id: BandId; name: string; range: string; tokens: Token[] }[] };

export async function getBands(): Promise<Bands> {
  return cached("bands", TTL.markets, async () => {
    const [coins, deep] = await Promise.all([coinTokens(), deepTokens().catch(() => [] as Token[])]);
    const inRange = (lo: number, hi: number) => coins.filter((t) => (t.marketCap ?? 0) >= lo && (t.marketCap ?? 0) < hi);
    const pick = (list: Token[], by: "mc" | "vol") =>
      list
        .sort((a, b) => (by === "mc" ? (b.marketCap ?? 0) - (a.marketCap ?? 0) : (b.volume24h ?? 0) - (a.volume24h ?? 0)))
        .filter((t) => by === "mc" || (t.volume24h ?? 0) > 0)
        .slice(0, 25)
        .sort((a, b) => b.change24h - a.change24h);
    const tokens: Record<BandId, Token[]> = {
      majors: pick(inRange(100e6, Infinity), "mc"),
      mid: pick(inRange(10e6, 100e6), "vol"),
      tail: pick(inRange(1e6, 10e6), "vol"),
      deep,
    };
    if (!tokens.majors.length && !tokens.mid.length && !tokens.tail.length && !deep.length) throw new HttpError(502, "CoinGecko returned no data");
    return { updatedAt: new Date().toISOString(), bands: BANDS.map((b) => ({ ...b, tokens: tokens[b.id] })) };
  });
}

// ---------- token detail ----------
export type Detail = {
  token: Token & { liquidity: number | null; holders: number | null; fdv: number | null; pool: string | null };
  check: { score: number | null; mintAuthority: "closed" | "open" | null; freezeAuthority: "closed" | "open" | null; launch: string | null; top10Pct: number | null; liquidity: number | null; ageHours: number | null; buys24h: number | null; sells24h: number | null; clear: number; total: number };
  trades: { side: "buy" | "sell"; usd: number; ts: number }[];
};

async function topPool(mint: string): Promise<{ pool: any; inc: Map<string, any> } | null> {
  const d = await cached(`pools:${mint}`, TTL.token, () => cg(`/onchain/networks/solana/tokens/${mint}/pools?page=1&include=base_token`));
  const pools: any[] = d?.data ?? [];
  if (!pools.length) return null;
  const best = pools.reduce((a, b) => (nz(b.attributes?.reserve_in_usd) > nz(a.attributes?.reserve_in_usd) ? b : a));
  return { pool: best, inc: includedMap(d) };
}

const auth = (v: any): "closed" | "open" | null => (v === "no" ? "closed" : v === "yes" ? "open" : null);

export async function getToken(mint: string): Promise<Detail> {
  if (!isMint(mint)) throw new HttpError(400, "invalid mint");
  return cached(`token:${mint}`, TTL.token, async () => {
    const [tk, info, tp] = await Promise.all([
      cached(`tk:${mint}`, TTL.token, () => cg(`/onchain/networks/solana/tokens/${mint}`)).catch((e) => { if (e instanceof HttpError && e.status === 404) return null; throw e; }),
      cached(`info:${mint}`, TTL.token, () => cg(`/onchain/networks/solana/tokens/${mint}/info`)).catch(() => null),
      topPool(mint).catch((e) => { if (e instanceof HttpError && e.status === 404) return null; throw e; }),
    ]);
    if (!tk && !tp) throw new HttpError(404, "token not found");
    const ta = tk?.data?.attributes ?? {};
    const ia = info?.data?.attributes ?? {};
    const pa = tp?.pool?.attributes ?? {};
    const poolAddr: string | null = pa.address ?? null;
    const [spark, tradesRaw] = await Promise.all([
      poolAddr ? sparkForPool(poolAddr, mint) : Promise.resolve([] as number[]),
      poolAddr ? cached(`trades:${poolAddr}`, TTL.ohlcv, () => cg(`/onchain/networks/solana/pools/${poolAddr}/trades`)).catch(() => null) : Promise.resolve(null),
    ]);
    const price = num(ta.price_usd) ?? num(pa.base_token_price_usd) ?? 0;
    const fdv = num(ta.fdv_usd) ?? num(pa.fdv_usd);
    const mcap = num(ta.market_cap_usd) ?? num(pa.market_cap_usd) ?? fdv;
    const holdersObj = ia.holders ?? null;
    const top10 = num(holdersObj?.distribution_percentage?.top_10);
    let mintA = auth(ia.mint_authority), freezeA = auth(ia.freeze_authority);
    // CoinGecko leaves these empty for some tokens; the mint account itself always knows.
    if (mintA === null || freezeA === null) {
      const onchain = await getAuthorities(mint).catch(() => null);
      if (onchain) { mintA = mintA ?? onchain.mint; freezeA = freezeA ?? onchain.freeze; }
    }
    const lp = ia.launchpad_details;
    let launch: string | null = null;
    let launchOk: boolean | null = null;
    if (lp && typeof lp === "object") {
      if (lp.completed) { launch = "Graduated"; launchOk = true; }
      else { const g = num(lp.graduation_percentage); launch = g !== null ? `Bonding ${Math.round(g)}%` : "Bonding"; launchOk = false; }
    } else if (info) launchOk = true; // known, not a launchpad token
    // Three more signals from the token's main pool: how much can be sold into, how long it has traded,
    // and which way the last day's trades leaned. The thresholds are rules of thumb, stated in the README.
    const liq = num(ta.total_reserve_in_usd) ?? num(pa.reserve_in_usd);
    const age = hoursSince(pa.pool_created_at);
    const buys = num(pa.transactions?.h24?.buys), sells = num(pa.transactions?.h24?.sells);
    const pressureOk = buys === null || sells === null || buys + sells < 20 ? null : sells / (buys + sells) <= 0.6;
    const checks: (boolean | null)[] = [
      mintA === null ? null : mintA === "closed", freezeA === null ? null : freezeA === "closed", launchOk, top10 === null ? null : top10 < 30,
      liq === null ? null : liq >= 25_000, age === null ? null : age >= 72, pressureOk,
    ];
    const known = checks.filter((c) => c !== null) as boolean[];
    const bt = tp?.inc.get(`solana_${mint}`)?.attributes ?? {};
    const trades = ((tradesRaw?.data ?? []) as any[]).slice(0, 20).map((t) => {
      const x = t.attributes ?? {};
      const usd = num(x.volume_in_usd);
      const ts = Math.floor(Date.parse(x.block_timestamp) / 1000);
      if (usd === null || !Number.isFinite(ts) || (x.kind !== "buy" && x.kind !== "sell")) return null;
      return { side: x.kind as "buy" | "sell", usd, ts };
    }).filter((x): x is { side: "buy" | "sell"; usd: number; ts: number } => x !== null);
    const detail: Detail = {
      token: {
        mint, symbol: String(ta.symbol ?? ia.symbol ?? bt.symbol ?? "?"), name: String(ta.name ?? ia.name ?? bt.name ?? "?"),
        logo: logoOf(ta.image_url) ?? logoOf(ia.image_url) ?? logoOf(bt.image_url),
        price, change24h: nz(pa.price_change_percentage?.h24), marketCap: mcap, volume24h: num(ta.volume_usd?.h24) ?? num(pa.volume_usd?.h24),
        ageHours: age, spark,
        liquidity: liq, holders: num(holdersObj?.count), fdv, pool: poolAddr,
      },
      check: { score: num(ia.gt_score) === null ? null : Math.round(num(ia.gt_score)! * 10) / 10, mintAuthority: mintA, freezeAuthority: freezeA, launch, top10Pct: top10, liquidity: liq, ageHours: age, buys24h: buys, sells24h: sells, clear: known.filter(Boolean).length, total: known.length },
      trades,
    };
    return detail;
  });
}

export const lite = (d: Detail["token"]): Token => ({ mint: d.mint, symbol: d.symbol, name: d.name, logo: d.logo, price: d.price, change24h: d.change24h, marketCap: d.marketCap, volume24h: d.volume24h, ageHours: d.ageHours, spark: d.spark });

// ---------- ohlcv ----------
const TF: Record<string, [string, number]> = { "15m": ["minute", 15], "1h": ["hour", 1], "4h": ["hour", 4], "1d": ["day", 1] };
export async function getOhlcv(mint: string, tf: string) {
  const spec = TF[tf];
  if (!spec) throw new HttpError(400, "tf must be one of 15m, 1h, 4h, 1d");
  if (!isMint(mint)) throw new HttpError(400, "invalid mint");
  const tp = await topPool(mint).catch((e) => { if (e instanceof HttpError && e.status === 404) return null; throw e; });
  if (!tp) throw new HttpError(404, "no pool found for token");
  const pool = tp.pool.attributes.address;
  const d = await cached(`ohlcv:${pool}:${mint}:${tf}`, TTL.ohlcv, () =>
    cg(`/onchain/networks/solana/pools/${pool}/ohlcv/${spec[0]}?aggregate=${spec[1]}&limit=60&currency=usd&token=${mint}`),
  );
  const list: any[] = d?.data?.attributes?.ohlcv_list ?? [];
  const candles = list
    .map((c) => c.map(num))
    .filter((c) => c.length >= 6 && c.every((x: number | null) => x !== null))
    .sort((a, b) => a[0] - b[0])
    .slice(-60);
  return { tf, candles };
}

// ---------- search / trending ----------
export async function search(q: string): Promise<Token[]> {
  q = q.trim();
  if (!q) return [];
  if (isMint(q)) {
    try { return [lite((await getToken(q)).token)]; } catch (e) { if (e instanceof HttpError && e.status === 404) return []; throw e; }
  }
  const d = await cached(`search:${q.toLowerCase()}`, TTL.token, () => cg(`/onchain/search/pools?query=${encodeURIComponent(q)}&network=solana&include=base_token&page=1`));
  const inc = includedMap(d);
  const list = dedupe(((d?.data ?? []) as any[]).map((p) => poolToToken(p, inc)).filter((x): x is PoolTok => !!x && !QUOTE_MINTS.has(x.token.mint) && x.liq > 0))
    .sort((a, b) => b.liq - a.liq).slice(0, 12);
  const out = await withSparks(list);
  // CoinGecko-listed coins first: they are the real tokens, onchain search also surfaces lookalikes
  const ql = q.toLowerCase();
  const listed = (await coinTokens().catch(() => [] as Token[]))
    .filter((x) => x.symbol.toLowerCase() === ql || x.name.toLowerCase().includes(ql) || (ql === "sol" && x.mint === SOL_MINT))
    .sort((a, b) => Number(b.symbol.toLowerCase() === ql) - Number(a.symbol.toLowerCase() === ql) || (b.marketCap ?? 0) - (a.marketCap ?? 0))
    .slice(0, 6);
  const seen = new Set(listed.map((x) => x.mint));
  return [...listed, ...out.filter((x) => !seen.has(x.mint))].slice(0, 12);
}

export async function trending(): Promise<Token[]> {
  const d = await cached("trending", TTL.markets, () => cg(`/onchain/networks/solana/trending_pools?include=base_token&duration=24h&page=1`));
  const inc = includedMap(d);
  const all = ((d?.data ?? []) as any[]).map((p) => poolToToken(p, inc)).filter((x): x is PoolTok => !!x && !QUOTE_MINTS.has(x.token.mint));
  const good = dedupe(all.filter((x) => x.liq >= 5_000 && x.vol >= 10_000));
  const rest = dedupe(all).filter((x) => !good.includes(x));
  const pick = [...good, ...rest].slice(0, 12);
  return withSparks(pick);
}
