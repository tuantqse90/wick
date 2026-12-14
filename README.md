<p align="center"><img src="docs/hero.png" alt="Wick: scan to pay, then trade" width="100%"></p>

<h1 align="center">Wick</h1>

<p align="center"><b>Pay a shop's QR code in USDC across Southeast Asia, then trade the long tail of Solana.<br>A native Android app for the Solana Seeker.</b></p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-native-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Native Android">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose">
  <img src="https://img.shields.io/badge/Solana%20Mobile-Seeker%20Connect-9945FF?style=flat-square&logo=solana&logoColor=white" alt="Solana Mobile, Seeker Connect">
  <img src="https://img.shields.io/badge/Market%20data-Coingecko%20API-8DC63F?style=flat-square" alt="Market data by the Coingecko API">
  <img src="https://img.shields.io/badge/QR%20payments-Gaian-5468FF?style=flat-square" alt="QR payments by Gaian">
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download the APK</b></a>&nbsp;&nbsp;&nbsp;
  <a href="https://youtu.be/ThjZ6DiE7QI"><b>Demo video</b></a>&nbsp;&nbsp;&nbsp;
  <a href="#try-it">Try it</a>&nbsp;&nbsp;&nbsp;
  <a href="#how-coingecko-api-is-used">Coingecko API</a>&nbsp;&nbsp;&nbsp;
  <a href="#how-solana-mobile-is-used">Solana Mobile</a>&nbsp;&nbsp;&nbsp;
  <a href="#how-gaian-is-used">Gaian</a>&nbsp;&nbsp;&nbsp;
  <a href="#setup">Setup</a>&nbsp;&nbsp;&nbsp;
  <a href="#status">Status</a>
</p>

Built for the Long Tail hackathon (Coingecko and Superteam), **Seeker Mobile Apps** track.

<table>
  <tr><td width="170"><b>Pay</b></td><td>Point the camera at a shop's QR code: VietQR, PromptPay, QRIS or QR Ph. Pay the bill in USDC from your own wallet, through Gaian, priced next to the Coingecko market rate.</td></tr>
  <tr><td width="170"><b>Trade</b></td><td>Four bands of Solana, from the majors down to tokens under $1M. A safety read before you buy, price alerts, live charts and one buy screen. Every market number comes from the Coingecko API.</td></tr>
  <tr><td width="170"><b>Sign</b></td><td>Seeker Connect. Your wallet signs every payment and every swap, and Wick never holds a key.</td></tr>
</table>

<p align="center"><a href="https://youtu.be/ThjZ6DiE7QI"><b>Watch the demo video</b></a></p>

## Scan to pay

<p align="center"><img src="docs/demo.gif" alt="Scanning a code on a counter, then the pay screen for VietQR, PromptPay, QRIS and QR Ph" width="100%"></p>

- **One scan, four countries.** VietQR in Vietnam, PromptPay in Thailand, QRIS in Indonesia, QR Ph in the Philippines. Wick shows who gets paid before you type anything.
- **The bill in local money.** Type the amount in dong, baht, rupiah or pesos. Gaian prices it in USDC, and the Coingecko market rate for the same currency sits next to Gaian's rate.
- **Your wallet pays.** One slide hands the USDC transfer to your wallet through Seeker Connect.
- **Paid means paid.** Wick says paid only when Gaian reports that the money reached the account.

<table align="center">
  <tr><th>Scan a shop's code</th><th>Pay</th><th>Identity check</th></tr>
  <tr>
    <td><img src="docs/pay.gif" alt="Scan to pay" width="280"></td>
    <td><img src="docs/10-pay.png" alt="Pay" width="280"></td>
    <td><img src="docs/11-identity.png" alt="Identity check" width="280"></td>
  </tr>
</table>

The Pay pictures are against Gaian's sandbox, where no money moves, and the identity check is Gaian's own hosted page. The VietQR code is the sample from Gaian's sandbox guide. The PromptPay, QRIS and QR Ph codes are test codes written for this project in each scheme's format, with made up shops; Gaian's sandbox reads them, and the rates on screen are live. See [Status](#status) for what has and has not been run.

## Then trade

<p align="center"><img src="docs/trade.png" alt="Home with four bands, the Safety tab, a live chart and the buy screen" width="100%"></p>

