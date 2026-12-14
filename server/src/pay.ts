import { createHmac, randomUUID } from "node:crypto";
import { getBase58Encoder } from "@solana/kit";
import { cached, HttpError, num } from "./lib";
import { cg } from "./cg";
import { seal, unseal } from "./session";

// Paying a local QR code with USDC, through Gaian (https://developer.gaian.network).
// The person scans a bank QR, Wick asks Gaian for a quote, the wallet sends USDC to the deposit address Gaian names,
// and Gaian's licensed partners pay the local currency out to the account on the code.
// The key pair stays here: every request is signed with HMAC-SHA256 as Gaian's gateway asks.

const BASE = () => (process.env.GAIAN_BASE_URL || "https://sandbox.gaian.network").replace(/\/$/, "");
const SOLANA = 101; // Gaian's chain id for Solana
const pair = () => {
  const key = process.env.GAIAN_API_KEY, secret = process.env.GAIAN_API_SECRET;
  if (!key || !secret) throw new HttpError(503, "Payments are not set up on this server");
  return { key, secret };
};
export const payReady = () => !!(process.env.GAIAN_API_KEY && process.env.GAIAN_API_SECRET);

/** Gaian signs over the body with its top level keys sorted and no spaces, so that exact text is what gets sent. */
const canonical = (o: Record<string, unknown>) => JSON.stringify(Object.fromEntries(Object.keys(o).sort().map((k) => [k, o[k]])));

