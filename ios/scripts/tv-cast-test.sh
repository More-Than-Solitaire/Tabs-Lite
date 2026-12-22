#!/usr/bin/env bash
# Cast to the Apple TV app on a booted simulator from a scripted phone (scripts/fake-phone.mjs), after checking that the app
# advertises itself with Bonjour, and screenshot what it shows. The app runs on tabslite.com's public API.
#   ios/scripts/tv-cast-test.sh <simulator udid> <path to TabsLiteTV.app> <output folder>
set -euo pipefail
DEVICE="$1"
APP="$2"
OUT="$3"
BUNDLE=com.gbros.tabslite
PORT=52917
SCRIPTS="$(cd "$(dirname "$0")/../../scripts" && pwd)"
mkdir -p "$OUT"

xcrun simctl install "$DEVICE" "$APP"
xcrun simctl launch "$DEVICE" "$BUNDLE" -castPort "$PORT"
sleep 12
xcrun simctl io "$DEVICE" screenshot "$OUT/live-popular.png"

# dns-sd runs until it's stopped
dns-sd -B _tabslite._tcp local. > "$OUT/bonjour.txt" & BROWSE=$!
sleep 5
kill "$BROWSE"
cat "$OUT/bonjour.txt"
grep -q "_tabslite._tcp" <(grep Add "$OUT/bonjour.txt") || { echo "::error::The app isn't advertised with Bonjour"; exit 1; }

node "$SCRIPTS/fake-phone.mjs" 127.0.0.1 "$PORT" --shown "sleep 10; xcrun simctl io $DEVICE screenshot '$OUT/cast-tab.png'"
xcrun simctl io "$DEVICE" screenshot "$OUT/cast-stopped.png"

# off screen it stops, and back on screen it starts again
xcrun simctl launch "$DEVICE" com.apple.TVSettings
sleep 3
if nc -z -w 2 127.0.0.1 "$PORT"; then echo "::error::The app still takes connections in the background"; exit 1; fi
xcrun simctl launch "$DEVICE" "$BUNDLE"
sleep 3
nc -z -w 2 127.0.0.1 "$PORT" || { echo "::error::The app doesn't take connections after coming back"; exit 1; }
echo "Casting works"
