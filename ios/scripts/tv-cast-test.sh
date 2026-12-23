#!/usr/bin/env bash
# Cast to the Apple TV app on a booted simulator from a scripted phone (scripts/fake-phone.mjs), after checking that the app
# advertises itself with Bonjour, and screenshot what it shows. The app gets tabs from the
# local Firebase emulators, and search and Popular from tabslite.com's public API.
#   ios/scripts/tv-cast-test.sh <simulator udid> <path to TabsLiteTV.app> <output folder>
set -euo pipefail
DEVICE="$1"
APP="$2"
OUT="$3"
BUNDLE=com.gbros.tabslite
PORT=52917
SCRIPTS="$(cd "$(dirname "$0")/../../scripts" && pwd)"
mkdir -p "$OUT"

# the app's own log, also when a check fails
save_log() {
  xcrun simctl spawn "$DEVICE" log show --last 5m --style compact --predicate 'process == "TabsLiteTV" AND eventMessage CONTAINS "/tabslite." AND NOT eventMessage CONTAINS "Application, "' > "$OUT/app.log" 2>&1 || true
  echo "The app's log:"
  cut -c1-600 "$OUT/app.log" | tail -n 60
}
trap save_log EXIT

xcrun simctl install "$DEVICE" "$APP"
xcrun simctl launch "$DEVICE" "$BUNDLE" -page popular -castPort "$PORT"
sleep 12
xcrun simctl io "$DEVICE" screenshot "$OUT/live-popular.png"

# dns-sd runs until it's stopped
dns-sd -B _tabslite._tcp local. > "$OUT/bonjour.txt" & BROWSE=$!
sleep 5
kill "$BROWSE"
cat "$OUT/bonjour.txt"
grep -q "_tabslite._tcp" <(grep Add "$OUT/bonjour.txt") || { echo "::error::The app isn't advertised with Bonjour"; exit 1; }

node "$SCRIPTS/fake-phone.mjs" 127.0.0.1 "$PORT" --shown "sleep 10; xcrun simctl io $DEVICE screenshot '$OUT/'\$NAME.png"
xcrun simctl io "$DEVICE" screenshot "$OUT/cast-stopped.png"

# off screen it stops, and back on screen it starts again
xcrun simctl launch "$DEVICE" com.apple.TVSettings
sleep 3
if nc -z -w 2 127.0.0.1 "$PORT"; then echo "::error::The app still takes connections in the background"; exit 1; fi
xcrun simctl launch "$DEVICE" "$BUNDLE"
sleep 3
nc -z -w 2 127.0.0.1 "$PORT" || { echo "::error::The app doesn't take connections after coming back"; exit 1; }
echo "Casting works"

# a public tab the TV downloads itself, from the Firestore emulator (seed-emulator.mjs)
xcrun simctl terminate "$DEVICE" "$BUNDLE"
xcrun simctl launch "$DEVICE" "$BUNDLE" -tab emulator-amazing-grace
sleep 12
xcrun simctl io "$DEVICE" screenshot "$OUT/live-tab.png"
