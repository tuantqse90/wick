import { randomBytes } from "node:crypto";
import { address as toAddress, createSolanaRpc, getBase58Encoder } from "@solana/kit";
import { verifySignIn } from "@solana/wallet-standard-util";
import { getSeekerGenesisTokens } from "@solana-mobile/skr-genesis-token";
import { getPrimarySkrDomain, getSkrDomains } from "@solana-mobile/skr-domain";
import { cached, HttpError, isMint } from "./lib";
import { issueSession } from "./session";

const SITE_URL = () => process.env.SITE_URL || "https://wick.nerfdev.com";
const NONCE_TTL_MS = 300_000;
const LOOKUP_TTL_MS = 10 * 60_000;

type Payload = { chainId: string; domain: string; uri: string; statement: string; version: string; nonce: string; issuedAt: string; expirationTime: string };
const issued = new Map<string, { payload: Payload; exp: number }>();

/** Sign-in-with-Solana payload issued by the server and kept under its nonce; the client only adds `address`. */
export function issueNonce(): Payload {
  const now = Date.now();
  for (const [k, v] of issued) if (v.exp < now) issued.delete(k);
  if (issued.size > 10_000) throw new HttpError(429, "too many pending sign-ins");
  const site = new URL(SITE_URL());
  const nonce = randomBytes(16).toString("hex");
  const payload: Payload = {
    chainId: "solana:mainnet", domain: site.host, uri: site.origin, statement: "Sign in to Wick", version: "1",
    nonce, issuedAt: new Date(now).toISOString(), expirationTime: new Date(now + NONCE_TTL_MS).toISOString(),
  };
  issued.set(nonce, { payload, exp: now + NONCE_TTL_MS });
  return payload;
}

const B64 = /^[A-Za-z0-9+/]+={0,2}$/;
const fromB64 = (s: unknown, what: string): Uint8Array => {
  if (typeof s !== "string" || !s || s.length > 4096 || !B64.test(s)) throw new HttpError(400, `${what} must be base64`);
  return new Uint8Array(Buffer.from(s, "base64"));
};

/** Checks the signature against the payload this server issued. The key comes from `address`, never from the request. */
export async function verifySiws(b: any): Promise<{ address: string; verified: true; session: string; seeker: boolean; skr: string | null }> {
  const addr = typeof b?.address === "string" ? b.address : "";
  if (!isMint(addr)) throw new HttpError(400, "address is invalid");
  if (typeof b?.nonce !== "string" || !/^[0-9a-f]{32}$/.test(b.nonce)) throw new HttpError(401, "invalid, reused or expired nonce");
  const signature = fromB64(b.signature, "signature");
  const signedMessage = fromB64(b.signedMessage, "signedMessage");
  if (signature.length !== 64) throw new HttpError(400, "signature must be 64 bytes");
  const publicKey = getBase58Encoder().encode(addr);
  if (publicKey.length !== 32) throw new HttpError(400, "address is invalid");

  // Consume first: a nonce works once, whatever the outcome.
  const hit = issued.get(b.nonce);
  issued.delete(b.nonce);
  if (!hit || hit.exp < Date.now()) throw new HttpError(401, "invalid, reused or expired nonce");

  let ok = false;
  try {
    ok = verifySignIn({ ...hit.payload, address: addr } as any, { account: { address: addr, chains: [], features: [], publicKey } as any, signature, signedMessage });
  } catch {}
  if (!ok) throw new HttpError(401, "signature is invalid");
  // The session lets this wallet use what needs proof of holding it: paying.
  return { address: addr, verified: true, session: issueSession(addr), ...(await getSeeker(addr)) };
}

let rpcClient: ReturnType<typeof createSolanaRpc> | null = null;
const rpcFor = () => {
  const url = process.env.SOLANA_RPC_URL;
  if (!url) throw new HttpError(503, "Solana RPC is not configured");
  return (rpcClient ??= createSolanaRpc(url));
};

/** Holds a Seeker Genesis Token (Token-2022, checked by the Solana Mobile package). false when the RPC call fails. */
export async function hasSeeker(addr: string): Promise<boolean> {
  return cached(`sgt:${addr}`, LOOKUP_TTL_MS, async () => (await getSeekerGenesisTokens(rpcFor(), toAddress(addr))).length > 0).catch(() => false);
}

/** Primary .skr name of the wallet, else the first one it owns. null when none or when the lookup fails. */
export async function getSkr(addr: string): Promise<string | null> {
  return cached(`skr:${addr}`, LOOKUP_TTL_MS, async () => {
    const a = toAddress(addr);
    return (await getPrimarySkrDomain(rpcFor(), a)) ?? (await getSkrDomains(rpcFor(), a))[0] ?? null;
  }).catch(() => null);
}

export async function getSeeker(addr: string): Promise<{ seeker: boolean; skr: string | null }> {
  if (!isMint(addr)) throw new HttpError(400, "invalid wallet address");
  const [seeker, skr] = await Promise.all([hasSeeker(addr), getSkr(addr)]);
  return { seeker, skr };
}
