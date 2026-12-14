import { Hono } from "hono";
import { cors } from "hono/cors";
import { HttpError, num, isMint } from "./lib";
import { getBands, getToken, getOhlcv, search, trending } from "./cg";
import { getWallet, getQuote, buildSwap, getDecimals, getTxStatus } from "./chain";
import { ask } from "./ask";
import { issueNonce, verifySiws, getSeeker } from "./seeker";
import { getPrices, getSkrToken } from "./prices";
import { sessionWallet } from "./session";
import { payReady, payRates, parseCode, identity, payQuote, payOrder, payVerify, payStatus } from "./pay";

const app = new Hono();
app.use("*", cors());
// Sign in and payment calls leave one line each (route, status, time), so a failure on a phone can be traced. No address, no body.
for (const scope of ["/v1/siws/*", "/v1/pay/*"]) app.use(scope, async (c, next) => {
  const t0 = performance.now();
  await next();
  console.log(c.req.method, c.req.routePath, c.res.status, `${Math.round(performance.now() - t0)}ms`);
});

app.get("/health", (c) => c.json({ ok: true }));
app.get("/v1/bands", async (c) => c.json(await getBands()));
app.get("/v1/token/:mint/ohlcv", async (c) => c.json(await getOhlcv(c.req.param("mint"), c.req.query("tf") ?? "1h")));
app.get("/v1/token/:mint", async (c) => c.json(await getToken(c.req.param("mint"))));
app.get("/v1/search", async (c) => c.json({ tokens: (await search(c.req.query("q") ?? "")).slice(0, 12) }));
app.post("/v1/siws/nonce", (c) => c.json(issueNonce()));
app.post("/v1/siws/verify", async (c) => c.json(await verifySiws(await c.req.json().catch(() => null))));
app.get("/v1/seeker/:pubkey", async (c) => c.json(await getSeeker(c.req.param("pubkey"))));
app.get("/v1/prices", async (c) => c.json({ prices: await getPrices(c.req.query("mints") ?? "") }));
app.get("/v1/skr", async (c) => c.json(await getSkrToken()));
app.get("/v1/trending", async (c) => c.json({ tokens: await trending() }));
app.get("/v1/wallet/:pubkey", async (c) => c.json(await getWallet(c.req.param("pubkey"))));
app.get("/v1/quote", async (c) => {
  const q = c.req.query();
  let amount = q.amount ?? "";
  // amountUi is the human amount of the input token; the server knows the decimals.
  const ui = num(q.amountUi);
  if (!amount && ui !== null && ui > 0 && isMint(q.in ?? "")) amount = BigInt(Math.floor(ui * 10 ** (await getDecimals(q.in!)))).toString();
  return c.json(await getQuote(q.in ?? "", q.out ?? "", amount, num(q.slippageBps) ?? 100));
});
// The public pages: a landing page plus the privacy policy and terms the dApp Store asks for.
const REPO = process.env.REPO_URL ?? "https://github.com";
for (const [route, file] of [["/", "index"], ["/privacy", "privacy"], ["/terms", "terms"]] as const)
  app.get(route, async (c) => c.html((await Bun.file(new URL(`../public/${file}.html`, import.meta.url)).text()).replaceAll("__REPO__", REPO)));
// The wallet shows this icon next to the app name when Wick asks to connect.
app.get("/favicon.ico", async (c) => new Response(Bun.file(new URL("../public/favicon.png", import.meta.url)), { headers: { "content-type": "image/png", "cache-control": "public, max-age=86400" } }));
app.get("/icon.png", async (c) => new Response(Bun.file(new URL("../public/icon.png", import.meta.url)), { headers: { "content-type": "image/png", "cache-control": "public, max-age=86400" } }));
// Digital Asset Links: lets a wallet verify that the Android app asking to connect belongs to this site.
// ANDROID_CERT_SHA256 is the fingerprint of the key that signs the APK (colon separated hex).
app.get("/.well-known/assetlinks.json", (c) => {
  const fp = (process.env.ANDROID_CERT_SHA256 ?? "").trim().toUpperCase();
  if (!/^([0-9A-F]{2}:){31}[0-9A-F]{2}$/.test(fp)) return c.json([], 200);
  return c.json([{ relation: ["delegate_permission/common.handle_all_urls"], target: { namespace: "android_app", package_name: process.env.ANDROID_PACKAGE || "com.wick", sha256_cert_fingerprints: [fp] } }]);
});
app.get("/v1/tx/:sig", async (c) => c.json(await getTxStatus(c.req.param("sig"))));
app.post("/v1/swap", async (c) => {
  const b = await c.req.json().catch(() => null);
  return c.json(await buildSwap(b?.quote, String(b?.userPublicKey ?? "")));
});
// Paying a local QR code with USDC through Gaian. Reading a code is open; anything tied to a payer needs the session
// the server handed out when that wallet signed in.
app.get("/v1/pay/rates", async (c) => c.json({ ready: payReady(), rates: payReady() ? await payRates() : [] }));
app.post("/v1/pay/parse", async (c) => c.json(await parseCode((await c.req.json().catch(() => null))?.qr)));
app.get("/v1/pay/identity", async (c) => c.json(await identity(sessionWallet(c.req.header("authorization")), c.req.query("country"))));
app.post("/v1/pay/quote", async (c) => {
  const wallet = sessionWallet(c.req.header("authorization"));
  const b = await c.req.json().catch(() => null);
  return c.json(await payQuote(wallet, b?.qr, b?.amount));
});
app.post("/v1/pay/order", async (c) => c.json(await payOrder(sessionWallet(c.req.header("authorization")), (await c.req.json().catch(() => null))?.quoteId)));
app.post("/v1/pay/order/:id/verify", async (c) => c.json(await payVerify(sessionWallet(c.req.header("authorization")), c.req.param("id"), (await c.req.json().catch(() => null))?.signature)));
app.get("/v1/pay/order/:id", async (c) => c.json(await payStatus(sessionWallet(c.req.header("authorization")), c.req.param("id"))));
app.post("/v1/ask", async (c) => {
  const b = await c.req.json().catch(() => null);
  const question = typeof b?.question === "string" ? b.question.trim() : "";
  if (!question) throw new HttpError(400, "question is required");
  return c.json(await ask(question.slice(0, 500), typeof b?.wallet === "string" ? b.wallet : undefined));
});

app.notFound((c) => c.json({ error: "not found" }, 404));
app.onError((e, c) => {
  if (e instanceof HttpError) {
    // One line per refused request, so a failed sign in or payment can be traced. Route only: no address, no body.
    console.warn(c.req.method, c.req.routePath, e.status, e.message);
    return c.json({ error: e.message }, e.status as any);
  }
  console.error("unhandled", e instanceof Error ? e.name : "error");
  return c.json({ error: "internal error" }, 500);
});

const port = Number(process.env.PORT) || 7733;
console.log(`wick-server listening on :${port}`);
export default { port, hostname: "0.0.0.0", fetch: app.fetch, idleTimeout: 60 };
