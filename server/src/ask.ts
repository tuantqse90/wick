import { getBands, getToken, search, trending, lite, coinTokens, BANDS, type Token, type BandId } from "./cg";
import { getWallet } from "./chain";
import { HttpError, isMint } from "./lib";

export type Answer = { title: string; text: string; tokens: Token[]; source: "CoinGecko"; followups: string[] };

// ---------------- tool layer (shared by both brains) ----------------
const compact = (t: Token) => ({ mint: t.mint, symbol: t.symbol, name: t.name, price: t.price, change24h: Math.round(t.change24h * 10) / 10, marketCap: t.marketCap, volume24h: t.volume24h, ageHours: t.ageHours });

async function bandTokens(band?: string): Promise<Token[]> {
  const b = await getBands();
  return b.bands.filter((x) => !band || x.id === band).flatMap((x) => x.tokens);
}

async function resolve(q: string): Promise<Token | null> {
  q = q.trim().replace(/^\$/, "");
  if (!q) return null;
  if (isMint(q)) return (await search(q))[0] ?? null;
  const known = (await coinTokens().catch(() => [] as Token[])).find((t) => t.symbol.toLowerCase() === q.toLowerCase());
  if (known) return known;
  const r = await search(q).catch(() => []);
  return r.find((t) => t.symbol.toLowerCase() === q.toLowerCase()) ?? r[0] ?? null;
}

const tools = {
  async get_band(a: { band?: BandId }) { return (await bandTokens(a.band)).map(compact); },
  async get_trending() { return (await trending()).map(compact); },
  async search_token(a: { query: string }) { return (await search(String(a.query))).map(compact); },
  async get_token(a: { mint_or_symbol: string }) {
    const t = await resolve(String(a.mint_or_symbol));
    if (!t) return { error: "token not found" };
    const d = await getToken(t.mint);
    return { ...compact(lite(d.token)), liquidity: d.token.liquidity, holders: d.token.holders, check: d.check };
  },
  async get_wallet(a: { pubkey: string }) {
    const w = await getWallet(String(a.pubkey));
    return { totalUsd: w.totalUsd, sol: w.sol, usdc: w.usdc, holdings: w.holdings.slice(0, 12).map((h) => ({ mint: h.mint, symbol: h.symbol, usd: h.usd, change24h: h.change24h })) };
  },
};

// ---------------- brain (b): deterministic router ----------------
const usd = (n: number | null | undefined) => (n == null ? "n/a" : n >= 1e9 ? `$${(n / 1e9).toFixed(1)}B` : n >= 1e6 ? `$${(n / 1e6).toFixed(1)}M` : n >= 1e3 ? `$${(n / 1e3).toFixed(1)}K` : n >= 1 ? `$${n.toFixed(2)}` : `$${Number(n.toPrecision(3))}`);
const pct = (n: number) => `${n >= 0 ? "+" : ""}${n.toFixed(1)}%`;
const list = (ts: Token[], f: (t: Token) => string) => ts.map((t) => `${t.symbol} ${f(t)}`).join(", ");
const STOP = new Set(["is", "safe", "the", "a", "an", "of", "price", "what", "whats", "how", "much", "token", "coin", "to", "buy", "it", "legit", "risky", "rug", "scam", "check", "for", "on", "in", "me", "about", "tell", "this", "and", "sol", "usd", "now", "right", "current", "worth", "does", "look", "can", "i", "my"]);

function bandFrom(q: string): BandId | undefined {
  if (/\bmajors?\b|\blarge\b|\bbig\b|blue ?chip/.test(q)) return "majors";
  if (/\bmid\b|\bmid[- ]?cap/.test(q)) return "mid";
  if (/\bdeep\b|micro|tiny|under \$?1m|lowest/.test(q)) return "deep";
  if (/\btail\b|long[- ]?tail/.test(q)) return "tail";
  return undefined;
}

const HELP: Answer = {
  title: "What I can do", source: "CoinGecko",
  text: "I can show movers, losers, top volume or the newest tokens in a band, check if a token looks safe, give a price, or summarize your wallet.",
  tokens: [], followups: ["What is moving in the deep tail?", "Show the newest tokens"],
};

