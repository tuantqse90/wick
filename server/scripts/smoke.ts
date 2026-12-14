const BASE = process.env.BASE ?? "http://localhost:7733";
const USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const SOL = "So11111111111111111111111111111111111111112";
const THROWAWAY = "11111111111111111111111111111111";
const REAL_WALLET = process.env.WALLET ?? "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"; // public, well-known wallet

let failed = 0;
const isNum = (x: any) => typeof x === "number" && Number.isFinite(x);
const isNumOrNull = (x: any) => x === null || isNum(x);
const strOrNull = (x: any) => x === null || typeof x === "string";

function checkToken(t: any, where: string): string[] {
  const e: string[] = [];
  if (!t || typeof t !== "object") return [`${where}: not an object`];
  for (const k of ["mint", "symbol", "name"]) if (typeof t[k] !== "string" || !t[k]) e.push(`${where}.${k}`);
  if (!strOrNull(t.logo) || t.logo === undefined) e.push(`${where}.logo`);
  if (!isNum(t.price)) e.push(`${where}.price`);
  if (!isNum(t.change24h)) e.push(`${where}.change24h`);
  for (const k of ["marketCap", "volume24h", "ageHours"]) if (!isNumOrNull(t[k]) || t[k] === undefined) e.push(`${where}.${k}`);
  if (!Array.isArray(t.spark) || !t.spark.every(isNum)) e.push(`${where}.spark`);
  return e;
}

async function call(method: string, path: string, body?: unknown) {
  const t0 = performance.now();
  const res = await fetch(BASE + path, { method, headers: body ? { "content-type": "application/json" } : {}, body: body ? JSON.stringify(body) : undefined });
  const json: any = await res.json().catch(() => null);
  return { status: res.status, json, ms: Math.round(performance.now() - t0) };
}

async function run(name: string, f: () => Promise<{ errs: string[]; note?: string; ms: number }>) {
  try {
    const { errs, note, ms } = await f();
    if (errs.length) failed++;
    console.log(`${errs.length ? "FAIL" : "PASS"}  ${name.padEnd(28)} ${String(ms).padStart(5)}ms  ${errs.length ? errs.join("; ") : note ?? ""}`);
  } catch (e: any) {
    failed++;
    console.log(`FAIL  ${name.padEnd(28)} exception ${e?.message}`);
  }
}

let tailMint = "";
let quote: any = null;

await run("GET /health", async () => {
  const r = await call("GET", "/health");
  return { errs: r.json?.ok === true ? [] : ["ok!=true"], ms: r.ms };
});

await run("GET /v1/bands", async () => {
  const r = await call("GET", "/v1/bands");
  const e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  if (isNaN(Date.parse(r.json.updatedAt))) e.push("updatedAt");
  const ids = r.json.bands?.map((b: any) => b.id).join(",");
  if (ids !== "majors,mid,tail,deep") e.push(`band ids ${ids}`);
  const counts: string[] = [];
  for (const b of r.json.bands ?? []) {
    counts.push(`${b.id}=${b.tokens.length}`);
    if (b.tokens.length < 12 || b.tokens.length > 25) e.push(`${b.id} has ${b.tokens.length} tokens`);
    b.tokens.forEach((t: any, i: number) => { if (i < 3) e.push(...checkToken(t, `${b.id}[${i}]`)); });
    for (let i = 1; i < b.tokens.length; i++) if (b.tokens[i].change24h > b.tokens[i - 1].change24h) { e.push(`${b.id} not sorted`); break; }
    if (typeof b.name !== "string" || typeof b.range !== "string") e.push(`${b.id} name/range`);
  }
  tailMint = r.json.bands?.find((b: any) => b.id === "tail")?.tokens?.[0]?.mint ?? "";
  return { errs: e, note: counts.join(" "), ms: r.ms };
});

