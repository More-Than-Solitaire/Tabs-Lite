#!/usr/bin/env bash
# Install the app on a booted simulator and screenshot the main screens in light and dark mode.
#   ios/scripts/screenshots.sh <simulator udid> <path to TabsLite.app> <output folder>
set -euo pipefail
DEVICE="$1"
APP="$2"
OUT="$3"
BUNDLE=com.gbros.tabslite
mkdir -p "$OUT"

xcrun simctl bootstatus "$DEVICE" -b
xcrun simctl install "$DEVICE" "$APP"
xcrun simctl privacy "$DEVICE" grant microphone "$BUNDLE" || true
xcrun simctl status_bar "$DEVICE" override --time 9:41 --dataNetwork wifi --wifiMode active --wifiBars 3 --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100 || true

shoot() {
  local name="$1"; shift
  xcrun simctl terminate "$DEVICE" "$BUNDLE" >/dev/null 2>&1 || true
  xcrun simctl launch "$DEVICE" "$BUNDLE" "$@" >/dev/null
  sleep 5
  xcrun simctl io "$DEVICE" screenshot "$OUT/$APPEARANCE-$name.png" >/dev/null
  echo "$APPEARANCE-$name.png"
}

for APPEARANCE in light dark; do
  xcrun simctl ui "$DEVICE" appearance "$APPEARANCE"
  shoot 01-favorites -tab favorites
  shoot 02-popular -tab popular
  shoot 03-playlists -tab playlists
  shoot 04-tab -route tabslite://tab/sample-amazing-grace
  shoot 05-chord-sheet -route tabslite://tab/sample-amazing-grace -openChord G
  shoot 05b-chord-sheet-up-the-neck -route tabslite://tab/sample-amazing-grace -openChord Bm
  shoot 06-tablature -route tabslite://tab/sample-greensleeves
  shoot 07-playlist -tab playlists -route tabslite://myplaylist/1
  shoot 08-shared-playlist -tab playlists -route tabslite://playlist/folk-night
  shoot 09-search -route tabslite://search/amazing%20grace
  shoot 10-song-versions -route tabslite://song/song-amazing-grace
  shoot 11-tuner -tab tuner
  shoot 12-tuning-picker -tab tuner -route tabslite://tunings/guitar
  shoot 13-settings -tab settings
  shoot 14-advanced-settings -tab settings -route tabslite://settings/advanced
  shoot 15-account -route tabslite://account
  shoot 16-visual-editor -route tabslite://create/song-amazing-grace/sample-amazing-grace
  shoot 17-fret-pad -route tabslite://create/song-greensleeves/sample-greensleeves -fretPad
  shoot 18-simplify -route tabslite://tab/sample-amazing-grace -openSheet simplify
  shoot 19-tuner-settings -tab tuner -openSheet tunerSettings
  # the Tabs Lite Pro gates with a Pro account (the shots above have a free one)
  shoot 12-tuning-picker-pro -pro -tab tuner -route tabslite://tunings/guitar
  shoot 14-advanced-settings-pro -pro -tab settings -route tabslite://settings/advanced
  shoot 15-account-pro -pro -route tabslite://account
  shoot 18-simplify-pro -pro -route tabslite://tab/sample-amazing-grace -openSheet simplify
  shoot 19-tuner-settings-pro -pro -tab tuner -openSheet tunerSettings
done
