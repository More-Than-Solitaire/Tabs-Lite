#!/usr/bin/env bash
# Install the app on a booted simulator and screenshot its main screens, each once and in light mode: first the
# screens on sample data (-fakes), then those on the real backends (search, and Firestore on
# the local emulator, which this waits for and fills with ios/scripts/seed-emulator.mjs). On PRs the UI tests take the ones
# they pass (keepScreenshot in MainFlowsUITests.swift), by the same names, and this runs nightly and by hand.
# Screens that only differ from another one here by a badge are left out.
# SCREENS, if set, has the names of the only ones to take, which can be patterns ("15-account* 18-simplify").
# DARK=true takes each in dark mode too.
#   [SCREENS="..."] [DARK=true] ios/scripts/screenshots.sh <simulator udid> <path to TabsLite.app> <output folder>
set -euo pipefail
DEVICE="$1"
APP="$2"
OUT="$3"
SCREENS="${SCREENS:-}"
DARK="${DARK:-false}"
TAKEN=0
# whether the Firestore emulator has the sample data
SEEDED=false
# the fakes' invite secret (SampleData.inviteSecret)
INVITE=fakeInviteSecret0123456789abcdefghijklmnopq
BUNDLE=com.gbros.tabslite
TEMP="$(mktemp -d)"
trap 'rm -rf "$TEMP"' EXIT
mkdir -p "$OUT"

xcrun simctl bootstatus "$DEVICE" -b
xcrun simctl ui "$DEVICE" appearance light
xcrun simctl install "$DEVICE" "$APP"
xcrun simctl privacy "$DEVICE" grant microphone "$BUNDLE" || true
# or the keyboard's tip about sliding to type covers it the first time it opens
xcrun simctl spawn "$DEVICE" defaults write com.apple.keyboard.preferences DidShowContinuousPathIntroduction -bool true || true
xcrun simctl status_bar "$DEVICE" override --time 9:41 --dataNetwork wifi --wifiMode active --wifiBars 3 --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100 || true

# Screenshot to $1 once the screen has stopped changing: two in a row that are the same, and differ from $2 if given.
# After 8 seconds it keeps the last one.
shoot_settled() {
  local file="$1" unlike="${2:-}" settled=false deadline=$((SECONDS + 8))
  xcrun simctl io "$DEVICE" screenshot "$file" >/dev/null 2>&1
  while [ "$settled" = false ] && [ "$SECONDS" -lt "$deadline" ]; do
    sleep 0.5
    xcrun simctl io "$DEVICE" screenshot "$TEMP/next.png" >/dev/null 2>&1
    if cmp -s "$TEMP/next.png" "$file" && { [ -z "$unlike" ] || ! cmp -s "$file" "$unlike"; }; then
      settled=true
    fi
    mv "$TEMP/next.png" "$file"
  done
}

# Whether SCREENS names $1
requested() {
  local name="$1" pattern patterns
  read -ra patterns <<< "$SCREENS"
  for pattern in ${patterns[@]+"${patterns[@]}"}; do
    # shellcheck disable=SC2053 # the right side is a pattern
    if [[ "$name" == $pattern ]]; then return 0; fi
  done
  return 1
}

# A screen that's only taken when SCREENS names it, as a UI test keeps one of it on the iPhone
shoot_if_requested() {
  if requested "$1"; then shoot "$@"; fi
}

# Open a screen in light mode and screenshot it, then with DARK switch the simulator to dark mode and screenshot it again.
# The running app follows the change, so each screen is launched and waited for once for both appearances.
# WAIT is how many seconds to give a screen after it appears, for what the picture doesn't show is still coming: by
# default the sample data, which loads in the background.
# MOVES=true is for one that never stops changing (the tuner, a text field's cursor): it's taken after WAIT as it is.
shoot() {
  local name="$1" started=$SECONDS; shift
  if [ -n "$SCREENS" ] && ! requested "$name"; then return 0; fi
  TAKEN=$((TAKEN + 1))
  if [ "$DARK" = true ]; then xcrun simctl ui "$DEVICE" appearance light; fi
  rm -f "$TEMP/ready"
  xcrun simctl launch --terminate-running-process "$DEVICE" "$BUNDLE" "$@" -noAnimations -readyFile "$TEMP/ready" >/dev/null
  # the launch screen doesn't change either, so wait for the app to say its own has appeared. The first launch after
  # installing has taken 93 seconds on a slow runner.
  local deadline=$((SECONDS + 180))
  while [ ! -e "$TEMP/ready" ]; do
    if [ "$SECONDS" -ge "$deadline" ]; then echo "::error::$name didn't appear in 180 s"; exit 1; fi
    sleep 0.2
  done
  local appeared=$((SECONDS - started))
  sleep "${WAIT:-4}"
  if [ "${MOVES:-false}" = true ]; then
    xcrun simctl io "$DEVICE" screenshot "$OUT/light-$name.png" >/dev/null
  else
    shoot_settled "$OUT/light-$name.png"
  fi
  if [ "$DARK" = true ]; then
    xcrun simctl ui "$DEVICE" appearance dark
    if [ "${MOVES:-false}" = true ]; then
      sleep 2
      xcrun simctl io "$DEVICE" screenshot "$OUT/dark-$name.png" >/dev/null
    else
      shoot_settled "$OUT/dark-$name.png" "$OUT/light-$name.png"
    fi
  fi
  echo "$name ($((SECONDS - started)) s, appeared after $appeared)"
}

