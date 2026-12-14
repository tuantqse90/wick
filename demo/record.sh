#!/bin/zsh
# Records the demo scenes from the running emulator into raw/, one clip per scene (needs ffmpeg).
# Needs: the Wick server on :7733, the emulator started with `-camera-back virtualscene`, the debug app and
# Solana Mobile's Fake Wallet installed (npx solana-mobile@latest device install fakewallet).
#   ./record.sh          every scene; the alert scene waits for a real price alert to fire, which can take a while
#   ./record.sh main     every scene up to the alert notification (pay, bands, scan and rest, which also run on their own)
#   ./record.sh pay      the pay scenes, from a fresh install: four countries' codes, sign in, the identity check
#   ./record.sh alert    only the scenes from the alert notification on (the app must already be signed in)
#   ./record.sh buy      only the buy and sign scenes again
# The pay scenes need the server's Gaian key pair. They run against Gaian's sandbox, which stops a new payer at its
# identity check, so they end where that check opens.
# render.mjs fits each clip to its voice line and holds the last frame when a clip is short.
# Taps are for a 1080 x 2424 screen. The tab bar has no words on it, so its five places are tapped by position.
set -u
export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
cd "$(dirname "$0")"; mkdir -p raw
APP=com.wick
MACROS="$ANDROID_HOME/emulator/resources/macros"
# The tab bar: home, search, ask, scan, wallet.
TAB_Y=2256; T_HOME=158; T_ASK=540; T_SCAN=731; T_WALLET=922
# A token page: the bell and the chart controls (with the page scrolled to its top).
BELL="890 206"; CANDLES="993 1333"; TF_4H="360 1333"
# The buy screen: its pad is anchored to the bottom edge.
P50="413 1460"; DEL="872 2064"; K7="208 1913"; SLIDE_Y=2252