await run("GET /v1/token/:mint", async () => {
  const r = await call("GET", `/v1/token/${tailMint}`);
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  const { token: t, check: c, trades } = r.json;
  const e = checkToken(t, "token");
  for (const k of ["liquidity", "holders", "fdv"]) if (!isNumOrNull(t[k]) || t[k] === undefined) e.push(`token.${k}`);
  if (!strOrNull(t.pool) || t.pool === undefined) e.push("token.pool");
  if (!isNumOrNull(c?.score) || !isNumOrNull(c?.top10Pct) || !isNum(c?.clear) || !isNum(c?.total)) e.push("check numbers");
  for (const k of ["mintAuthority", "freezeAuthority"]) if (![null, "open", "closed"].includes(c?.[k])) e.push(`check.${k}`);
  if (!strOrNull(c?.launch) || c?.launch === undefined) e.push("check.launch");
  for (const k of ["liquidity", "ageHours", "buys24h", "sells24h"]) if (!isNumOrNull(c?.[k]) || c?.[k] === undefined) e.push(`check.${k}`);
  if (c?.total > 7 || c?.clear > c?.total) e.push("check totals");
  if (c.clear > c.total) e.push("clear>total");
  if (!Array.isArray(trades) || trades.length === 0 || trades.length > 20) e.push(`trades len ${trades?.length}`);
  else if (!trades.every((x: any) => ["buy", "sell"].includes(x.side) && isNum(x.usd) && isNum(x.ts))) e.push("trade shape");
  return { errs: e, note: `${t.symbol} check ${c.clear}/${c.total} trades ${trades.length}`, ms: r.ms };
});

await run("GET /v1/token/:mint/ohlcv", async () => {
  const e: string[] = [];
  let ms = 0, note = "";
  for (const tf of ["15m", "1h", "4h", "1d"]) {
    const r = await call("GET", `/v1/token/${tailMint}/ohlcv?tf=${tf}`);
    ms += r.ms;
    if (r.status !== 200) { e.push(`${tf} status ${r.status} ${r.json?.error}`); continue; }
    const cs = r.json.candles;
    if (r.json.tf !== tf) e.push(`${tf} tf echo`);
    if (!Array.isArray(cs) || cs.length === 0 || cs.length > 60) e.push(`${tf} len ${cs?.length}`);
    else if (!cs.every((c: any) => Array.isArray(c) && c.length === 6 && c.every(isNum))) e.push(`${tf} candle shape`);
    else if (cs.some((c: any, i: number) => i && c[0] <= cs[i - 1][0])) e.push(`${tf} not oldest first`);
    else note += `${tf}:${cs.length} `;
  }
  const bad = await call("GET", `/v1/token/${tailMint}/ohlcv?tf=2w`);
  if (bad.status !== 400) e.push("bad tf not 400");
  return { errs: e, note, ms };
});

await run("GET /v1/search (symbol)", async () => {
  const r = await call("GET", "/v1/search?q=bonk");
  const e = r.status === 200 ? [] : [`status ${r.status}`];
  if (!Array.isArray(r.json?.tokens) || !r.json.tokens.length || r.json.tokens.length > 12) e.push("tokens len");
  else r.json.tokens.slice(0, 3).forEach((t: any, i: number) => e.push(...checkToken(t, `t[${i}]`)));
  return { errs: e, note: `${r.json?.tokens?.length} results, first ${r.json?.tokens?.[0]?.symbol}`, ms: r.ms };
});

await run("GET /v1/search (mint)", async () => {
  const r = await call("GET", `/v1/search?q=${tailMint}`);
  const e = r.status === 200 && r.json?.tokens?.[0]?.mint === tailMint ? [] : [`status ${r.status} / wrong token`];
  return { errs: e, ms: r.ms };
});

await run("GET /v1/trending", async () => {
  const r = await call("GET", "/v1/trending");
  const e = r.status === 200 ? [] : [`status ${r.status} ${r.json?.error}`];
  const n = r.json?.tokens?.length ?? 0;
  if (n < 8 || n > 12) e.push(`count ${n}`);
  r.json?.tokens?.slice(0, 3).forEach((t: any, i: number) => e.push(...checkToken(t, `t[${i}]`)));
  return { errs: e, note: `${n} tokens`, ms: r.ms };
});