# A screen on the real backends, which the first one waits for
shoot_live() {
  if [ -n "$SCREENS" ] && ! requested "$1"; then return 0; fi
  if [ "$SEEDED" = false ]; then
    local deadline=$((SECONDS + 180))
    until curl -s localhost:8080 >/dev/null; do
      if [ "$SECONDS" -ge "$deadline" ]; then echo "::error::The Firestore emulator isn't running on port 8080"; exit 1; fi
      sleep 1
    done
    node "$(dirname "$0")/seed-emulator.mjs"
    SEEDED=true
  fi
  shoot "$@"
}

# sample data
shoot 01-favorites -fakes -tab favorites
shoot 04-tab -fakes -route tabslite://tab/sample-amazing-grace
shoot 05b-chord-sheet-up-the-neck -fakes -route tabslite://tab/sample-amazing-grace -openChord Bm
shoot 06-tablature -fakes -route tabslite://tab/sample-greensleeves
shoot 07-playlist -fakes -tab playlists -route tabslite://myplaylist/1
shoot 08-shared-playlist -fakes -tab playlists -route tabslite://playlist/f01c0000000000000000000000000004
shoot 09b-saved-search -fakes -tab playlists -route tabslite://savedsearch/1
shoot 10-song-versions -fakes -route tabslite://song/song-amazing-grace
MOVES=true shoot 11-tuner -fakes -tab tuner
MOVES=true shoot_if_requested 11b-tuner-12-string -fakes -tab tuner -starredTuning guitar12_standard
MOVES=true shoot_if_requested 11c-tuner-12-string-landscape -fakes -tab tuner -starredTuning guitar12_standard -landscape
shoot 12-tuning-picker -fakes -tab tuner -route tabslite://tunings/guitar
shoot 13-settings -fakes -tab settings
# with the message about moderators' answers
shoot 14b-settings-responses -fakes -responses -tab settings
shoot 14-advanced-settings -fakes -tab settings -route tabslite://settings/advanced
shoot 14c-responses -fakes -responses -tab settings -route tabslite://settings/responses
shoot 14d-tab-declined -fakes -responses -route tabslite://tab/sample-wayfaring-stranger
shoot 15-account -fakes -route tabslite://account
shoot 16-visual-editor -fakes -route tabslite://create/song-amazing-grace/sample-amazing-grace
shoot 17-fret-pad -fakes -route tabslite://create/song-greensleeves/sample-greensleeves -fretPad
shoot 18-simplify -fakes -route tabslite://tab/sample-amazing-grace -openSheet simplify
shoot 18g-simplified-tab -fakes -route tabslite://tab/sample-amazing-grace -simplifyLevel 0
shoot 18h-simplified-chord -fakes -route tabslite://tab/sample-amazing-grace -simplifyLevel 0 -openChord G -openChordOriginal G7
shoot 18n-key-calculator -fakes -route tabslite://tab/sample-amazing-grace -openSheet keyCalculator
# a longer title than the others', which has to fit beside the toolbar's buttons
shoot 18b-cast-remote -fakes -pro -casting -route tabslite://tab/sample-home-range -openSheet remote
shoot 18c-cast-remote-other-tab -fakes -pro -casting -tvTab sample-greensleeves -route tabslite://tab/sample-amazing-grace
# the songs moderators have answered about are marked too
shoot 18d-cast-bar-responses -fakes -responses -pro -casting -tvTab sample-greensleeves -tab favorites
shoot 18f-cast-picker -fakes -pro -route tabslite://tab/sample-amazing-grace -openSheet cast
shoot 18p-compact -fakes -compact -route tabslite://tab/sample-amazing-grace
shoot 18m-chord-map -fakes -viewMode chordMap -route tabslite://tab/sample-amazing-grace
MOVES=true shoot 19-tuner-settings -fakes -tab tuner -openSheet tunerSettings
# a new tab's song is picked in a sheet
MOVES=true shoot 25-song-picker -fakes -route "tabslite://create?q=amazing" -openSheet songPicker
shoot 25b-tab-guide -fakes -route "tabslite://create?q=amazing" -openSheet tabGuide
shoot 25c-edit-tab -fakes -route tabslite://tab/sample-amazing-grace -openSheet editTab
shoot 25g-new-tab-drafts -fakes -drafts -route tabslite://create
shoot 25h-versions-drafts -fakes -drafts -route tabslite://tab/sample-amazing-grace -openSheet versions
shoot 29-search-tab -fakes -tab search
# launch arguments override what the app has saved under the same name, here the searches made last, one on each line
shoot 29b-recent-searches -fakes -tab search -recentSearches $'amazing grace\ngreensleeves'
shoot 30-account-signed-out -fakes -signedOut -route tabslite://account
shoot 30b-pro-needed-signed-out -fakes -signedOut -route tabslite://settings/advanced -openSheet proNeeded
shoot 15c-tv-approval -fakes -route "tabslite://tv?code=BCDFGHJK"
shoot 15b-delete-account -fakes -route tabslite://account -openSheet deleteAccount
shoot 31-song-versions-offline -fakes -route tabslite://song/offline
# text as large as the accessibility sizes start
xcrun simctl ui "$DEVICE" content_size accessibility-medium
shoot 32-large-text-favorites -fakes -tab favorites
shoot 33-large-text-tab -fakes -route tabslite://tab/sample-amazing-grace
xcrun simctl ui "$DEVICE" content_size large
# sharing private tabs and playlists with people
shoot 20-join-tab -fakes -route "tabslite://tab/sample-river-pray?invite=$INVITE"
shoot 23-playlist-shared-with-you -fakes -tab playlists -route tabslite://playlist/ba4d0000000000000000000000000005
# with a Pro account (the shots above have a free one)
shoot 15-account-pro -fakes -pro -route tabslite://account
shoot 20-share-playlist-pro -fakes -pro -tab playlists -route tabslite://myplaylist/1 -openSheet sharePlaylist
shoot 24-private-tab-share-pro -fakes -pro -route tabslite://tab/sample-wayfaring-stranger -openSheet shareTab
shoot 25-playlist-share-pro -fakes -pro -tab playlists -route tabslite://myplaylist/2 -openSheet sharePlaylist
# an admin publishes their own tab rather than submitting it
shoot 22b-private-tab-admin -fakes -admin -route tabslite://tab/sample-wayfaring-stranger
# calibrating chord following: the message offering it while following
WAIT=9 shoot 27-chord-calibration-offered -fakes -chordCalibration offered -route tabslite://tab/sample-amazing-grace
# what the UI tests show on the iPhone, for an iPad or dark mode
shoot_if_requested 09-search -fakes -route tabslite://search/amazing%20grace
shoot_if_requested 18j-easier-keys -fakes -route tabslite://tab/sample-when-the-saints -openSheet keys
shoot_if_requested 22-private-tab -fakes -route tabslite://tab/sample-wayfaring-stranger
shoot_if_requested 25d-versions -fakes -route tabslite://tab/sample-amazing-grace -openSheet versions
shoot_if_requested 25f-drafts -fakes -drafts -route tabslite://settings/drafts
shoot_if_requested 25i-tags -fakes -route tabslite://tab/sample-amazing-grace -openSheet tags
shoot_if_requested 28-chord-calibration -fakes -chordCalibration calibrating -route tabslite://tab/sample-amazing-grace
shoot_if_requested 34-tab-in-playlist -fakes -tab playlists -route tabslite://entry/14

# real data: only the screens that load something, as the others look the same on the fakes. They're last, so the
# emulators can start while the others are taken. WAIT gives the network time to answer, longer for the first two, which
# ask real servers: Popular's empty page doesn't change while it loads, so it would be taken for settled.
WAIT=12 shoot_live live-01-popular -tab popular
WAIT=12 shoot_live live-02-search -route tabslite://search/wonderwall
WAIT=5 shoot_live live-03-song-versions -route tabslite://song/emulator-song-amazing-grace
WAIT=5 shoot_live live-04-tab -route tabslite://tab/emulator-amazing-grace

if [ "$TAKEN" = 0 ]; then echo "::error::No screen here is called $SCREENS"; exit 1; fi
