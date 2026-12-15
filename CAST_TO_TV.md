# Showing a tab on a TV (#487)

The goal: put the tab on a TV at the TV's own resolution (not the phone's screen scaled up), with the controls staying on the phone.

## Options

| | Android | iOS |
|---|---|---|
| **Second display the app draws on** | `DisplayManager` + `android.app.Presentation` (HDMI / USB-C, and wireless displays the system exposes as presentation displays). Framework API, so it's in both editions. | `UIScreen.didConnectNotification` + a `UIWindow` on the external `UIScreen` (AirPlay "Screen Mirroring" to an Apple TV, or a wired adapter). Framework API. |
| **Cast protocol** | Google Cast SDK: a Cast receiver app (HTML5 or Android TV) renders at the TV's resolution. Proprietary Play-services SDK, so **full edition only** (`fullImplementation`, kept out of foss by `scripts/check-foss-deps.sh`). Needs a receiver app registered with Google. | AirPlay routes (`AVRoutePickerView`) only mirror, or play video/audio; app-drawn content goes through the external-screen API above. |
| **TV app** | Android TV / Google TV app; would receive the tab over the network or Cast. Largest scope. | tvOS app. Largest scope. |

Screen mirroring ("Cast screen") only copies the phone's picture, so it can't meet the resolution requirement and needs no app support.

## What the TV shows and what stays on the phone

TV: song title, then the tab's content blocks (chords and lyrics, tablature) in a larger text size, laid out in the TV's pixels, scrolling in step with the phone. Phone: everything else (transpose, zoom, autoscroll, chord diagrams, playlist navigation, menus). The TV is read-only, so it needs no focus handling.

## Slices

1. **This PR, Android, both editions:** the Presentation API. "Show on TV" in the tab's three-dot menu appears while a presentation display is connected; the TV follows the phone's scroll position (by block and fraction of a block, since block sizes differ between the screens), transpose, zoom (font size), font style and chord notation.
2. iOS, same shape, on the shared `TabViewModel` state (`UIScreen` external window with a SwiftUI view).
3. Full edition only: Google Cast, to reach TVs without a cable or presentation display. Needs a decision from the maintainer about registering a Cast receiver app (and whether to build an Android TV app instead). Not started.
4. Later: pinned chord diagrams on the TV, a TV app.

## Limits of slice 1

- Wireless: many phones only expose Miracast as mirroring, not as a presentation display, so slice 1 is mostly for wired connections (USB-C to HDMI) and desktop-mode/second displays. Cast covers wireless in slice 3.
- Not verified on a physical external display (no phone attached to the machine that built this); the layout is covered by a Robolectric render test.