sh_() { adb shell "$@" </dev/null; }
tap() { sh_ input tap $1 $2; }
swipe() { sh_ input swipe $1 $2 $3 $4 $5; }
ui() { sh_ uiautomator dump /sdcard/u.xml >/dev/null 2>&1; sh_ cat /sdcard/u.xml; }
# pos "Text": the centre of the first thing on screen with exactly that text, as "x y".
# It reads nothing while something on screen never stops moving (a spinner, the scan line).
pos() {
  ui | python3 -c '
import sys, re, html
for m in re.finditer(r"<node[^>]*?text=\"([^\"]*)\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", sys.stdin.read()):
    if html.unescape(m.group(1)) == sys.argv[1]:
        a, b, c, d = map(int, m.groups()[1:]); print((a + c) // 2, (b + d) // 2); break' "$1"
}
tapt() { local p=$(pos "$1"); [ -n "$p" ] && tap ${=p} || { echo "  not on screen: $1"; return 1; } }
has() { [ -n "$(pos "$1")" ]; }
# Back out of whatever is open until Home is showing.
home() {
  sh_ am start -n $APP/.MainActivity >/dev/null; sleep 1.5
  for i in 1 2 3 4 5; do has "Tail movers" && return 0; sh_ input keyevent 4; sleep 1.2; done
  sh_ am start -n $APP/.MainActivity >/dev/null; sleep 2; has "Tail movers"
}
# The emulator's own recorder: a fixed 30 frames a second, so a screen that stops moving is still on film.
rec() { rm -f raw/$1.webm; adb emu screenrecord start --fps 30 --bit-rate 16000000 --time-limit $(($2 + 20)) "$PWD/raw/$1.webm" >/dev/null; sleep 0.5; }
fin() {
  adb emu screenrecord stop >/dev/null; sleep 1.2
  ffmpeg -v error -y -i raw/$1.webm -r 30 -c:v libx264 -crf 14 -preset fast -pix_fmt yuv420p raw/$1.mp4 </dev/null && rm -f raw/$1.webm
  echo "  $1 $(ffprobe -v error -show_entries format=duration -of csv=p=0 raw/$1.mp4)s"
}
open() { sh_ am start -a android.intent.action.VIEW -d "wick://$1" $APP >/dev/null 2>&1; }
alerts() { sh_ dumpsys notification --noredact | grep -oE "key=0\|$APP\|[-0-9]+" | sort -u; }

# Hangs a picture on the wall of the emulator's virtual room.
wall() { adb emu virtualscene-image wall "$PWD/$1" >/dev/null; sleep 3; }
# The room only loads a new picture while the camera is on, and a code already in view is read before that happens.
# So after a change of poster, scan off film until the pay screen shows the currency of the new code ("THB").
ready() {
  for i in 1 2 3 4 5 6; do
    tap $T_SCAN $TAB_Y; sleep 4
    if has "$1"; then sh_ input keyevent 4; sleep 2; return 0; fi
    sh_ input keyevent 4; sleep 2
  done
  echo "  the camera never showed the $1 code"; return 1
}

# Paying a shop's QR code, from a fresh install. Four posters take turns on the wall: Gaian's sandbox VietQR, and test
# codes in the PromptPay, QRIS and QR Ph formats (pay-poster-*.png). Ends signed in, on Home.
pay() {
  sh_ pm clear $APP >/dev/null
  sh_ pm grant $APP android.permission.CAMERA
  sh_ pm grant $APP android.permission.POST_NOTIFICATIONS
  sh_ cmd notification set_dnd priority
  wall pay-poster-vn.png
  adb emu automation play "$MACROS/Reset_position" >/dev/null
  sh_ am start -n $APP/.MainActivity >/dev/null; sleep 12
  tapt "Look around" || { echo "  the welcome screen is not up"; return 1; }
  sleep 3
  tap $T_SCAN $TAB_Y; sleep 8; sh_ input keyevent 4; sleep 1.5      # the camera's slow first start, off film

  # Vietnam: the camera walks to the code, the pay screen opens on who gets paid, then fifty thousand dong.
  rec p1 16; sleep 0.3; tap $T_SCAN $TAB_Y; sleep 0.9; adb emu automation play "$MACROS/Walk_to_image_room" >/dev/null; sleep 8.2
  tap ${=P50}; sleep 4.2; fin p1
  sh_ input keyevent 4; sleep 2

  # Thailand, Indonesia, the Philippines: the camera already faces the wall, so each code is read at once.
  for c in th:THB id:IDR ph:PHP; do
    wall pay-poster-${c%:*}.png; ready ${c#*:} || return 1
    rec p2${c%:*} 6; sleep 0.3; tap $T_SCAN $TAB_Y; sleep 2.0; tap ${=P50}; sleep 2.8; fin p2${c%:*}
    sh_ input keyevent 4; sleep 2
  done

  # Sign in from the pay screen: Seeker Connect opens the Fake Wallet, which signs the server's message.
  wall pay-poster-vn.png; ready VND || return 1
  tap $T_SCAN $TAB_Y; sleep 5; tap ${=P50}; sleep 2.5
  rec p3 14; sleep 0.8; tap 540 $SLIDE_Y; sleep 3.4; tapt "SIGN IN"; sleep 6.2; fin p3
  has "Verify identity" || echo "  WARNING: the pay screen does not ask for the identity check"

  # The identity check: Gaian's hosted page, in the browser.
  rec p4 10; sleep 0.8; tap 540 $SLIDE_Y; sleep 7.6; fin p4
  sh_ input keyevent 4; sleep 1; sh_ am start -n $APP/.MainActivity >/dev/null; sleep 2; sh_ input keyevent 4; sleep 1.5
  sh_ cmd notification set_dnd off
  wall qr-poster.png
}

# The four bands on Home. Needs a signed in wallet.
bands() {
  home || { echo "  Home is not up"; return 1; }
  local majors=$(pos "Majors") mid=$(pos "Mid") deep=$(pos "Deep") tail=$(pos "Tail") vol=$(pos "Volume") gain=$(pos "Gainers")
  rec 03 15; sleep 0.8; tap ${=majors}; sleep 1.7; tap ${=mid}; sleep 1.5; tap ${=deep}; sleep 1.5; tap ${=tail}; sleep 1.3; tap ${=vol}; sleep 1.3
  swipe 540 1900 540 1100 1300; sleep 1.2; swipe 540 1100 540 1900 1100; sleep 0.8; tap ${=gain}; sleep 1.2; fin 03
}

# Scan, the token page and setting an alert. Starts from anywhere in the app, ends on the SKR page.
scan() {
  # The emulator's camera walks across its virtual room to the poster with the SKR code on it.
  # The first time the camera opens on an emulator it takes seconds, so open it once off camera, facing away.
  home || { echo "  Home is not up"; return 1; }
  wall qr-poster.png
  adb emu automation play "$MACROS/Reset_position" >/dev/null; sleep 2
  tap $T_SCAN $TAB_Y; sleep 8; sh_ input keyevent 4; sleep 1.5
  # The code is read about seven seconds in; the page opens on Safety, and one swipe brings the seven lines up.
  rec 04 18; sleep 0.3; tap $T_SCAN $TAB_Y; sleep 0.9; adb emu automation play "$MACROS/Walk_to_image_room" >/dev/null; sleep 7.8
  swipe 540 1750 540 950 1200; sleep 6.0; fin 04
  has "Supply" || echo "  WARNING: the scan did not open the check"

  swipe 540 1000 540 1900 400; sleep 1; tapt "Overview"; sleep 1
  rec 05 9; sleep 0.5; tap ${=CANDLES}; sleep 1.5; swipe 240 1000 800 1000 3000; sleep 0.7; tap ${=TF_4H}; sleep 2.0; fin 05

  # The alert sheet sits at the bottom and grows with its list, so find the buttons before filming.
  tap ${=BELL}; sleep 2.5; local plus=$(pos "+1"); local setbtn=$(pos "Set alert"); tapt "Done"; sleep 1.2
  rec 06a 6; sleep 0.4; tap ${=BELL}; sleep 1.5; tap ${=plus}; sleep 1.0; tap ${=setbtn}; sleep 2.0; fin 06a
  has "Waiting" || echo "  WARNING: the alert was not set"
  tapt "Done"; sleep 1
}

# The widget, Ask and the closing shot.
rest() {
  # The widget: pinned off camera, then one press of Home.
  home; tap $T_WALLET $TAB_Y; sleep 2.5
  if ! sh_ dumpsys appwidget | awk '/^Widgets:/,/^Hosts:/' | grep -q "$APP"; then tap 764 220; sleep 2.5; tapt "Add to home screen"; sleep 3; fi
  # The launcher puts a new widget on its last page; leave it on that page so Home comes back to it.
  sh_ input keyevent 3; sleep 2; swipe 900 1200 200 1200 300; sleep 2
  sh_ am start -n $APP/.MainActivity >/dev/null; sleep 6
  rec 10 6; sleep 1.0; sh_ input keyevent 3; sleep 4.4; fin 10

  sh_ am start -n $APP/.MainActivity >/dev/null; sleep 2; tap $T_ASK $TAB_Y; sleep 2
  local q=$(pos "What is moving in the tail?")
  rec 11 9; sleep 0.8; tap ${=q}; sleep 7.4; fin 11

  tap $T_HOME $TAB_Y; sleep 2.5
  rec 12 11; sleep 0.6; swipe 540 1900 540 900 2400; sleep 1.0; swipe 540 900 540 1900 2200; sleep 4.0; fin 12
}

# A real alert: one percent either side of the four biggest movers in the tail, then wait for the market.
alert() {
  local before=$(alerts)
  curl -s localhost:7733/v1/bands | python3 -c '
import json, sys
for t in sorted(json.load(sys.stdin)["bands"][2]["tokens"], key=lambda t: -abs(t.get("change24h") or 0))[:4]: print(t["mint"])' > raw/movers.txt
  sh_ cmd notification set_dnd priority      # no banners while the script is tapping
  while read mint; do
    open "token/$mint"; sleep 6; tap ${=BELL}; sleep 2.5
    tapt "+1" && { sleep 0.6; tapt "Set alert"; sleep 1; }
    tapt "-1" && { sleep 0.6; tapt "Set alert"; sleep 1; }
    tapt "Done"; sleep 1
  done < raw/movers.txt
  sh_ cmd notification set_dnd off
  echo "  waiting for a price alert"
  local new=""
  for i in $(seq 1 120); do
    sleep 15; new=$(comm -13 <(echo "$before") <(alerts)); [ -n "$new" ] && break
  done
  [ -z "$new" ] && { echo "  no alert fired in 30 minutes"; return 1; }
  sleep 8                                    # let the banner leave the screen
  sh_ cmd statusbar expand-notifications; sleep 2; local buy=$(pos "Buy"); sh_ cmd statusbar collapse; sleep 1.5
  [ -z "$buy" ] && { echo "  the notification has no Buy button"; return 1; }

  rec 06b 7; sleep 0.5; swipe 540 8 540 1300 350; sleep 2.4; tap ${=buy}; sleep 3.4; fin 06b

  buy
}

# The buy screen, the slide and the wallet. Starts on the buy screen.
buy() {
  sh_ cmd notification set_dnd priority      # another alert landing mid take would cover the top of the screen
  # Fifty dollars from a preset, then seventy seven typed on the pad; the quote settles under the number.
  rec 07 11; sleep 0.8; tap ${=P50}; sleep 1.6; tap ${=DEL}; sleep 0.45; tap ${=DEL}; sleep 0.5; tap ${=K7}; sleep 0.45; tap ${=K7}; sleep 5.4; fin 07

  # Slide, approve in the wallet, then the app waits for Solana.
  rec 08 25; sleep 1.2; swipe 126 $SLIDE_Y 1010 $SLIDE_Y 1100; sleep 3.4; tap 208 678; sleep 3.2; tap 540 611; sleep 15.2; fin 08
  sh_ cmd notification set_dnd off
}
# For a retake of the buy scenes alone: the buy screen of the first mover, reached from its page.
buyscreen() { home; open "token/$(head -1 raw/movers.txt)"; sleep 6; tapt "Buy" && sleep 4; }

main() { pay && bands && scan && rest; }
case "${1:-all}" in
  main) main ;;
  pay|bands|scan|rest|alert) $1 ;;
  buy) buyscreen && buy ;;
  *) main && alert ;;
esac
echo recorded
