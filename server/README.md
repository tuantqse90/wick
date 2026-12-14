# Wick server

Small Bun + Hono API behind the Wick Android app. Data comes from CoinGecko (Pro REST + onchain/GeckoTerminal), Solana JSON-RPC and Jupiter. No database; in-memory TTL cache (markets 60s, token 30s, ohlcv 20s, wallet 15s) with in-flight de-duplication and stale-on-error.

## Run

    bun install
    cp .env.example .env   # fill in the values
    bun src/index.ts       # listens on 0.0.0.0:$PORT (default 7733)
    bun scripts/smoke.ts   # BASE=http://localhost:7733 by default

## Env

| var | notes |
| --- | --- |
| COINGECKO_API_KEY, COINGECKO_PLAN | required, plan is `pro` (use `demo` for a demo key) |
| SOLANA_RPC_URL | required for wallet and quote decimals |
| JUPITER_API_KEY | optional; keyless tier is used when empty, 503 if Jupiter rejects keyless traffic |
| ANTHROPIC_API_KEY, ASK_MODEL | optional; enables the tool-use brain for /v1/ask (default model claude-sonnet-5-5), otherwise a deterministic router answers |
| SITE_URL | public base URL of the server, used as the Sign-in-with-Solana domain and uri (default `https://wick.nerfdev.com`) |
| SKR_MINT | optional; overrides the SKR mint used by `/v1/skr` |
| ANDROID_CERT_SHA256 | optional; SHA-256 fingerprint of the APK signing key. Set it and `/.well-known/assetlinks.json` lets wallets verify the app |
| PORT | default 7733 |

## Endpoints

- GET /health
- GET /v1/bands
- GET /v1/token/:mint
- GET /v1/token/:mint/ohlcv?tf=15m|1h|4h|1d
- GET /v1/search?q=
- GET /v1/trending
- GET /v1/wallet/:pubkey
- GET /v1/quote?in=&out=&amount=&slippageBps=100
- POST /v1/swap  { quote, userPublicKey }
- POST /v1/ask   { question, wallet? }
- POST /v1/siws/nonce  returns the Sign-in-with-Solana payload to sign (single use, valid 5 minutes)
- POST /v1/siws/verify  { address, nonce, signature, signedMessage }, both base64; returns `{ address, verified, seeker, skr }`, 401 on a bad or reused nonce or signature
- GET /v1/seeker/:pubkey  `{ seeker, skr }`: Seeker Genesis Token held, and the wallet's `.skr` name (cached 10 minutes; `false`/`null` if the lookup fails)
- GET /v1/prices?mints=a,b,c  1 to 60 mints; `{ prices: { [mint]: { price, change24h } } }`, unknown mints are omitted (cached 20s)
- GET /v1/skr  the SKR token in the same shape as `/v1/bands`

Errors are `{ "error": string }` with a 4xx/5xx status.