async function route(question: string, wallet?: string): Promise<Answer> {
  const q = question.toLowerCase();
  const band = bandFrom(q);
  const bandName = band ? BANDS.find((b) => b.id === band)!.name : "Solana";

  if (/what do i (hold|own)|my (wallet|holdings|portfolio|balance|bag)|do i (hold|own)/.test(q)) {
    if (!wallet) return { title: "Connect a wallet", text: "Connect a wallet first and I can summarize what you hold.", tokens: [], source: "CoinGecko", followups: ["What is moving in the tail?", "What is trending?"] };
    const w = await getWallet(wallet);
    const top = w.holdings.slice(0, 6);
    const toks: Token[] = top.map((h) => ({ mint: h.mint, symbol: h.symbol, name: h.name, logo: h.logo, price: h.price, change24h: h.change24h, marketCap: null, volume24h: null, ageHours: null, spark: [] }));
    return {
      title: "Your holdings", source: "CoinGecko", tokens: toks,
      text: top.length ? `Your wallet is worth ${usd(w.totalUsd)}, with ${w.sol.amount.toFixed(3)} SOL and ${top.length} other tokens. Largest is ${top[0].symbol} at ${usd(top[0].usd)}.` : `Your wallet is worth ${usd(w.totalUsd)} with ${w.sol.amount.toFixed(3)} SOL and no other tokens.`,
      followups: ["Is my biggest holding safe?", "What is moving in the tail?"],
    };
  }

  if (/safe|rug|scam|legit|risk|honeypot/.test(q)) {
    const mint = question.match(/[1-9A-HJ-NP-Za-km-z]{32,44}/)?.[0];
    const words = question.replace(/[?!.,]/g, " ").split(/\s+/).map((w) => w.replace(/^\$/, "")).filter((w) => w && !STOP.has(w.toLowerCase()));
    const t = mint ? await resolve(mint) : await firstResolved(words);
    if (!t) return { ...HELP, title: "Which token?", text: "Tell me a token symbol or paste its mint and I will run the safety checks." };
    const d = await getToken(t.mint);
    const c = d.check;
    const bits = [c.mintAuthority && `mint authority ${c.mintAuthority}`, c.freezeAuthority && `freeze authority ${c.freezeAuthority}`, c.top10Pct != null && `top 10 hold ${c.top10Pct.toFixed(0)}%`].filter(Boolean).join(", ");
    return {
      title: `${t.symbol} safety check`, source: "CoinGecko", tokens: [lite(d.token)],
      text: c.total ? `${t.symbol} passes ${c.clear} of ${c.total} checks${bits ? `: ${bits}` : ""}.${c.score != null ? ` GeckoTerminal score ${Math.round(c.score)}/100.` : ""}` : `There is not enough onchain data to run the checks on ${t.symbol}.`,
      followups: [`Price of ${t.symbol}`, "What is trending?"],
    };
  }

  if (/newest|\bnew\b|latest|fresh|just launched|recent/.test(q)) {
    const ts = (await bandTokens("deep")).filter((t) => t.ageHours != null).sort((a, b) => a.ageHours! - b.ageHours!).slice(0, 6);
    return { title: "Newest tokens", source: "CoinGecko", tokens: ts, text: ts.length ? `Newest active tokens: ${list(ts, (t) => `${t.ageHours! < 48 ? `${Math.round(t.ageHours!)}h` : `${Math.round(t.ageHours! / 24)}d`} old`)}.` : "No new tokens with real liquidity right now.", followups: ["Is the newest one safe?", "What is moving in the deep tail?"] };
  }

  if (/volume/.test(q)) {
    const ts = (await bandTokens(band)).sort((a, b) => (b.volume24h ?? 0) - (a.volume24h ?? 0)).slice(0, 6);
    return { title: `Top ${bandName} volume`, source: "CoinGecko", tokens: ts, text: `Highest 24h volume in ${bandName}: ${list(ts, (t) => usd(t.volume24h))}.`, followups: ["What is moving in the tail?", "Show the newest tokens"] };
  }

  if (/lose|loser|dump|drop|down|worst|fall|crash|red/.test(q)) {
    const ts = (await bandTokens(band)).sort((a, b) => a.change24h - b.change24h).slice(0, 6);
    return { title: `${bandName} losers`, source: "CoinGecko", tokens: ts, text: `Biggest 24h drops in ${bandName}: ${list(ts, (t) => pct(t.change24h))}.`, followups: ["What is moving up?", "Top volume in the tail"] };
  }

  if (/gain|mov(e|ing|ers)|pump|\bup\b|best|winner|top|green|hot/.test(q) && !/trending/.test(q)) {
    const ts = (await bandTokens(band)).sort((a, b) => b.change24h - a.change24h).slice(0, 6);
    return { title: `${bandName} movers`, source: "CoinGecko", tokens: ts, text: `Top 24h gainers in ${bandName}: ${list(ts, (t) => pct(t.change24h))}.`, followups: ["Show the biggest losers", "Top volume in the deep tail"] };
  }

  if (/trending|popular/.test(q)) {
    const ts = (await trending()).slice(0, 6);
    return { title: "Trending now", source: "CoinGecko", tokens: ts, text: `Trending on Solana right now: ${list(ts, (t) => pct(t.change24h))}.`, followups: ["Is the top one safe?", "What is moving in the tail?"] };
  }

  if (/price|how much|worth|cost/.test(q)) {
    const mint = question.match(/[1-9A-HJ-NP-Za-km-z]{32,44}/)?.[0];
    const words = question.replace(/[?!.,]/g, " ").split(/\s+/).map((w) => w.replace(/^\$/, "")).filter((w) => w && !STOP.has(w.toLowerCase()));
    const t = mint ? await resolve(mint) : await firstResolved(words.length ? words : /\bsol\b/i.test(question) ? ["SOL"] : []);
    if (t) return { title: `${t.symbol} price`, source: "CoinGecko", tokens: [t], text: `${t.symbol} is at ${usd(t.price)}, ${pct(t.change24h)} over 24h${t.marketCap ? ` with a ${usd(t.marketCap)} market cap` : ""}.`, followups: [`Is ${t.symbol} safe?`, "What is trending?"] };
  }

  // last chance: a bare symbol or mint
  const bare = question.replace(/[?!.,]/g, " ").trim().split(/\s+/);
  if (bare.length <= 2) {
    const t = await firstResolved(bare.map((w) => w.replace(/^\$/, "")));
    if (t) return { title: `${t.symbol} price`, source: "CoinGecko", tokens: [t], text: `${t.symbol} is at ${usd(t.price)}, ${pct(t.change24h)} over 24h.`, followups: [`Is ${t.symbol} safe?`, "What is trending?"] };
  }
  return HELP;
}