<table>
  <tr><td width="170"><b>Four bands</b></td><td>Home cuts Solana by market cap: Majors, Mid, Tail, Deep. Each list sorts by gainers, losers, volume, cap or newest, with the day's tail movers on top.</td></tr>
  <tr><td width="170"><b>Scan before you buy</b></td><td>Open the camera on a token's QR code, a Solana Pay link or a pasted address. Wick lands on the token with its Safety tab open.</td></tr>
  <tr><td width="170"><b>Safety</b></td><td>Seven signals in plain words: can more be minted, can your tokens be frozen, how it launched, what the top 10 wallets hold, liquidity, how long it has traded, and how much of today's trading is selling.</td></tr>
  <tr><td width="170"><b>Price alerts</b></td><td>Pick a price on any token. The phone checks it against Coingecko and sends a notification with a Buy button when it is reached. The bell on Home lists every alert.</td></tr>
  <tr><td width="170"><b>Live charts</b></td><td>15m, 1H, 4H and 1D per token, as a line or as candles, with a live last price. Touch the chart to read any point.</td></tr>
  <tr><td width="170"><b>One buy screen</b></td><td>Type the dollars on a number pad or tap a preset. A live Jupiter quote sits under the amount with its route and price impact. Selling takes a share of what you hold.</td></tr>
  <tr><td width="170"><b>Slide, sign, done</b></td><td>One slide hands the transaction to your wallet. Wick waits for Solana to confirm before it says bought.</td></tr>
  <tr><td width="170"><b>Wallet</b></td><td>Balances and holdings priced by Coingecko, a QR to receive, and a receipt with the signature for every swap and payment.</td></tr>
  <tr><td width="170"><b>Home screen widget</b></td><td>Wallet value and biggest holdings on the home screen, or what is trending when the wallet is empty.</td></tr>
  <tr><td width="170"><b>Ask</b></td><td>Plain questions about the market, answered from the same live data: movers, volume, newest tokens, a safety read on any token, your own holdings.</td></tr>
</table>

<table align="center">
  <tr><th>Scan before you buy</th><th>Price alert</th><th>Alert reached</th></tr>
  <tr>
    <td><img src="docs/scan.gif" alt="Scan" width="280"></td>
    <td><img src="docs/5-alert.png" alt="Alert" width="280"></td>
    <td><img src="docs/9-notification.png" alt="Notification" width="280"></td>
  </tr>
</table>

<details>
<summary><b>More screenshots</b></summary>
<br>

<table align="center">
  <tr><th>Home</th><th>Safety</th><th>Token</th></tr>
  <tr>
    <td><img src="docs/2-home.png" alt="Home" width="280"></td>
    <td><img src="docs/4-safety.png" alt="Safety" width="280"></td>
    <td><img src="docs/3-token.png" alt="Token" width="280"></td>
  </tr>
</table>

<table align="center">
  <tr><th>Buy</th><th>Verified wallet</th><th>Widget</th></tr>
  <tr>
    <td><img src="docs/6-buy.png" alt="Buy" width="280"></td>
    <td><img src="docs/8-wallet.png" alt="Wallet" width="280"></td>
    <td><img src="docs/7-widget.png" alt="Widget" width="280"></td>
  </tr>
</table>

<table align="center">
  <tr><th>PromptPay</th><th>QRIS</th><th>QR Ph</th></tr>
  <tr>
    <td><img src="docs/12-promptpay.png" alt="PromptPay" width="280"></td>
    <td><img src="docs/13-qris.png" alt="QRIS" width="280"></td>
    <td><img src="docs/14-qrph.png" alt="QR Ph" width="280"></td>
  </tr>
</table>

</details>

Every picture on this page is the app on an Android emulator with live data and an empty test wallet. The two wide pictures and the animation set those recordings on a drawn phone (`demo/render.mjs`). The Buy picture is from the debug build, which lets an empty wallet reach the slider; the release build asks for cash first.

Why a phone: the camera reads the code off a counter, a screen or a poster, the notification reaches you when you are not looking, the widget sits on the home screen, and the wallet that signs is the one in your pocket.

## How Coingecko API is used

Coingecko is the source of market data in Wick: every price, chart and list, and the signals behind Safety. The app calls the Wick server, and the server calls Coingecko (Pro plan, including the onchain endpoints).

