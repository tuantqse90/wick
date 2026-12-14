import { createHmac, randomBytes, timingSafeEqual } from "node:crypto";
import { HttpError, isMint } from "./lib";

// A signed in wallet gets a session: the address and an expiry, signed by the server. Paying needs one, so nobody
// can open a payment account for a wallet they have not proved they hold.
// Without SESSION_SECRET the key is made at start, and sessions end when the server restarts.
const SECRET = process.env.SESSION_SECRET || randomBytes(32).toString("hex");
const TTL_MS = 30 * 24 * 3600_000;
const mac = (s: string) => createHmac("sha256", SECRET).update(s).digest("base64url");

export function issueSession(address: string): string {
  const body = `${address}.${Date.now() + TTL_MS}`;
  return `${body}.${mac(body)}`;
}

/** The wallet a request speaks for, from its `Authorization: Bearer` header. Throws 401 when there is none. */
export function sessionWallet(header: string | undefined | null): string {
  const token = (header ?? "").replace(/^Bearer\s+/i, "").trim();
  const [address, exp, sig] = token.split(".");
  if (!address || !exp || !sig || !isMint(address)) throw new HttpError(401, "Sign in to pay");
  const want = Buffer.from(mac(`${address}.${exp}`));
  const got = Buffer.from(sig);
  if (want.length !== got.length || !timingSafeEqual(want, got) || Number(exp) < Date.now()) throw new HttpError(401, "Sign in to pay");
  return address;
}

/** Ties an id from a payment partner to the wallet it was made for, so only that wallet can use it later. */
export const seal = (kind: string, id: string, wallet: string) => `${id}.${mac(`${kind}:${id}:${wallet}`)}`;
/** The partner's id out of a sealed one, or 404 when it was not made for this wallet. */
export function unseal(kind: string, sealed: unknown, wallet: string): string {
  const s = typeof sealed === "string" ? sealed : "";
  const cut = s.lastIndexOf(".");
  const id = cut > 0 ? s.slice(0, cut) : "";
  const want = Buffer.from(id ? seal(kind, id, wallet) : "");
  const got = Buffer.from(s);
  if (!id || !/^[A-Za-z0-9_-]{6,80}$/.test(id) || want.length !== got.length || !timingSafeEqual(want, got)) throw new HttpError(404, kind === "quote" ? "That quote ran out. Try again" : "No such payment");
  return id;
}
