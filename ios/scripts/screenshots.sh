#!/usr/bin/env bash
# Install the app on a booted simulator and screenshot the main screens in light and dark mode: first the
# screens bound to the shared Kotlin code on the real backends (Ultimate Guitar, and Firestore on the local
# emulator with ios/scripts/seed-emulator.mjs), then every
# screen on sample data (-fakes).
# With `free`, it screenshots the free edition (the TabsLiteFree target) instead: the screens that differ without
# Tabs Lite Pro, on the fakes. It has the full edition's bundle ID, so it replaces it on the simulator.
# With `tablet` (on an iPad simulator), it takes a few shots of the main screens on the fakes, to show the
# tablet layouts without doubling the time CI spends on screenshots.
#   ios/scripts/screenshots.sh <simulator udid> <path to TabsLite.app> <output folder> [free|tablet]
set -euo pipefail
DEVICE="$1"
APP="$2"
OUT="$3"
EDITION="${4:-full}"
# the fakes' invite secret (SampleData.inviteSecret)
INVITE=fakeInviteSecret0123456789abcdefghijklmnopq
BUNDLE=com.gbros.tabslite
mkdir -p "$OUT"

xcrun simctl bootstatus "$DEVICE" -b
xcrun simctl install "$DEVICE" "$APP"
xcrun simctl privacy "$DEVICE" grant microphone "$BUNDLE" || true
xcrun simctl status_bar "$DEVICE" override --time 9:41 --dataNetwork wifi --wifiMode active --wifiBars 3 --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100 || true

# Open a screen in light mode and screenshot it, then switch the simulator to dark mode and screenshot it again.
# The running app follows the change, so each screen is launched and waited for once for both appearances.
shoot() {
  local name="$1"; shift
  xcrun simctl terminate "$DEVICE" "$BUNDLE" >/dev/null 2>&1 || true
  xcrun simctl ui "$DEVICE" appearance light
  xcrun simctl launch "$DEVICE" "$BUNDLE" "$@" >/dev/null
  sleep "${WAIT:-4}"
  xcrun simctl io "$DEVICE" screenshot "$OUT/light-$name.png" >/dev/null
  xcrun simctl ui "$DEVICE" appearance dark
  sleep 2
  xcrun simctl io "$DEVICE" screenshot "$OUT/dark-$name.png" >/dev/null
  echo "$name"
}

free_shots() {
  shoot free-01-settings -fakes -tab settings
  WAIT=7 shoot free-02-account -fakes -route tabslite://account
  # a Pro subscriber's account, which says Pro isn't in this edition
  WAIT=7 shoot free-03-account-pro -fakes -pro -route tabslite://account
  WAIT=7 shoot free-04-chord-sheet -fakes -route tabslite://tab/sample-amazing-grace -openChord G
  WAIT=7 shoot free-05-simplify -fakes -route tabslite://tab/sample-amazing-grace -openSheet simplify
  WAIT=7 shoot free-06-playlist -fakes -tab playlists -route tabslite://myplaylist/1
  WAIT=7 shoot free-07-join-tab -fakes -route "tabslite://tab/sample-river-pray?invite=$INVITE"
  # a Pro subscriber sees who has access; without Pro sharing is paused, so the tab doesn't offer Share and no sheet opens
  WAIT=7 shoot free-08-private-tab-share -fakes -pro -route tabslite://tab/sample-wayfaring-stranger -openSheet shareTab
  WAIT=7 shoot free-08b-private-tab-paused -fakes -route tabslite://tab/sample-wayfaring-stranger -openSheet shareTab
  shoot free-09-tuner-settings -fakes -tab tuner -openSheet tunerSettings
  shoot free-10-tuning-picker -fakes -tab tuner -route tabslite://tunings/guitar
  shoot free-11-advanced-settings -fakes -tab settings -route tabslite://settings/advanced
}

tablet_shots() {
  # the first launches on CI's iPad simulator can still show the launch screen after the usual 4 seconds
  local WAIT=8
  shoot tablet-01-favorites -fakes -tab favorites
  shoot tablet-02-playlists -fakes -tab playlists
  shoot tablet-03-playlist -fakes -tab playlists -route tabslite://myplaylist/1
  shoot tablet-04-tab -fakes -route tabslite://tab/sample-amazing-grace
  shoot tablet-05-search -fakes -route tabslite://search/amazing%20grace
  shoot tablet-06-settings -fakes -tab settings
  shoot tablet-09-tab-in-playlist -fakes -tab playlists -route tabslite://entry/14
  shoot tablet-10-search-tab -fakes -tab search
  shoot tablet-07-cast-remote -fakes -pro -casting -route tabslite://tab/sample-amazing-grace -openSheet remote
  shoot tablet-07b-cast-picker -fakes -pro -route tabslite://tab/sample-amazing-grace -openSheet cast
  shoot tablet-11-easier-keys -fakes -route tabslite://tab/sample-when-the-saints -openSheet keys
  shoot tablet-08-chord-calibration -fakes -chordCalibration calibrating -route tabslite://tab/sample-amazing-grace
}