await run("GET /v1/wallet/:pubkey", async () => {
  const r = await call("GET", `/v1/wallet/${REAL_WALLET}`);
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  const j = r.json, e: string[] = [];
  if (!isNum(j.totalUsd) || !isNum(j.sol?.amount) || !isNum(j.sol?.usd) || !isNum(j.usdc?.amount) || !isNum(j.usdc?.usd)) e.push("totals");
  if (!Array.isArray(j.holdings)) e.push("holdings");
  else {
    for (const h of j.holdings.slice(0, 5)) if (!(typeof h.mint === "string" && typeof h.symbol === "string" && typeof h.name === "string" && strOrNull(h.logo) && isNum(h.amount) && isNum(h.price) && isNum(h.usd) && isNum(h.change24h))) e.push("holding shape");
    if (j.holdings.some((h: any, i: number) => i && h.usd > j.holdings[i - 1].usd)) e.push("holdings unsorted");
    if (j.holdings.some((h: any) => h.usd < 0.01)) e.push("dust present");
  }
  const bad = await call("GET", "/v1/wallet/notakey");
  if (bad.status !== 400) e.push("bad pubkey not 400");
  return { errs: e, note: `$${j.totalUsd?.toFixed(2)} ${j.holdings?.length} holdings`, ms: r.ms };
});

await run("GET /v1/quote", async () => {
  const r = await call("GET", `/v1/quote?in=${USDC}&out=${tailMint}&amount=1000000&slippageBps=100`);
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  quote = r.json.raw;
  const j = r.json, e: string[] = [];
  if (typeof j.inAmount !== "string" || typeof j.outAmount !== "string") e.push("amount strings");
  if (!isNum(j.inDecimals) || !isNum(j.outDecimals) || !isNum(j.priceImpactPct)) e.push("numbers");
  if (typeof j.route !== "string" || !j.raw?.routePlan) e.push("route/raw");
  return { errs: e, note: `out ${j.outAmount} (dec ${j.outDecimals}) via ${j.route}`, ms: r.ms };
});

await run("POST /v1/swap", async () => {
  if (!quote) return { errs: ["no quote available"], ms: 0 };
  const r = await call("POST", "/v1/swap", { quote, userPublicKey: THROWAWAY });
  if (r.status === 200 && typeof r.json?.transaction === "string" && r.json.transaction.length > 50) return { errs: [], note: "transaction returned", ms: r.ms };
  if (r.status >= 400 && r.status < 600 && typeof r.json?.error === "string") return { errs: [], note: `rejected as allowed (${r.status}): ${r.json.error}`, ms: r.ms };
  return { errs: [`unexpected ${r.status}`], ms: r.ms };
});

await run("POST /v1/ask (movers)", async () => {
  const r = await call("POST", "/v1/ask", { question: "what is moving in the deep tail" });
  return askCheck(r);
});
await run("POST /v1/ask (safe)", async () => askCheck(await call("POST", "/v1/ask", { question: "is bonk safe?" })));
await run("POST /v1/ask (price)", async () => askCheck(await call("POST", "/v1/ask", { question: "price of sol" })));
await run("POST /v1/ask (newest)", async () => askCheck(await call("POST", "/v1/ask", { question: "show me the newest tokens" })));
await run("POST /v1/ask (volume)", async () => askCheck(await call("POST", "/v1/ask", { question: "top by volume in mid" })));
await run("POST /v1/ask (wallet)", async () => askCheck(await call("POST", "/v1/ask", { question: "what do I hold", wallet: REAL_WALLET })));
await run("POST /v1/ask (fallback)", async () => askCheck(await call("POST", "/v1/ask", { question: "tell me a joke" })));

function askCheck(r: { status: number; json: any; ms: number }) {
  const j = r.json, e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status} ${j?.error}`], ms: r.ms };
  if (typeof j.title !== "string" || !j.title || j.title.split(/\s+/).length > 5) e.push("title");
  if (typeof j.text !== "string" || !j.text || /[*#`]/.test(j.text)) e.push("text");
  if (!Array.isArray(j.tokens) || j.tokens.length > 6) e.push("tokens");
  else j.tokens.forEach((t: any, i: number) => e.push(...checkToken(t, `t[${i}]`)));
  if (j.source !== "CoinGecko") e.push("source");
  if (!Array.isArray(j.followups) || j.followups.length !== 2) e.push("followups");
  return { errs: e, note: `"${j.title}": ${String(j.text).slice(0, 80)}`, ms: r.ms };
}

