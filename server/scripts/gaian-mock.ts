// A stand-in for Gaian's gateway, for testing only. Run: bun scripts/gaian-mock.ts, then start the server with
// GAIAN_BASE_URL=http://127.0.0.1:7799.
//
// Gaian's sandbox will not quote until the payer has passed its identity check, which a person has to walk through.
// This answers the same calls with the shapes from Gaian's public reference (developer.gaian.network, API v2), so
// the steps after the check can be exercised: order, the wallet prompt, verify, and the status a payment moves through.
// It checks the request signature the way the gateway does. Nothing here pays anyone: the transfer it hands out sends
// USDC from the payer's own token account back to itself.
import { createHmac, randomBytes } from "node:crypto";
import { address, getAddressEncoder, getProgramDerivedAddress } from "@solana/kit";

const KEY = process.env.GAIAN_API_KEY ?? "", SECRET = process.env.GAIAN_API_SECRET ?? "";
const TOKEN = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", ATA = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL", USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const RATE = 25805;
const enc = getAddressEncoder();
const bytes = (a: string) => new Uint8Array(enc.encode(address(a)));

/** An unsigned legacy transaction: one TransferChecked of USDC from the payer's token account to itself. */
async function selfTransfer(payer: string, baseUnits: bigint): Promise<string> {
  const [ata] = await getProgramDerivedAddress({ programAddress: address(ATA), seeds: [bytes(payer), bytes(TOKEN), bytes(USDC)] });
  const data = new Uint8Array(10);
  data[0] = 12; // TransferChecked
  new DataView(data.buffer).setBigUint64(1, baseUnits, true);
  data[9] = 6;
  const message = Buffer.concat([
    Buffer.from([1, 0, 2]), // one signer, two read only accounts at the end
    Buffer.from([4]), bytes(payer), bytes(ata), bytes(USDC), bytes(TOKEN),
    randomBytes(32), // a blockhash no cluster knows, so this can never land
    Buffer.from([1, 3, 4, 1, 2, 1, 0, data.length]), data, // program 3, accounts: source, mint, destination, owner
  ]);
  return Buffer.concat([Buffer.from([1]), Buffer.alloc(64), message]).toString("base64");
}

const users = new Map<string, { id: string; wallet?: string }>();
const quotes = new Map<string, { fiat: number; usdc: string; wallet: string; name: string }>();
const orders = new Map<string, { fiat: number; usdc: string; verifies: number; polls: number; tx?: string }>();
const id = (p: string) => p + randomBytes(6).toString("hex");
const ok = (data: unknown) => Response.json({ success: true, requestId: id("req_"), data });
const fail = (status: number, code: string, message: string) => Response.json({ success: false, requestId: id("req_"), error: { code, message } }, { status });