| Endpoint | Used for |
| --- | --- |
| `/coins/markets` | Majors, Mid and Tail bands: Solana ecosystem coins by market cap, with sparklines |
| `/coins/list` | Matching each Coingecko coin to its Solana mint address |
| `/onchain/pools/megafilter` | Deep band: live Solana pools under $1M FDV, filtered by liquidity, volume and trade count |
| `/onchain/networks/solana/tokens/{address}` and `/info` | Token page and Safety: holders, top 10 share, GeckoTerminal score, mint and freeze authority, launchpad details |
| `/onchain/networks/solana/tokens/{address}/pools` | The main pool: liquidity, pool age, and the day's buys and sells for Safety |
| `/onchain/networks/solana/pools/{pool}/ohlcv/{timeframe}` | Candles |
| `/onchain/networks/solana/pools/{pool}/trades` | Recent trades |
| `/onchain/networks/solana/trending_pools`, `/new_pools` | Trending and newest tokens, the widget, and more of the Deep band |
| `/onchain/search/pools` | Search |
| `/onchain/simple/networks/solana/token_price/{addresses}`, `/simple/token_price/solana` | Spot prices for alerts, wallet pricing and the widget |
| `/onchain/networks/solana/tokens/multi/{addresses}` | Names and logos for wallet holdings |
| `/simple/price` (USDC in VND, THB, IDR, PHP and more) | Pay: the market rate shown under the bill, next to the rate Gaian quotes, so the cost of paying is in plain sight |