// ---------- Seeker: sign-in, prices, SKR ----------
import { generateKeyPairSync, sign as edSign } from "node:crypto";
import { createSignInMessage } from "@solana/wallet-standard-util";
import { getBase58Decoder } from "@solana/kit";

const keys = generateKeyPairSync("ed25519");
const rawPub = new Uint8Array(Buffer.from(keys.publicKey.export({ format: "jwk" }).x!, "base64url"));
const testAddress = getBase58Decoder().decode(rawPub);
const b64 = (u: Uint8Array) => Buffer.from(u).toString("base64");
const signFor = (payload: any) => {
  const msg = createSignInMessage({ ...payload, address: testAddress });
  return { address: testAddress, nonce: payload.nonce, signature: b64(new Uint8Array(edSign(null, Buffer.from(msg), keys.privateKey))), signedMessage: b64(msg) };
};

await run("POST /v1/siws/nonce", async () => {
  const r = await call("POST", "/v1/siws/nonce");
  const j = r.json ?? {}, e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status}`], ms: r.ms };
  if (j.chainId !== "solana:mainnet" || j.version !== "1" || j.statement !== "Sign in to Wick") e.push("fixed fields");
  if (!/^[0-9a-f]{32}$/.test(j.nonce)) e.push("nonce");
  if (typeof j.domain !== "string" || !String(j.uri).includes(j.domain)) e.push("domain/uri");
  if (Date.parse(j.expirationTime) - Date.parse(j.issuedAt) !== 300_000) e.push("expiry not 5 min");
  return { errs: e, note: `domain ${j.domain}`, ms: r.ms };
});

await run("SIWS round trip", async () => {
  const p = (await call("POST", "/v1/siws/nonce")).json;
  const r = await call("POST", "/v1/siws/verify", signFor(p));
  const j = r.json ?? {}, e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status} ${j.error}`], ms: r.ms };
  if (j.verified !== true) e.push("verified");
  if (j.address !== testAddress) e.push("address");
  if (j.seeker !== false) e.push("seeker not false");
  if (!strOrNull(j.skr) || j.skr === undefined) e.push("skr");
  return { errs: e, note: `seeker ${j.seeker} skr ${j.skr}`, ms: r.ms };
});