Bun.serve({
  port: Number(process.env.MOCK_PORT) || 7799, hostname: "127.0.0.1",
  async fetch(req) {
    const url = new URL(req.url), path = url.pathname, text = await req.text();
    if (!req.headers.get("x-request-id")) return Response.json({ message: "missing required header: X-Request-ID" }, { status: 400 });
    const ts = req.headers.get("x-gaian-timestamp") ?? "";
    const want = createHmac("sha256", SECRET).update(KEY + req.method + path + url.search.slice(1) + text + ts).digest("base64").replace(/\+/g, "-").replace(/\//g, "_");
    if (req.headers.get("x-gaian-key") !== KEY || req.headers.get("x-gaian-signature") !== want) return fail(401, "AUTH_FAILED", "Missing or invalid tenant authentication");
    const body = text ? JSON.parse(text) : {};
    const qr = { isValid: true, country: "VN", qrProvider: "vietqr", bankBin: "970407", accountNumber: "9704000000000018", beneficiaryName: "TRAN MINH QUANG", bankName: "Ngân hàng TMCP Kỹ thương Việt Nam" };
    let m: RegExpMatchArray | null;

    if (path === "/api/v2/exchange-rate") return ok({ rates: [{ country: "VN", fiatCurrency: "VND", settlementCurrency: "USDC", exchangeRate: String(RATE), capturedAt: new Date().toISOString() }] });
    if (path === "/api/v2/parseQr") return ok({ ...qr, encodedString: body.qrString, detailedQrInfo: { amount: null } });
    if ((m = path.match(/^\/api\/v2\/users\/wallet\/(.+)$/))) {
      const u = [...users.values()].find((x) => x.wallet === m![1]);
      return u ? Response.json({ data: { id: u.id, kycStatus: "APPROVED" } }) : Response.json({ message: "user not found" }, { status: 404 });
    }
    if (path === "/api/v2/users" && req.method === "POST") { const u = { id: crypto.randomUUID() }; users.set(u.id, u); return Response.json({ data: { userId: u.id } }); }
    if ((m = path.match(/^\/api\/v2\/users\/([^/]+)\/wallets$/))) { const u = users.get(m[1]); if (!u) return Response.json({ message: "user not found" }, { status: 404 }); u.wallet = body.address; return Response.json({ data: { address: body.address, chain: body.chain, isPrimary: true } }); }
    if ((m = path.match(/^\/api\/v2\/users\/([^/]+)$/))) return Response.json({ data: { id: m[1], kycStatus: "APPROVED" } });
    if ((m = path.match(/^\/api\/v2\/users\/([^/]+)\/markets$/))) return Response.json({ data: { markets: { VN: { status: "APPROVED" } } } });

    if (path === "/api/v2/quote") {
      const fiat = Number(body.amount);
      if (!(fiat > 0)) return fail(400, "VALIDATION_FAILED", "Request validation failed");
      if (fiat < 10_000) return fail(400, "ERR_AMOUNT_BELOW_MIN", "Amount is below the minimum for this corridor");
      const quoteId = id("qt_"), usdc = (fiat / RATE + 0.1).toFixed(6);
      quotes.set(quoteId, { fiat, usdc, wallet: String(body.fromAddress ?? ""), name: qr.beneficiaryName });
      return ok({ quoteId, fiatAmount: fiat, fiatCurrency: "VND", settlementAmount: usdc, settlementCurrency: "USDC", chainId: 101, exchangeRate: String(RATE), protocolFeeUsd: "0.10", minimumFeeUsd: "0.50", qrInfo: qr, expiresAt: new Date(Date.now() + 120_000).toISOString() });
    }
    if (path === "/api/v2/orders" && req.method === "POST") {
      const q = quotes.get(body.quoteId);
      if (!q) return fail(409, "CONFLICT", "Resource is in a state that does not allow this action");
      quotes.delete(body.quoteId);
      const orderId = id("ord_"), units = BigInt(Math.round(Number(q.usdc) * 1e6));
      orders.set(orderId, { fiat: q.fiat, usdc: q.usdc, verifies: 0, polls: 0 });
      return ok({ orderId, status: 1, statusLabel: "awaiting_deposit", chainId: 101, depositAddress: q.wallet, encodedTransaction: await selfTransfer(q.wallet, units), expiresAt: new Date(Date.now() + 900_000).toISOString(), settlementAmount: q.usdc, settlementCurrency: "USDC", tokenAddress: USDC, settlementAmountBaseUnits: units.toString() });
    }
    if ((m = path.match(/^\/api\/v2\/orders\/([^/]+)\/verify$/))) {
      const o = orders.get(m[1]);
      if (!o) return fail(404, "NOT_FOUND", "Resource not found, or not owned by this tenant");
      o.tx = body.transactionHash;
      // The first ask comes before the chain shows the transfer, as it often does for real.
      const seen = ++o.verifies > 1;
      return ok({ orderId: m[1], status: seen ? 1 : 0, statusLabel: seen ? "verified" : "pending", transactionHash: o.tx, message: seen ? "Transaction verified successfully" : "Transaction not found yet" });
    }
    if ((m = path.match(/^\/api\/v2\/orders\/([^/]+)$/))) {
      const o = orders.get(m[1]);
      if (!o) return fail(404, "NOT_FOUND", "Resource not found, or not owned by this tenant");
      // Received, then processing, then the end. An amount of 66,000 ends in failure, to see that screen too.
      const n = ++o.polls, end = o.fiat === 66_000 ? 20 : 10;
      const status = n <= 1 ? 2 : n <= 3 ? 4 : end;
      const label: Record<number, string> = { 2: "payment_received", 4: "processing", 10: "completed", 20: "failed" };
      return ok({ orderId: m[1], status, statusLabel: label[status], chainId: 101, transactionHash: o.tx, fiatAmount: o.fiat, fiatCurrency: "VND", settlementAmount: o.usdc, settlementCurrency: "USDC", exchangeRate: String(RATE) });
    }
    return fail(404, "NOT_FOUND", "Resource not found");
  },
});
console.log("gaian mock on 127.0.0.1:" + (Number(process.env.MOCK_PORT) || 7799));