async function firstResolved(words: string[]): Promise<Token | null> {
  for (const w of words.slice(0, 3)) {
    const t = await resolve(w).catch(() => null);
    if (t) return t;
  }
  return null;
}

// ---------------- brain (a): Anthropic tool use ----------------
const TOOL_DEFS = [
  { name: "get_band", description: "Tokens in a market-cap band sorted by 24h change. Bands: majors (>$100M), mid ($10M-100M), tail ($1M-10M), deep (<$1M). Omit band for all.", input_schema: { type: "object", properties: { band: { type: "string", enum: ["majors", "mid", "tail", "deep"] } } } },
  { name: "get_trending", description: "Trending Solana tokens right now.", input_schema: { type: "object", properties: {} } },
  { name: "search_token", description: "Search Solana tokens by name, symbol or mint.", input_schema: { type: "object", properties: { query: { type: "string" } }, required: ["query"] } },
  { name: "get_token", description: "Details and safety checks for one token (symbol or mint).", input_schema: { type: "object", properties: { mint_or_symbol: { type: "string" } }, required: ["mint_or_symbol"] } },
  { name: "get_wallet", description: "Holdings of a Solana wallet.", input_schema: { type: "object", properties: { pubkey: { type: "string" } }, required: ["pubkey"] } },
];
const SYSTEM = "You are Wick, a concise assistant inside a Solana long-tail token trading app. Data comes only from CoinGecko via tools; never invent numbers. Use tools to answer. Plain text, no markdown.";
const FINAL = 'Now answer. Reply with ONLY a JSON object: {"title": string (max 5 words), "text": string (one or two short plain sentences, no markdown), "tokenMints": string[] (0 to 6 mints from tool results), "followups": string[] (exactly 2 short suggestions)}.';