type Reply = { status: number; body: any };
async function gaian(method: "GET" | "POST", path: string, opts: { query?: string; body?: Record<string, unknown> } = {}): Promise<Reply> {
  const { key, secret } = pair();
  const query = opts.query ?? "";
  const body = opts.body ? canonical(opts.body) : "";
  const ts = Math.floor(Date.now() / 1000).toString();
  // base64 with - and _ and the padding kept: the gateway rejects a signature without its "=".
  const signature = createHmac("sha256", secret).update(key + method + path + query + body + ts).digest("base64").replace(/\+/g, "-").replace(/\//g, "_");
  let res: Response;
  try {
    res = await fetch(BASE() + path + (query ? `?${query}` : ""), {
      method, body: body || undefined, signal: AbortSignal.timeout(20_000),
      headers: { "content-type": "application/json", accept: "application/json", "user-agent": "wick-server", "X-Gaian-Key": key, "X-Gaian-Signature": signature, "X-Gaian-Timestamp": ts, "X-Request-ID": randomUUID() },
    });
  } catch {
    throw new HttpError(502, "Gaian is out of reach");
  }
  const text = await res.text();
  let json: any = null;
  try { json = text ? JSON.parse(text) : null; } catch {}
  return { status: res.status, body: json };
}
const codeOf = (r: Reply): string => String(r.body?.error?.code ?? "");
const messageOf = (r: Reply, fallback: string): string => String(r.body?.error?.message ?? r.body?.message ?? fallback).slice(0, 200);
/** Anything but a 2xx becomes an error the app can show. Gaian's own 401 and 403 are this server's problem, not the person's. */
function ok(r: Reply, what: string): any {
  if (r.status >= 200 && r.status < 300) return r.body?.data ?? r.body;
  if (r.status === 401) throw new HttpError(502, "Payments are not set up on this server");
  throw new HttpError(r.status === 404 ? 404 : r.status >= 500 || r.status === 429 ? 502 : 400, messageOf(r, `${what} failed`));
}

// ---- rates
export type Rate = { country: string; currency: string; rate: number };
/** Indicative local currency per USDC for every country Gaian can pay out in right now. */
export async function payRates(): Promise<Rate[]> {
  return cached("gaian:rates", 30_000, async () => {
    const d = ok(await gaian("GET", "/api/v2/exchange-rate"), "Rates");
    return (Array.isArray(d?.rates) ? d.rates : [])
      .map((r: any) => ({ country: String(r.country ?? ""), currency: String(r.fiatCurrency ?? ""), rate: num(r.exchangeRate) ?? 0 }))
      .filter((r: Rate) => r.country && r.currency && r.rate > 0);
  });
}

/**
 * What one USDC is worth in a local currency on the open market, from Coingecko. The pay screen sets it next to
 * Gaian's rate, so the person sees what the payment costs against the market. null when Coingecko has no such pair.
 */
const MARKET_CURRENCIES = "vnd,thb,php,idr,brl,ars,pen,cop,bob";
export async function marketRate(currency: string): Promise<number | null> {
  const all = await cached("cg:usdc:fiat", 60_000, () => cg(`/simple/price?ids=usd-coin&vs_currencies=${MARKET_CURRENCIES}`)).catch(() => null);
  return num(all?.["usd-coin"]?.[currency.toLowerCase()]);
}

// ---- the code
/** The top level fields of an EMVCo code: two digits of tag, two of length, then the value. */
function fields(qr: string): Map<string, string> {
  const out = new Map<string, string>();
  for (let i = 0; i + 4 <= qr.length; ) {
    const len = Number(qr.slice(i + 2, i + 4));
    if (!Number.isInteger(len)) break;
    out.set(qr.slice(i, i + 2), qr.slice(i + 4, i + 4 + len));
    i += 4 + len;
  }
  return out;
}
/** The name people know each national QR scheme by. */
const SCHEMES: Record<string, string> = { VN: "VietQR", TH: "PromptPay", ID: "QRIS", PH: "QR Ph", BR: "Pix" };
/** CRC-16/CCITT-FALSE, the checksum every EMVCo merchant code ends with. */
function crc16(s: string): string {
  let c = 0xffff;
  for (let i = 0; i < s.length; i++) {
    c ^= s.charCodeAt(i) << 8;
    for (let b = 0; b < 8; b++) c = c & 0x8000 ? ((c << 1) ^ 0x1021) & 0xffff : (c << 1) & 0xffff;
  }
  return c.toString(16).toUpperCase().padStart(4, "0");
}
/** An EMVCo merchant code, the format behind VietQR, QR Ph, PromptPay, QRIS and Pix: starts 000201, ends 6304 and a checksum that holds. */
export const isCode = (s: unknown): s is string =>
  typeof s === "string" && s.length >= 40 && s.length <= 1200 && /^000201[\x20-\x7E]+6304[0-9A-Fa-f]{4}$/.test(s) && crc16(s.slice(0, -4)) === s.slice(-4).toUpperCase();
export type PayCode = { country: string; currency: string; rate: number; market: number | null; provider: string; scheme: string | null; bank: string | null; city: string | null; name: string | null; account: string; amount: number | null };
/** What a payment QR says: who gets paid, where, and how much when the code carries an amount. */
export async function parseCode(qr: unknown): Promise<PayCode> {
  if (!isCode(qr)) throw new HttpError(400, "That is not a payment code");
  const r = await gaian("POST", "/api/v2/parseQr", { body: { qrString: qr } });
  if (r.status === 400) throw new HttpError(400, codeOf(r) === "QR_UNSUPPORTED_TEMPLATE" ? "This kind of code is not supported yet" : "That is not a payment code");
  const d = ok(r, "Reading the code");
  if (d?.isValid === false) throw new HttpError(400, "That is not a payment code");
  const country = String(d?.country ?? d?.detailedQrInfo?.countryCode ?? "").toUpperCase();
  const rate = (await payRates().catch(() => [] as Rate[])).find((x) => x.country === country);
  if (!rate) throw new HttpError(400, "Payments to this country are not open right now");
  // Some codes name the merchant only in the code itself (field 59, with the city in 60), so those are the fallback.
  const f = fields(qr);
  const named = [d?.beneficiaryName, d?.detailedQrInfo?.recipientName, f.get("59")].find((x) => typeof x === "string" && x.trim() && x.trim().toUpperCase() !== "UNKNOWN");
  const account = String(d?.accountNumber ?? d?.detailedQrInfo?.bankAccountNumber ?? "");
  return {
    country, currency: rate.currency, rate: rate.rate, market: await marketRate(rate.currency),
    provider: String(d?.qrProvider ?? d?.detailedQrInfo?.qrType ?? ""),
    scheme: SCHEMES[country] ?? null,
    bank: (d?.bankName ?? d?.detailedQrInfo?.bankName ?? null) || null,
    city: f.get("60")?.trim() || null,
    name: named ? String(named).trim() : null,
    // An account that is all digits is one; anything else here is a wallet's name, not a number to show.
    account: /^[0-9]{6,}$/.test(account) ? account : "",
    amount: num(d?.detailedQrInfo?.amount ?? d?.amount ?? f.get("54")),
  };
}

// ---- the payer
const users = new Map<string, string>(); // wallet -> Gaian user id
/** The Gaian user behind a wallet. The first payment from a wallet opens one and links the address to it. */
async function userFor(wallet: string): Promise<string> {
  const known = users.get(wallet);
  if (known) return known;
  const found = await gaian("GET", `/api/v2/users/wallet/${wallet}`);
  let id: string | undefined = found.status === 200 ? found.body?.data?.id : undefined;
  if (!id) {
    if (found.status !== 404 && found.status !== 400) ok(found, "Looking the payer up");
    id = ok(await gaian("POST", "/api/v2/users"), "Opening a payment account")?.userId;
    if (!id) throw new HttpError(502, "Gaian did not open a payment account");
    ok(await gaian("POST", `/api/v2/users/${id}/wallets`, { body: { address: wallet, chain: "solana" } }), "Linking the wallet");
  }
  users.set(wallet, id);
  return id;
}

/** Codes Gaian answers a quote with when the payer still has to prove who they are. */
const NEEDS_ID = new Set(["USER_NOT_ELIGIBLE", "NATIONALITY_REQUIRED", "ERR_KYC_REQUIRED", "ERR_NATIONALITY_REQUIRED"]);
export type Identity = { status: string; market: string | null; url: string | null };
/** Where the payer stands with Gaian's identity check, with the link to its hosted flow while the check is not done. */
export async function identity(wallet: string, country?: string): Promise<Identity> {
  const id = await userFor(wallet);
  const [user, markets] = await Promise.all([gaian("GET", `/api/v2/users/${id}`), gaian("GET", `/api/v2/users/${id}/markets`)]);
  const status = String(user.body?.data?.kycStatus ?? "NOT_STARTED");
  const market = country ? String(markets.body?.data?.markets?.[country.toUpperCase()]?.status ?? "") || null : null;
  let url: string | null = null;
  if (market !== "APPROVED" && (status === "NOT_STARTED" || status === "REJECTED" || status === "")) {
    // One hosted session per payer for a while, so opening the screen again does not start a new one each time.
    url = await cached(`gaian:kyc:${id}`, 10 * 60_000, async () => {
      const r = await gaian("POST", `/api/v2/users/${id}/kyc-url`, { body: { callbackUrl: (process.env.SITE_URL || "https://wick.nerfdev.com") + "/" } });
      return r.status === 200 && typeof r.body?.data?.url === "string" ? (r.body.data.url as string) : null;
    }).catch(() => null);
  }
  return { status, market, url };
}

// ---- quote, order, verify, status
export type PayQuote =
  | { quoteId: string; fiat: number; currency: string; usdc: number; rate: number; feeUsd: number; expiresAt: string }
  | { identity: Identity };
/** A price that binds for two minutes, or the identity check the payer has to pass first. */
export async function payQuote(wallet: string, qr: unknown, amount: unknown): Promise<PayQuote> {
  if (!isCode(qr)) throw new HttpError(400, "That is not a payment code");
  const fiat = num(amount);
  if (fiat === null || fiat <= 0) throw new HttpError(400, "Enter an amount");
  const id = await userFor(wallet);
  const r = await gaian("POST", "/api/v2/quote", { body: { qrString: qr, amount: fiat, chainId: SOLANA, settlementCurrency: "USDC", userId: id, fromAddress: wallet } });
  if (r.status === 403 && NEEDS_ID.has(codeOf(r))) {
    const code = await parseCode(qr).catch(() => null);
    return { identity: await identity(wallet, code?.country) };
  }
  if (r.status === 400 && /AMOUNT_BELOW_MIN/.test(codeOf(r))) throw new HttpError(400, "That is under the smallest payment");
  if (r.status === 400 && /AMOUNT_ABOVE_MAX/.test(codeOf(r))) throw new HttpError(400, "That is over the largest payment");
  const d = ok(r, "The quote");
  if (typeof d?.quoteId !== "string") throw new HttpError(502, "Gaian returned no quote");
  return {
    quoteId: seal("quote", d.quoteId, wallet), fiat: num(d.fiatAmount) ?? fiat, currency: String(d.fiatCurrency ?? ""), usdc: num(d.settlementAmount) ?? 0,
    rate: num(d.exchangeRate) ?? 0, feeUsd: num(d.protocolFeeUsd) ?? 0, expiresAt: String(d.expiresAt ?? ""),
  };
}

/** Gaian hands the transfer over unsigned. Wallets take base64, so a base58 one is turned into it. */
function toBase64Tx(encoded: unknown): string {
  if (typeof encoded !== "string" || encoded.length < 80) throw new HttpError(502, "Gaian returned no transaction");
  // base58 leaves out 0, O, I and l, and has no + / or =. A transaction in base64 always has some of them.
  if (/^[1-9A-HJ-NP-Za-km-z]+$/.test(encoded)) return Buffer.from(getBase58Encoder().encode(encoded)).toString("base64");
  if (/^[A-Za-z0-9+/]+={0,2}$/.test(encoded)) return encoded;
  throw new HttpError(502, "Gaian returned a transaction this wallet cannot read");
}

/** Turns a quote into an order: the deposit address and the unsigned USDC transfer for the wallet to sign and send. */
export async function payOrder(wallet: string, sealed: unknown) {
  const quoteId = unseal("quote", sealed, wallet);
  const r = await gaian("POST", "/api/v2/orders", { body: { quoteId } });
  if (r.status === 409) throw new HttpError(400, "That quote ran out. Try again");
  if (r.status === 403 && NEEDS_ID.has(codeOf(r))) throw new HttpError(400, "Verify your identity first");
  const d = ok(r, "The order");
  if (typeof d?.orderId !== "string") throw new HttpError(502, "Gaian returned no order");
  return { orderId: seal("order", d.orderId, wallet), transaction: toBase64Tx(d.encodedTransaction), depositAddress: String(d.depositAddress ?? ""), usdc: num(d.settlementAmount) ?? 0, expiresAt: String(d.expiresAt ?? "") };
}

const STATES: Record<number, string> = { 0: "pending", 1: "awaiting_deposit", 2: "payment_received", 3: "queued", 4: "processing", 10: "completed", 20: "failed", 21: "cancelled", 22: "expired" };

/** Tells Gaian which Solana transaction paid the order. "pending" means Solana has not shown it yet: ask again. */
export async function payVerify(wallet: string, sealed: string, signature: unknown): Promise<{ verified: "pending" | "verified" | "failed"; message: string | null }> {
  const orderId = unseal("order", sealed, wallet);
  if (typeof signature !== "string" || !/^[1-9A-HJ-NP-Za-km-z]{80,90}$/.test(signature)) throw new HttpError(400, "signature is invalid");
  const d = ok(await gaian("POST", `/api/v2/orders/${orderId}/verify`, { body: { transactionHash: signature } }), "Checking the payment");
  const s = num(d?.status);
  return { verified: s === 1 ? "verified" : s === 2 ? "failed" : "pending", message: s === 2 ? String(d?.message ?? d?.reasonCode ?? "") || null : null };
}

/** Where an order stands. "completed" is the only state in which the money has reached the account on the code. */
export async function payStatus(wallet: string, sealed: string) {
  const orderId = unseal("order", sealed, wallet);
  const d = ok(await gaian("GET", `/api/v2/orders/${orderId}`), "The payment");
  const s = num(d?.status);
  const status = (s !== null && STATES[s]) || String(d?.statusLabel ?? "unknown");
  return { status, done: ["completed", "failed", "cancelled", "expired"].includes(status) };
}
