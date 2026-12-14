# Testing the wallet flow on an emulator

Wick talks to a wallet through Seeker Connect. Without a Seeker, Solana Mobile's Fake Wallet stands in.

The quick way:

```sh
npx solana-mobile@latest device install fakewallet
```

Or build it from source, as below. Source: `mobile-wallet-adapter/` (a shallow clone of solana-mobile/mobile-wallet-adapter, not in git).
Package `com.solana.mobilewalletadapter.fakewallet`, launcher `.MainActivity`
(MWA entry: `.MobileWalletAdapterActivity`, scheme `solana-wallet:`).

## Build and install
```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ANDROID_SDK_ROOT=$ANDROID_HOME
ADB=$ANDROID_HOME/platform-tools/adb
cd tools/mobile-wallet-adapter/android
./gradlew :fakewallet:assembleV1Debug          # (assembleDebug builds both flavors; ~3 min first time)
$ADB -s emulator-5554 install -r fakewallet/build/outputs/apk/v1/debug/fakewallet-v1-debug.apk
$ADB shell am start -n com.solana.mobilewalletadapter.fakewallet/.MainActivity
```
Flavors: `v1` (protocol V1, app name "Fake Wallet app") and `legacy` (app name "Fake Wallet App (Legacy)",
same package, so only one can be installed at a time). Use v1.
Optional fake dapp for self-test: `./gradlew :fakedapp:assembleDebug`, APK `fakedapp/build/outputs/apk/debug/fakedapp-debug.apk`,
package `com.solana.mobilewalletadapter.fakedapp`.

Localnet: wallet maps cluster/chain `localnet` to http://localhost:8899 -> run `$ADB reverse tcp:8899 tcp:8899`.

## Approving requests with adb (screen 1080x2424)
The wallet opens as `MobileWalletAdapterActivity` on top of the dapp. Check with
`$ADB shell dumpsys window | grep mCurrentFocus`. Coordinates below were verified with the fakedapp;
layouts are fixed (not scrollable), but verify with a dump if the text above the buttons wraps differently:
```sh
$ADB shell uiautomator dump /sdcard/u.xml >/dev/null; $ADB shell cat /sdcard/u.xml | grep -o 'text="[^"]\+"[^>]*bounds="[^"]*"'
```
| Screen | Button | tap x y |
|---|---|---|
| Sign in with Solana (Wick's sign in) | SIGN IN | 153 1446 |
| Authorize dapp | AUTHORIZE | 208 1023 |
| Authorize dapp | DECLINE | 913 1023 |
| Authorize dapp | AUTHORIZE X3 (3 accounts) | 540 1256 |
| Sign transaction(s) / message(s) | AUTHORIZE (signs) | 208 678 |
| Sign transaction(s) / message(s) | DECLINE | 913 678 |
| Send (only for sign_and_send, 2nd screen after AUTHORIZE) | SIMULATE SUBMITTED | 540 611 |
| Send | SIMULATE SUBMIT FAILED | 540 760 |
| Send | SEND TRANSACTION TO CLUSTER (real RPC) | 540 909 |

Better and layout-proof: find a button by its label in the uiautomator dump and tap the centre of its bounds.
Wait ~3 s after each tap. Sign-and-send is two taps: AUTHORIZE (signs locally), then one of the three Send buttons.

## Testing Pay

Pay needs `GAIAN_API_KEY` and `GAIAN_API_SECRET` in `server/.env`. A sandbox pair is enough.

- The camera on the emulator reads whatever picture hangs on its virtual wall: `adb emu virtualscene-image wall "$PWD/demo/pay-poster-vn.png"` puts Gaian's sandbox VietQR there, `demo/qr-poster.png` puts the SKR code back. `pay-poster-th.png`, `-id.png` and `-ph.png` are test codes in the PromptPay, QRIS and QR Ph formats, with made up shops and valid checksums; the same strings are in `server/scripts/smoke.ts`.
- The virtual room loads a new picture only while the camera is on, and the scanner reads the old one first. After changing the poster, open Scan once, go back, and scan again.
- Gaian's sandbox gives no quote until the payer has passed its identity check. Pay then shows **Verify identity**, which opens the hosted check. In the sandbox that page offers "Choose a test result", and a person still has to walk through its steps.
- The Fake Wallet makes a new account each time it authorizes, and each wallet is its own Gaian payer. A check passed for one account does not carry to the next.
- To exercise what comes after the check without it: `bun scripts/gaian-mock.ts` in `server/`, then start the server with `GAIAN_BASE_URL=http://127.0.0.1:7799`. The stand-in answers with the shapes from Gaian's reference, checks the request signature, and hands out a transfer from the payer's token account to itself with a blockhash no cluster knows. An amount of 66,000 ends in failure. Nothing it shows is a payment.
- On the Fake Wallet's sign in screen the buttons move with the length of the message, so tap SIGN IN by its label, not by position.