// ---- paying a local QR code through Gaian. Skipped when the server has no Gaian key pair.
const VIETQR = "00020101021238600010A00000072701300006970407011697040000000000180208QRIBFTTA53037045802VN63047A5B";
const payCall = async (method: string, path: string, session: string | null, body?: unknown) => {
  const t0 = performance.now();
  const res = await fetch(BASE + path, { method, headers: { ...(body ? { "content-type": "application/json" } : {}), ...(session ? { authorization: `Bearer ${session}` } : {}) }, body: body ? JSON.stringify(body) : undefined });
  return { status: res.status, json: (await res.json().catch(() => null)) as any, ms: Math.round(performance.now() - t0) };
};
const payOn = (await call("GET", "/v1/pay/rates")).json?.ready === true;
if (!payOn) console.log("SKIP  pay checks                  the server has no Gaian key pair");
else {
  await run("GET /v1/pay/rates", async () => {
    const r = await call("GET", "/v1/pay/rates");
    const vn = (r.json?.rates ?? []).find((x: any) => x.country === "VN");
    const e: string[] = [];
    if (r.status !== 200) return { errs: [`status ${r.status}`], ms: r.ms };
    if (!vn || vn.currency !== "VND" || !(vn.rate > 1000)) e.push("no VND rate");
    return { errs: e, note: `${r.json.rates.length} countries, 1 USDC = ${vn?.rate} VND`, ms: r.ms };
  });
  await run("POST /v1/pay/parse", async () => {
    const r = await call("POST", "/v1/pay/parse", { qr: VIETQR });
    const j = r.json ?? {}, e: string[] = [];
    if (r.status !== 200) return { errs: [`status ${r.status} ${j.error}`], ms: r.ms };
    if (j.country !== "VN" || j.currency !== "VND" || !(j.rate > 1000)) e.push("country, currency or rate");
    if (typeof j.account !== "string" || !j.account) e.push("account");
    const broken = await call("POST", "/v1/pay/parse", { qr: VIETQR.slice(0, -1) + "C" });
    const words = await call("POST", "/v1/pay/parse", { qr: "hello, this is not a payment code at all, not even close" });
    if (broken.status !== 400) e.push(`broken checksum status ${broken.status}`);
    if (words.status !== 400) e.push(`plain words status ${words.status}`);
    return { errs: e, note: `${j.name} ${j.country} ${j.currency}`, ms: r.ms };
  });
  // Test codes in the PromptPay, QRIS and QR Ph formats (made up merchants, valid checksums; see demo/pay-poster-*.png).
  const SEA: Record<string, [string, string, string, string]> = {
    TH: ["00020101021129390016A000000677010111031500499900028850553037645802TH5914BAAN KAFE TEST6007BANGKOK63043C74", "THB", "PromptPay", "BAAN KAFE TEST"],
    ID: ["00020101021126660014ID.CO.QRIS.WWW01189360091530000000010215ID10200000000010303UMI5204581253033605802ID5916WARUNG KOPI TEST6007JAKARTA6304675A", "IDR", "QRIS", "WARUNG KOPI TEST"],
    PH: ["00020101021127580012com.p2pqrpay0111GXCHPHM2XXX0208999644030411091700000005204601653036085802PH5914SARI SARI TEST6006MANILA63046286", "PHP", "QR Ph", "SARI SARI TEST"],
  };
  await run("POST /v1/pay/parse, 3 more countries", async () => {
    const seen: string[] = [], e: string[] = [];
    let ms = 0;
    for (const [country, [qr, currency, scheme, name]] of Object.entries(SEA)) {
      const r = await call("POST", "/v1/pay/parse", { qr });
      const c = r.json ?? {};
      ms += r.ms;
      if (r.status !== 200) { e.push(`${country} status ${r.status} ${c.error}`); continue; }
      if (c.country !== country || c.currency !== currency || c.scheme !== scheme || c.name !== name) e.push(`${country} read as ${JSON.stringify(c).slice(0, 160)}`);
      // Gaian's rate and Coingecko's market rate price the same thing, so they sit within a few percent of each other.
      if (!(c.rate > 0) || !(c.market > 0) || Math.abs(c.rate / c.market - 1) > 0.1) e.push(`${country} rate ${c.rate} against market ${c.market}`);
      seen.push(`${scheme} ${c.rate} (market ${c.market})`);
    }
    return { errs: e, note: seen.join(", "), ms };
  });

  await run("pay needs a session", async () => {
    const none = await payCall("POST", "/v1/pay/quote", null, { qr: VIETQR, amount: 50000 });
    const forged = await payCall("POST", "/v1/pay/quote", `${REAL_WALLET}.${Date.now() + 60_000}.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA`, { qr: VIETQR, amount: 50000 });
    const e: string[] = [];
    if (none.status !== 401) e.push(`no session status ${none.status}`);
    if (forged.status !== 401) e.push(`forged session status ${forged.status}`);
    return { errs: e, ms: none.ms + forged.ms };
  });
  await run("pay quote with a session", async () => {
    const p = (await call("POST", "/v1/siws/nonce")).json;
    const signed = await call("POST", "/v1/siws/verify", signFor(p));
    const session = signed.json?.session;
    if (typeof session !== "string") return { errs: ["sign in returned no session"], ms: signed.ms };
    const r = await payCall("POST", "/v1/pay/quote", session, { qr: VIETQR, amount: 50000 });
    const j = r.json ?? {}, e: string[] = [];
    if (r.status !== 200) return { errs: [`status ${r.status} ${j.error}`], ms: r.ms };
    // A new wallet has not passed Gaian's identity check, so the answer is the check and a link to it. A wallet that has gets a quote.
    const gate = j.identity && typeof j.identity.status === "string" && (j.identity.url === null || /^https:\/\//.test(j.identity.url));
    const quoted = typeof j.quoteId === "string" && j.usdc > 0 && j.currency === "VND";
    if (!gate && !quoted) e.push("neither a quote nor the identity check");
    // An id that was not sealed for this wallet opens nothing.
    const stolen = await payCall("POST", "/v1/pay/order", session, { quoteId: "qt_0123456789ab.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" });
    const order = await payCall("GET", "/v1/pay/order/ord_0123456789ab.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", session);
    if (stolen.status !== 404) e.push(`foreign quote status ${stolen.status}`);
    if (order.status !== 404) e.push(`foreign order status ${order.status}`);
    return { errs: e, note: gate ? `identity check ${j.identity.status}` : `quote ${j.usdc} USDC`, ms: r.ms };
  });
}

await run("SIWS replay rejected", async () => {
  const p = (await call("POST", "/v1/siws/nonce")).json;
  const body = signFor(p);
  const first = await call("POST", "/v1/siws/verify", body);
  const again = await call("POST", "/v1/siws/verify", body);
  const e: string[] = [];
  if (first.status !== 200) e.push(`first ${first.status}`);
  if (again.status !== 401) e.push(`replay status ${again.status}`);
  return { errs: e, ms: first.ms + again.ms };
});

await run("SIWS tampered rejected", async () => {
  const p = (await call("POST", "/v1/siws/nonce")).json;
  const body = signFor(p);
  const sig = Buffer.from(body.signature, "base64");
  sig[0] ^= 1;
  const bad = await call("POST", "/v1/siws/verify", { ...body, signature: sig.toString("base64") });
  const p2 = (await call("POST", "/v1/siws/nonce")).json;
  const other = signFor(p2);
  // a valid signature from another key claiming a different address must fail too
  const swapped = await call("POST", "/v1/siws/verify", { ...other, address: REAL_WALLET });
  const e: string[] = [];
  if (bad.status !== 401) e.push(`tampered status ${bad.status}`);
  if (swapped.status !== 401) e.push(`wrong-address status ${swapped.status}`);
  return { errs: e, ms: bad.ms + swapped.ms };
});

await run("GET /v1/prices", async () => {
  const r = await call("GET", `/v1/prices?mints=${USDC},${SOL}`);
  const e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  for (const m of [USDC, SOL]) if (!isNum(r.json.prices?.[m]?.price) || !isNum(r.json.prices?.[m]?.change24h)) e.push(`price ${m.slice(0, 4)}`);
  const bad = await call("GET", "/v1/prices?mints=nope");
  if (bad.status !== 400) e.push("bad mint not 400");
  return { errs: e, note: `USDC ${r.json.prices?.[USDC]?.price} SOL ${r.json.prices?.[SOL]?.price}`, ms: r.ms };
});

await run("GET /v1/seeker/:pubkey", async () => {
  const r = await call("GET", `/v1/seeker/${testAddress}`);
  const e: string[] = [];
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  if (typeof r.json.seeker !== "boolean") e.push("seeker not boolean");
  if (!strOrNull(r.json.skr) || r.json.skr === undefined) e.push("skr");
  const bad = await call("GET", "/v1/seeker/notakey");
  if (bad.status !== 400) e.push("bad address not 400");
  return { errs: e, note: `seeker ${r.json.seeker} skr ${r.json.skr}`, ms: r.ms };
});

await run("GET /v1/skr", async () => {
  const r = await call("GET", "/v1/skr");
  if (r.status === 404) return { errs: [], note: `404 as designed (${r.json?.error})`, ms: r.ms };
  if (r.status !== 200) return { errs: [`status ${r.status} ${r.json?.error}`], ms: r.ms };
  const e = checkToken(r.json, "skr");
  if (r.json.symbol !== "SKR") e.push("symbol");
  return { errs: e, note: r.json.mint, ms: r.ms };
});

await run("GET /v1/bands (warm)", async () => {
  const r = await call("GET", "/v1/bands");
  return { errs: r.status === 200 ? [] : [`status ${r.status}`], ms: r.ms };
});

console.log(failed ? `\n${failed} FAILED` : "\nALL PASS");
process.exit(failed ? 1 : 0);
