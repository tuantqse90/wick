import { cached, HttpError, isMint, nz, num, pmap } from "./lib";
import { cg, getToken, lite, type Token } from "./cg";

const PRICE_TTL = 20_000;

/** Live USD price and 24h change for up to 60 mints. Mints CoinGecko does not know are left out. */
export async function getPrices(raw: string): Promise<Record<string, { price: number; change24h: number }>> {
  const mints = [...new Set(raw.split(",").map((s) => s.trim()).filter(Boolean))];
  if (!mints.length || mints.length > 60) throw new HttpError(400, "mints must list 1 to 60 mint addresses");
  if (!mints.every(isMint)) throw new HttpError(400, "mints contains an invalid address");
  const chunks: string[][] = [];
  for (let i = 0; i < mints.length; i += 30) chunks.push(mints.slice(i, i + 30));
  const out: Record<string, { price: number; change24h: number }> = {};
  await pmap(chunks, 2, async (ch) => {
    const list = ch.join(",");
    const d = await cached(`px:${list}`, PRICE_TTL, () => cg(`/onchain/simple/networks/solana/token_price/${list}?include_24hr_price_change=true`));
    const a = d?.data?.attributes ?? {};
    for (const m of ch) {
      const price = num(a.token_prices?.[m]);
      if (price !== null) out[m] = { price, change24h: nz(a.h24_price_change_percentage?.[m]) };
    }
    // The onchain endpoint returns null for some listed coins (USDC); the coin-level endpoint knows them.
    const missing = ch.filter((m) => !out[m]);
    if (!missing.length) return;
    const ml = missing.join(",");
    const c = await cached(`pxc:${ml}`, PRICE_TTL, () => cg(`/simple/token_price/solana?contract_addresses=${ml}&vs_currencies=usd&include_24hr_change=true`)).catch(() => null);
    for (const m of missing) {
      const e = c?.[m] ?? c?.[m.toLowerCase()];
      const price = num(e?.usd);
      if (price !== null) out[m] = { price, change24h: nz(e?.usd_24h_change) };
    }
  });
  return out;
}

// SKR is the Solana Mobile token. The mint is the one printed in the Solana Mobile docs
// (docs.solanamobile.com/solana-mobile-stack/skr) and listed by CoinGecko as "seeker".
// SKR_MINT can override it; either way the token must report symbol SKR on CoinGecko or the route 404s.
const SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3";
export async function getSkrToken(): Promise<Token> {
  const mint = process.env.SKR_MINT || SKR_MINT;
  if (!isMint(mint)) throw new HttpError(404, "SKR mint is not configured");
  const t = lite((await getToken(mint)).token);
  if (t.symbol.toUpperCase() !== "SKR") throw new HttpError(404, "configured mint is not SKR");
  return t;
}