- **Attribution.** Every place that shows Coingecko data carries "Powered by Coingecko API" next to the data, as the [attribution guide](https://brand.coingecko.com/resources/attribution-guide) asks, and inside the app a tap on it opens Coingecko. That covers Welcome, Home, the token page with its Safety tab, the alert sheet and its notification, the buy screen, the pay screen, Search, Wallet, Ask and the widget.
- **The key stays on the server.** The APK holds only the address of the Wick server (`wick.apiBase` in `android/gradle.properties`). The Coingecko key lives in `server/.env`, which is not in git. `server/.env.example` lists the variables with no values.
- Where Coingecko has no authority data for a token, the server reads the mint account from Solana directly.
- The Safety thresholds are rules of thumb, not advice: top 10 wallets under 30%, liquidity of at least $25K, a pool at least 72 hours old, and sells at most 60% of the day's trades (with at least 20 trades to judge by).

## How Solana Mobile is used

- **Started from the official template.** The project was scaffolded with `npx solana-mobile@latest create wick --template kotlin-compose-minimal`. The Gradle setup, the version catalog, `MainActivity`, `MainViewModel` with its Seeker Connect client, the Material theme and the test folders are that template, extended.
- **Native Kotlin and Jetpack Compose.** No web view.
- **Seeker Connect** (`com.solanamobile:seeker-connect` 0.2.0, which runs Mobile Wallet Adapter underneath) is the only way Wick talks to a wallet. See `android/app/src/main/java/com/wick/MainViewModel.kt`.
  - **Sign in**: `signIn` connects and signs a Sign in with Solana message in one wallet prompt. The server issued the message and checks the signature (`POST /v1/siws/nonce`, `POST /v1/siws/verify`). It moves nothing and costs nothing, so it works on an empty wallet.
  - **Swap**: `signAndSendTransactions` hands the wallet an unsigned Jupiter swap. The wallet signs and sends; Wick then polls Solana until the transaction is confirmed.
  - `restore` brings a returning person back without opening the wallet, and `walletAvailability` tells Wick whether it is on Solana Mobile hardware.
  - The connect control is Seeker Connect's own `SeekerConnectButton`, and its progress and error cards (`SeekerConnectDialogs`) sit over every screen.
- **Seeker Genesis Token.** After sign in the server looks for a Seeker Genesis Token in the verified wallet with `@solana-mobile/skr-genesis-token`. A wallet that holds one is shown as a Seeker owner. The check runs on the server, after the signature, never in the app.
- **.skr names.** A wallet with a `.skr` name is shown by that name (`@solana-mobile/skr-domain`).
- **SKR.** The Solana Mobile token sits at the top of Home, one tap from its chart, its safety read and a buy.
- **Ready for the dApp Store.** The release build is a signed APK (not a bundle) of about 6 MB, with a signing key kept outside the repository. `store/` holds the icon, banner and screenshots. The server serves the privacy policy, the terms and a Digital Asset Links file so a wallet can verify the app behind the name. It is not listed on the dApp Store yet.
- **Mainnet.** Wick runs against Solana mainnet (`solana:mainnet`).

## How Gaian is used

Pay turns a shop's or a bank's QR code into a USDC payment through [Gaian](https://gaian.network), API v2. Gaian's markets in Southeast Asia are Vietnam, Thailand, Indonesia and the Philippines, and Wick names each code by its scheme: VietQR, PromptPay, QRIS, QR Ph. Every call goes from the Wick server (`server/src/pay.ts`), signed with HMAC-SHA256 the way Gaian's gateway asks. The key pair never reaches the APK.

| Gaian endpoint | Used for |
| --- | --- |
| `GET /api/v2/exchange-rate` | Local currency per USDC, shown before there is a quote |
| `POST /api/v2/parseQr` | Who a scanned code pays: name, bank, account, country, and the amount when the code fixes one |
| `POST /api/v2/users`, `POST /api/v2/users/{id}/wallets`, `GET /api/v2/users/wallet/{address}` | One Gaian user per signed in wallet |
| `GET /api/v2/users/{id}`, `GET /api/v2/users/{id}/markets`, `POST /api/v2/users/{id}/kyc-url` | Where the payer stands with the identity check, and the link to Gaian's hosted check |
| `POST /api/v2/quote` | A price in USDC that holds for two minutes |
| `POST /api/v2/orders` | The deposit address and the unsigned USDC transfer |
| `POST /api/v2/orders/{id}/verify`, `GET /api/v2/orders/{id}` | Telling Gaian which transaction paid, then following the order to its end |

- **The wallet pays.** The transfer Gaian builds goes to the wallet through Seeker Connect (`signAndSendTransactions`), the same way a swap does. The server never holds a key.
- **Proof before paying.** Every pay call that touches a payer needs the session the server hands out when the wallet signs in with Solana, so nobody can open a payment account for a wallet they do not hold. Quote and order ids are sealed to the wallet they were made for (`server/src/session.ts`).
- **A real code or nothing.** Text counts as a payment code only when it is an EMVCo merchant code whose CRC-16 checksum holds. The app checks it (`Qr.isPayCode`) and the server checks it again.
- **Paid means paid.** The result screen says "Sent" when the wallet returns a signature, "Paying out" when Gaian has seen the transfer, and "Paid" only when Gaian reports the order completed.
- **Identity check.** Gaian asks each payer to pass its identity check once. Until then a quote comes back as that check, and Pay shows **Verify identity**, which opens Gaian's hosted flow.

## Try it

1. Install the APK on a Seeker, or on any Android phone or emulator with a Solana wallet. On an emulator, Solana Mobile's Fake Wallet works: `npx solana-mobile@latest device install fakewallet`.
2. Open Wick and tap **Sign in with Seeker**. The wallet opens; approve. Wick lands on Home, and the Wallet tab shows **Verified**. No funds needed.
3. To pay: the **Scan** tab (or **Wallet**, then **Pay**), and point the camera at a shop's QR code. `demo/pay-poster-*.png` are four codes to try, one per country. The first payment from a wallet goes through Gaian's identity check.
4. To trade, with some USDC in the wallet: open any token, tap **Buy**, type an amount, then slide. The wallet opens again to sign and send the swap.

With an empty wallet the buy screen says **Add cash** and leads to the address to fund, since a swap with nothing to spend would only fail.

## Setup

Server (Bun 1.3 or newer):

```
cd server
bun install
cp .env.example .env      # then fill in the keys
bun src/index.ts          # http://localhost:7733
bun scripts/smoke.ts      # checks every endpoint against live data
```

App, on an emulator or a phone (JDK 21 and the Android SDK, platform 37):

```
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # the QR reader, the address parser and the payment code check
```

`COINGECKO_API_KEY` and `SOLANA_RPC_URL` are required. Pay also needs `GAIAN_API_KEY` and `GAIAN_API_SECRET`: without a Gaian key pair the pay endpoints answer 503 and the rest of the app works as before. A sandbox pair from Gaian's client portal is enough to try Pay; `GAIAN_BASE_URL` picks sandbox (the default) or production.

The app finds the server through one Gradle property. The default, `http://10.0.2.2:7733`, is the host machine as seen from the emulator. For a phone, pass the public address (the APK in Releases was built with `https://wick.nerfdev.com`):

```
./gradlew :app:assembleRelease -Pwick.apiBase=https://your.host
```

A signed release needs a keystore. `android/app/build.gradle.kts` reads `~/.config/wick/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), or the file named by `-Pwick.keystore=`.

## How it fits together

```mermaid
flowchart LR
  wallet["Wallet<br/>Seed Vault on a Seeker"]
  app["Wick app<br/>Kotlin, Jetpack Compose"]
  server["Wick server<br/>Bun, Hono"]
  sol[("Solana mainnet")]
  cg["Coingecko API<br/>prices, pools, candles, holders"]
  jup["Jupiter Swap API<br/>quotes, unsigned swaps"]
  gaian["Gaian API<br/>QR codes, quotes, orders"]
  rpc["Solana RPC<br/>balances, confirmations"]
  ai["Anthropic API<br/>optional, behind Ask"]

  app <-->|Seeker Connect| wallet
  wallet -->|signs and sends| sol
  app -->|HTTPS, JSON| server
  server --> cg
  server --> jup
  server --> gaian
  server --> rpc
  server -.-> ai
```

The server holds the API keys and builds unsigned transactions. It never holds a private key. The wallet signs and sends.

## What the track asks for

| The track asks for | In Wick |
| --- | --- |
| A start from the official template | `android/` is `npx solana-mobile@latest create wick --template kotlin-compose-minimal`, extended |
| A native Android app | Kotlin and Jetpack Compose, no web view |
| A wallet flow that works from the APK | Sign in with Solana, and sign and send, both through Seeker Connect. See [Try it](#try-it) |
| The Coingecko API at the core, with attribution | [How Coingecko API is used](#how-coingecko-api-is-used) |
| API keys kept out of the APK | Keys live in `server/.env`. The APK holds only the server's address, and the release APK was searched for every value in that file |
| Mainnet or devnet | Solana mainnet |
| Built during the hackathon | [Built during the hackathon](#built-during-the-hackathon) |
| An installable APK | [Releases](../../releases/latest) |

## Status

- The APK in [Releases](../../releases/latest) talks to the Wick server at `https://wick.nerfdev.com`. That pair was run on the emulator with the Fake Wallet: the wallet checks Wick against the server's `assetlinks.json` and shows "Verification successful", the server checks the signed message and the Wallet tab shows Verified, Home loads live data, and the camera reads a PromptPay test code into the pay screen with both rates.
- Tested on an Android 15 emulator with Solana Mobile's Fake Wallet. On the signed release build: sign in and server verification, Home, token, Trades, Safety, the camera scan, Search, Ask, the widget, and real price alerts, including ones that arrived from the background pass while Wick was closed and a notification whose Buy button opened the buy screen. With an empty wallet that screen asks for cash, as it should. On the debug build, the same plus a declined request and sign and send.
- Not yet run on a physical Seeker. The test wallet holds no Seeker Genesis Token and no `.skr` name, so those two paths were exercised only up to the server answering "none".
- The Fake Wallet can simulate sending a transaction. Wick then shows "Sent, Solana is confirming it" and never claims a swap that Solana did not confirm. A real swap has not been run: it needs a funded wallet.
- Pay was tested against Gaian's sandbox on the emulator: live rates, codes in four formats read by the camera (Gaian's sample VietQR, and test codes in the PromptPay, QRIS and QR Ph formats with made up shops), the payer created and its wallet linked, and the identity check with its hosted link. The sandbox gives no quote until a person has passed that check, which has not been done yet. So the quote, the order, the wallet prompt, verify and the result screens were exercised only against `server/scripts/gaian-mock.ts`, a stand-in that answers with the shapes in Gaian's public reference. No payment has been made through Gaian, in sandbox or in production.
- Alerts are checked by the phone: every half minute while Wick is open, and about every 15 minutes in the background (WorkManager). There is no push server.
- Ask answers from a rule based reader over live data. With `ANTHROPIC_API_KEY` set on the server it uses Claude with the same data as tools.
- Wick adds no fee to a swap.

## Built during the hackathon

The app and the server in this repository were written during the hackathon window, 1 to 15 December 2026, starting from the official Solana Mobile template.

The look is not new. The colours, the typeface and the shapes of the controls follow an earlier app by the same author, redrawn here in Jetpack Compose. The typeface is Figtree, under the SIL Open Font License (`android/licenses/Figtree-OFL.txt`).

## Layout

```
android/   the app, scaffolded from the kotlin-compose-minimal template
server/    the API, plus the landing, privacy and terms pages
demo/      the walkthrough video: the recorder (record.sh), the narration, and the stage that cuts the film (render.mjs, stage.html)
docs/      pictures for this page
store/     icon, banner and screenshots for the dApp Store
tools/     notes for testing against a wallet on an emulator
```