if [ "$EDITION" = tablet ]; then
  tablet_shots
  exit 0
fi
if [ "$EDITION" = free ]; then
  free_shots
  exit 0
fi

# real data: give the network time to answer. Only the screens that load something; the others look the same on the
# fakes below.
WAIT=12 shoot live-01-popular -tab popular
WAIT=12 shoot live-02-search -route tabslite://search/wonderwall
WAIT=12 shoot live-03-song-versions -route tabslite://song/emulator-song-amazing-grace
WAIT=12 shoot live-04-tab -route tabslite://tab/emulator-amazing-grace
# sample data
WAIT=7 shoot 01-favorites -fakes -tab favorites
WAIT=7 shoot 01b-favorites-filter -fakes -tab favorites -filterFavorites
WAIT=7 shoot 02-popular -fakes -tab popular
WAIT=7 shoot 03-playlists -fakes -tab playlists
WAIT=7 shoot 04-tab -fakes -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 05-chord-sheet -fakes -route tabslite://tab/sample-amazing-grace -openChord G
WAIT=7 shoot 05b-chord-sheet-up-the-neck -fakes -route tabslite://tab/sample-amazing-grace -openChord Bm
WAIT=7 shoot 06-tablature -fakes -route tabslite://tab/sample-greensleeves
WAIT=7 shoot 07-playlist -fakes -tab playlists -route tabslite://myplaylist/1
WAIT=7 shoot 08-shared-playlist -fakes -tab playlists -route tabslite://playlist/f01c0000000000000000000000000004
WAIT=7 shoot 09-search -fakes -route tabslite://search/amazing%20grace
WAIT=7 shoot 09b-saved-search -fakes -tab playlists -route tabslite://savedsearch/1
WAIT=7 shoot 10-song-versions -fakes -route tabslite://song/song-amazing-grace
shoot 11-tuner -fakes -tab tuner
shoot 12-tuning-picker -fakes -tab tuner -route tabslite://tunings/guitar
shoot 13-settings -fakes -tab settings
shoot 14-advanced-settings -fakes -tab settings -route tabslite://settings/advanced
shoot 14b-settings-responses -fakes -responses -tab settings
shoot 14c-responses -fakes -responses -tab settings -route tabslite://settings/responses
WAIT=7 shoot 14d-tab-declined -fakes -responses -route tabslite://tab/sample-wayfaring-stranger
WAIT=7 shoot 14e-favorites-responses -fakes -responses -tab favorites
WAIT=7 shoot 15-account -fakes -route tabslite://account
shoot 16-visual-editor -fakes -route tabslite://create/song-amazing-grace/sample-amazing-grace
shoot 17-fret-pad -fakes -route tabslite://create/song-greensleeves/sample-greensleeves -fretPad
WAIT=7 shoot 18-simplify -fakes -route tabslite://tab/sample-amazing-grace -openSheet simplify
WAIT=7 shoot 18g-simplified-tab -fakes -route tabslite://tab/sample-amazing-grace -simplifyLevel 0
# lyrics and a chord in plain text, which draw the dots under simplified chords their own ways
WAIT=7 shoot 18i-simplified-lyrics -fakes -route tabslite://tab/sample-scarborough -simplifyLevel 0
WAIT=7 shoot 18h-simplified-chord -fakes -route tabslite://tab/sample-amazing-grace -simplifyLevel 0 -openChord G -openChordOriginal G7
# a longer title than the others', which has to fit beside the toolbar's buttons
WAIT=7 shoot 18b-cast-remote -fakes -pro -casting -route tabslite://tab/sample-home-range -openSheet remote
WAIT=7 shoot 18e-cast-remote-bar -fakes -pro -casting -route tabslite://tab/sample-home-range
WAIT=7 shoot 18c-cast-remote-other-tab -fakes -pro -casting -tvTab sample-greensleeves -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 18d-cast-bar -fakes -pro -casting -tvTab sample-greensleeves -tab favorites
WAIT=7 shoot 18f-cast-picker -fakes -pro -route tabslite://tab/sample-amazing-grace -openSheet cast
WAIT=7 shoot 18n-text-and-layout -fakes -route tabslite://tab/sample-amazing-grace -openSheet textAndLayout
WAIT=7 shoot 18o-fit-song -fakes -fitSong -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 18p-compact -fakes -compact -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 18j-easier-keys -fakes -route tabslite://tab/sample-when-the-saints -openSheet keys
WAIT=7 shoot 18k-tab-with-easier-keys -fakes -route tabslite://tab/sample-when-the-saints
WAIT=7 shoot 18l-lyrics-only -fakes -viewMode lyricsOnly -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 18m-chord-map -fakes -viewMode chordMap -route tabslite://tab/sample-amazing-grace
shoot 19-tuner-settings -fakes -tab tuner -openSheet tunerSettings
# a new tab: the editor opens at once, and its song is picked in a sheet
shoot 24-new-tab -fakes -route "tabslite://create?q=amazing"
shoot 25-song-picker -fakes -route "tabslite://create?q=amazing" -openSheet songPicker
shoot 25b-tab-guide -fakes -route "tabslite://create?q=amazing" -openSheet tabGuide
WAIT=7 shoot 25c-edit-tab -fakes -route tabslite://tab/sample-amazing-grace -openSheet editTab
shoot 25e-settings-drafts -fakes -drafts -tab settings
shoot 25f-drafts -fakes -drafts -route tabslite://settings/drafts
shoot 25g-new-tab-drafts -fakes -drafts -route tabslite://create
WAIT=7 shoot 25i-tags -fakes -route tabslite://tab/sample-amazing-grace -openSheet tags
WAIT=7 shoot 25h-versions-drafts -fakes -drafts -route tabslite://tab/sample-amazing-grace -openSheet versions
WAIT=7 shoot 25d-versions -fakes -route tabslite://tab/sample-amazing-grace -openSheet versions
WAIT=7 shoot 29-search-tab -fakes -tab search
shoot 30-account-signed-out -fakes -signedOut -route tabslite://account
WAIT=7 shoot 31-song-versions-offline -fakes -route tabslite://song/offline
# text as large as the accessibility sizes start
xcrun simctl ui "$DEVICE" content_size accessibility-medium
WAIT=7 shoot 32-large-text-favorites -fakes -tab favorites
WAIT=7 shoot 33-large-text-tab -fakes -route tabslite://tab/sample-amazing-grace
xcrun simctl ui "$DEVICE" content_size large
# sharing private tabs and playlists with people
WAIT=7 shoot 20-join-tab -fakes -route "tabslite://tab/sample-river-pray?invite=$INVITE"
WAIT=7 shoot 21-join-playlist -fakes -tab playlists -route "tabslite://playlist/c4010000000000000000000000000006?invite=$INVITE"
WAIT=7 shoot 22-private-tab -fakes -route tabslite://tab/sample-wayfaring-stranger
WAIT=7 shoot 23-playlist-shared-with-you -fakes -tab playlists -route tabslite://playlist/ba4d0000000000000000000000000005
# the Tabs Lite Pro gates with a Pro account (the shots above have a free one)
shoot 12-tuning-picker-pro -fakes -pro -tab tuner -route tabslite://tunings/guitar
shoot 14-advanced-settings-pro -fakes -pro -tab settings -route tabslite://settings/advanced
WAIT=7 shoot 15-account-pro -fakes -pro -route tabslite://account
WAIT=7 shoot 18-simplify-pro -fakes -pro -route tabslite://tab/sample-amazing-grace -openSheet simplify
shoot 19-tuner-settings-pro -fakes -pro -tab tuner -openSheet tunerSettings
WAIT=7 shoot 20-share-playlist-pro -fakes -pro -tab playlists -route tabslite://myplaylist/1 -openSheet sharePlaylist
WAIT=7 shoot 24-private-tab-share-pro -fakes -pro -route tabslite://tab/sample-wayfaring-stranger -openSheet shareTab
WAIT=7 shoot 25-playlist-share-pro -fakes -pro -tab playlists -route tabslite://myplaylist/2 -openSheet sharePlaylist
WAIT=7 shoot 26-private-tab-share-free -fakes -route tabslite://tab/sample-wayfaring-stranger -openSheet shareTab
# calibrating chord following: the message offering it while following, and the panel
# it takes some seconds of following before the message, which goes after 10
WAIT=12 shoot 27-chord-calibration-offered -fakes -chordCalibration offered -route tabslite://tab/sample-amazing-grace
WAIT=7 shoot 28-chord-calibration -fakes -chordCalibration calibrating -route tabslite://tab/sample-amazing-grace