async function anthropicCall(body: unknown): Promise<any> {
  const res = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "content-type": "application/json", "x-api-key": process.env.ANTHROPIC_API_KEY!, "anthropic-version": "2023-06-01", "user-agent": "wick-server" },
    body: JSON.stringify(body), signal: AbortSignal.timeout(40_000),
  });
  if (!res.ok) throw new Error(`anthropic ${res.status}`);
  return res.json();
}

async function claudeBrain(question: string, wallet?: string): Promise<Answer> {
  const model = process.env.ASK_MODEL || "claude-sonnet-5-5";
  const seen = new Map<string, Token>();
  const remember = (r: any) => {
    const walk = (x: any) => {
      if (Array.isArray(x)) x.forEach(walk);
      else if (x && typeof x === "object") { if (typeof x.mint === "string" && typeof x.symbol === "string") seen.set(x.mint, x as Token); Object.values(x).forEach(walk); }
    };
    walk(r);
  };
  const messages: any[] = [{ role: "user", content: wallet ? `${question}\n\n(User wallet: ${wallet})` : question }];
  for (let round = 0; round < 4; round++) {
    const r = await anthropicCall({ model, max_tokens: 1024, system: SYSTEM, tools: TOOL_DEFS, messages });
    if (r.stop_reason !== "tool_use") break;
    messages.push({ role: "assistant", content: r.content });
    const results = await Promise.all(
      (r.content as any[]).filter((b) => b.type === "tool_use").map(async (b) => {
        let out: unknown;
        try { out = await (tools as any)[b.name](b.input ?? {}); } catch (e) { out = { error: e instanceof HttpError ? e.message : "tool failed" }; }
        remember(out);
        return { type: "tool_result", tool_use_id: b.id, content: JSON.stringify(out).slice(0, 12000) };
      }),
    );
    messages.push({ role: "user", content: results });
  }
  // force the final JSON answer: no tools, instruction as last user turn
  const last = messages[messages.length - 1];
  if (last.role === "user" && Array.isArray(last.content)) last.content.push({ type: "text", text: FINAL });
  else messages.push({ role: "user", content: FINAL });
  const f = await anthropicCall({ model, max_tokens: 800, system: SYSTEM, messages, tools: TOOL_DEFS, tool_choice: { type: "none" } });
  const txt: string = (f.content as any[]).filter((b) => b.type === "text").map((b) => b.text).join("");
  const j = JSON.parse(txt.slice(txt.indexOf("{"), txt.lastIndexOf("}") + 1));
  const toks = (Array.isArray(j.tokenMints) ? j.tokenMints : []).map((m: string) => seen.get(m)).filter(Boolean).slice(0, 6) as Token[];
  const words = String(j.title ?? "Answer").split(/\s+/).slice(0, 5).join(" ");
  return {
    title: words, text: String(j.text ?? "").replace(/[*_`#]/g, "").slice(0, 400), tokens: toks.map((t) => ({ mint: t.mint, symbol: t.symbol, name: t.name, logo: t.logo ?? null, price: t.price, change24h: t.change24h, marketCap: t.marketCap ?? null, volume24h: t.volume24h ?? null, ageHours: t.ageHours ?? null, spark: t.spark ?? [] })),
    source: "CoinGecko", followups: (Array.isArray(j.followups) ? j.followups : []).map(String).slice(0, 2),
  };
}

export async function ask(question: string, wallet?: string): Promise<Answer> {
  if (process.env.ANTHROPIC_API_KEY) {
    try {
      const a = await claudeBrain(question, wallet);
      if (a.text) {
        if (a.followups.length < 2) a.followups = [...a.followups, "What is trending?", "What is moving in the tail?"].slice(0, 2);
        return a;
      }
    } catch {
      /* fall through to the deterministic router */
    }
  }
  return route(question, wallet);
}
