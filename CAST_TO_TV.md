# Cast to TV (#487): design

## Context
PR #493 (wired Presentation API) is dropped. New model: **Tabs Lite runs on the TV as a real app** that loads tabs from the backend itself and owns playback. On the TV you browse and pick tabs directly (Favorites, Popular, playlists, search) with the TV remote. The phone can also connect to a TV on the local Wi-Fi like Spotify Connect: it launches the TV app on a tab, then becomes a remote (lyrics hidden; autoscroll controls, chord fingerings, transpose/simplify), sending commands and following the TV's state. **Google Cast (Cast Connect) is used only for discovery, waking/launching the TV app and the message channel**; the TV app, not a Cast receiver page, does all rendering and loading, so it draws at native resolution. No Firestore writes for casting. Because the Cast SDKs are proprietary, this is **full edition only** (consistent with it being a Tabs Lite Pro feature); the foss build must not contain them (`scripts/check-foss-deps.sh`). The TV mode itself (browsing on the TV) has no Cast dependency and works in foss.

## Step 0: undo
Close PR #493 unmerged, delete its remote branch, reset `task/cast-to-tv` to `origin/master`. Replace `CAST_TO_TV.md` with this design on the first PR.

## Architecture
**One app, TV mode.** Same `:app`/APK: add `LEANBACK_LAUNCHER` intent filter + banner, `touchscreen`/`leanback` features `required=false`. `HomeActivity` and existing navigation run on the TV (tablet layouts and `PageTurnerKeys` already exist). The work is a **D-pad/remote focus pass**: visible focus and sensible focus order on Home (Favorites, Popular, playlists), Search (system on-screen keyboard), playlist and tab screens; remote up/down scrolls the tab, select toggles autoscroll; larger default text and overscan-safe padding when `UiModeManager` says TV; behind a small `LocalIsTv` flag so phone/tablet UI is unchanged.

**Data on the TV.** Popular and search are public. Favorites and playlists are in the TV's own Room DB, so they appear after signing in with a Pro account (existing sync). v1 reuses the Account screen; "approve on your phone" device-code sign-in is a follow-up.

**Cast Connect link.**
- Phone (full edition, `app/src/full`): Google Cast sender SDK with the Tabs Lite receiver app ID; the Cast button/dialog does device discovery. Choosing a TV starts a Cast Connect session, which **launches the installed Android TV app** (even from standby on Cast-built-in devices) with a launch intent carrying the `OpenTab` command.
- TV (full edition): Cast Connect receiver library (`CastReceiverContext`/`MediaManager` not needed; we use a custom namespace `urn:x-cast:com.gbros.tabslite`). A receiver component in `:app` hands launch intents and messages to the TV's `TabViewModel`.
- Protocol (in `:shared/commonMain`, `data/cast/`, no Cast types, so it is testable and reusable on iOS): kotlinx.serialization JSON, versioned. Phone → TV commands: `OpenTab{tabId, transpose, instrument, tuning, simplify…}`, `Transpose`, `Simplify`, `Autoscroll{start|stop|speed|mode}`, `ScrollBy{pages|lines}`, `SeekTo{percent}`, `Zoom`, `PinChords`, `Stop`; intent, not content (if the TV can't load a private/unsynced tab it replies `NeedsContent` and the phone sends the markup). TV → phone state: `{tabId, title, transpose, simplify, autoscroll, progress (0..1 through the tab), fontSizeSp, currentChord}`, throttled while scrolling. The TV is authoritative; the phone's own `TabViewModel` draws chord fingerings from the chord names.
- `interface CastTransport` (`connect/send/messages`) in `:shared`; the Cast SDK implementations are `app/src/full` only (foss has a no-op and hides the feature through a `TabUiState` flag, like `accountsAvailable`). `CastRepository` + `CastUiState` over it; fakes in `:testing`. No own discovery, PIN or WebSocket server: Cast provides them.

**Phone UI:** Cast button in the tab screen menu (hidden without Pro and in foss). While connected the tab screen shows **remote mode**: content replaced by a progress bar (tap or drag to seek to a percentage), page-turner-style previous/next page buttons, autoscroll controls, pinned chord fingerings, transpose/simplify and a "Casting to <TV> · Stop" bar. New `ui/tab/CastToTv.kt`, `ui/tab/TabRemote.kt`, small hooks in `TabScreen.kt`/`TabViewModel`. Strings, `UsageMetrics` + `METRICS.md`.

## Slices (separate PRs; 1 and 2 are merged as #504 and #505)
1. TV mode: leanback manifest + focus/remote pass (standalone, no phone link; verify on an Android TV device; foss included).
2. Shared protocol, `CastRepository`, `CastTransport`, loopback/fake tests.
3. Cast Connect, full only: phone sender + TV receiver launch/messages + phone remote-mode UI. Cast Application ID `57B97574` (receiver URL `https://tabslite.com/cast`, registered by you); first check that the page at that URL exists and loads the Cast receiver SDK (add a stub under `web/` if it doesn't).
4. iOS phone remote (Google Cast iOS SDK, shared protocol). Non-Android TVs out of scope.

## Verification
Checked on a real TV, with debug and release builds: discovery, launching from the screensaver, opening and switching tabs, every control both ways, stopping from either end, the phone's Wi-Fi going off, and the phone app being killed. Still to check (the release steps are in `RELEASING.md`): a TV without the app, once `cast.html` is deployed; waking a TV that's off; the playlist's next song; a private tab on a TV that isn't signed in, which the phone sends; a physical remote; an Android 17 phone; an iPhone.

`./gradlew spotlessCheck lintFullDebug lintFossDebug testFullDebugUnitTest testFossDebugUnitTest assembleDebug`, `scripts/check-foss-deps.sh` (Cast artifacts as `fullImplementation` only). Compose tests for focus order under a TV `@Config`; protocol/repository tests with the fake transport; scenario tests; foss hidden-item test. Hands-on needs the physical phone and an Android TV device with Cast built in on one Wi-Fi: D-pad navigation of every screen, search typing, remote scrolling/autoscroll, Cast dialog discovery, wake from standby, phone controls following both ways, stop from either side. Screenshots of phone and TV in each PR.

## The iPhone and iPad remote, as built
- Same protocol and `TabViewModel` as Android. `BridgedCastTransport` (`:shared`) runs over a `CastBridge`, which `GoogleCastBridge` implements with the Google Cast iOS SDK (`ios/TabsLite/Platform/GoogleCast.swift`, Swift Package `GoogleCastDynamic`), in the full edition only. `androidReceiverCompatible` makes it launch the TV app.
- `TabRemoteView` is the SwiftUI remote. iOS asks for access to the local network the first time the Cast button is tapped.
- The SDK suspends the session while the app is in the background, so the remote shows that it's reconnecting for a moment on coming back.

## Slice 3 as built
- Receiver side in `:shared`: `CastReceiver` (+ `CastReceiverTransport`) turns the phone's JSON into `commands`, remembers the last `OpenTab` until the tab's screen has applied its settings (`pendingOpen`), and sends the TV's state, throttled while only the scroll position changes.
- Cast SDK glue is `app/src/full` only: `GoogleCastTransport` (phone, follows the session the Cast dialog starts), `GoogleCastReceiverTransport` (TV, Cast Connect receiver library), the options providers and the `CastButton`; `EditionServices` gives both editions the same API (foss: no-ops, no button).
- `Transpose` carries the half steps from the written key (what the TV's `State.transpose` reports), so a repeated command does no harm.
- Cast Connect launches the TV app without a payload, so the phone sends `OpenTab` once connected and repeats it until the TV's state shows the tab.
- Only the tab screen in front on the phone asks the TV to open its tab. It first hears what the TV shows (a TV with nothing open says so when a phone connects): if that's this tab, the phone follows the TV's settings rather than resetting them, and if somebody has picked another tab on the TV since, it's left alone.
- A dropped link is `CastConnection.Reconnecting`, and the remote stays up meanwhile. If the TV doesn't show the tab in half a minute, the remote says so and offers to try again.
- On the TV, only the tab screen opened last may say what's shown (`CastReceiver.Screen`), since the old one is still there for a moment when a tab replaces another.
- The TV tells the phone which chords it shows (`State.chords`: transposed, simplified and spelled its way), and the remote's fingerings are of those, not of the phone's own copy of the tab. What's changed on the remote (simplified chords, flats) carries over to the next tab.
- Closing the tab on the TV (Back, say) ends the session, and the phone shows the tab itself again. The TV app stays where it is.
- The phone saves the key set on the remote, with the playlist entry the tab was opened from (or in Favorites). The TV never saves a key a phone asked for, nor any key of a tab a phone opened: it doesn't know the playlist entry, so it would change the key in Favorites, and sync that. The phone doesn't save the key the TV reports, whose first state comes before the phone's settings are applied; so a key changed with the TV's own buttons lasts while that tab is open.
- While casting, every screen but the remote has a bar at the bottom that says what the TV shows (`CastBarViewModel`), with the Cast button. A tap goes back to the remote, from the playlist entry the tab was opened from.
- A TV or Cast device without the app opens the receiver page (`web/public/cast.html`) instead. It answers the phone with `NotInstalled`, so the phone says what's missing at once. After installing the app it takes a new session, so there's no Try again.
- A tab a phone opened starts at its first line on the TV; the header is up from there. The remote has the capo and a tuning that isn't standard, as the TV doesn't show them then.
- Favorites, Add to playlist and Share are in the remote's menu, to leave room for the title. While the TV shows another tab than the phone's own, there's only a button to share that one.
- On Android the Cast SDK only starts once the account has Pro (`CastTransport.start`). On iOS it starts with the app, as the SDK expects, and looks for TVs after the first tap on the Cast button.
- How far to simplify chords goes with `OpenTab` and `Simplify` (the slider's level and the changes to it). On the TV it's for the open tab only, and the TV's own setting stays as it is until it's changed there.
- The TV answers `OpenTab` for the tab it already shows with its state, in case the phone missed it. A message of a newer protocol version is treated as unknown.
- Use flats is a setting of the person rather than of the tab, so changing it while casting changes it on both the phone and the TV. The Chords button on the remote is the phone's own pin setting.
- Once the TV shows the tab, casting is stopped with the Cast button. The remote has its own Stop only while it's waiting for the TV or something went wrong.
- A tab the TV can't load (a private one, say) is sent by the phone: the TV answers `OpenTab` with `NeedsContent`, and the phone replies with `ContentFallback`, for the tab on its screen only. The TV keeps it in memory and never stores it. Cast messages are at most 64 KB, so a longer tab can't be sent, and the remote says that.
- First cast to a real TV on 2026-12-16 (a Chromecast with Google TV, from a phone on Android 16). It took two fixes. `setSupportedNamespaces` made the Cast dialog list only TVs already running Tabs Lite, so it found none. And the SDK only takes messages on the main thread, so dragging the position slider crashed the phone app.
- If the phone's Wi-Fi goes off, or its app is killed, the SDK ends the session and doesn't rejoin by itself. The TV keeps showing the tab, and casting again picks it up as it is.
- The Cast console lists two applications. `57B97574` is the one the apps use, and `624D42D1` is its Android TV half, which the TV reports running. Keep both.
- Android 17 needs `ACCESS_LOCAL_NETWORK`, which the Cast button asks for when tapped. Not yet tried on an Android 17 phone.
- Testing a debug build needs the TV's **Cast** serial number (Settings > System > Cast on the TV, not the one on the device) registered in the Cast console, about 15 minutes' wait, and a restart of the TV. Until then the phone finds the TV but its dialog lists nothing, and the TV logs that `57B97574` is "not found in supported apps".
- The Cast console needs the Android TV package `com.gbros.tabslite` registered for application ID `57B97574`, and the receiver URL `https://tabslite.com/cast` (`web/public/cast.html`) deployed.

## The TV app with a remote, as built
- On a TV the content has focus rather than `HardwareKeyInterceptingLayout` (which holds it on phones for page turners): otherwise the D-pad does nothing. A ring (`Modifier.focusRing`) shows which control has it; dialogs, which are their own windows, use a stronger focus tint.
- No list beside the tab on a TV: the tab takes the whole screen, since the remote scrolls it.
- On the tab screen focus is either on the tab (the remote scrolls it, Select toggles autoscroll) or on the buttons around it: Up at the top goes to the ones above, Down at the end to the playlist's. Moving down from the buttons onto the tab goes back to reading.
- The search bar is a button that opens on Select, so passing over it doesn't open the keyboard. Text fields and dropdowns use `Modifier.tvFieldKeys`, as a text field keeps the D-pad to itself.
- Left out on a TV: creating, editing, importing and exporting tabs, backups, sharing, and web links. The tuner and Smart Scroll are left out on any device without a microphone.

## Signing in on the TV, as built
- The account screen on a TV shows an 8-letter code and a QR code (`TvSignInCard`), from the backend's `startTvSignIn`, and asks `pollTvSignIn` every few seconds while it's on screen (`tvSignIn()` in `data/TvSignIn.kt`). Once approved, the backend gives out a custom token once, which signs the TV in. After three codes run out unused it stops until asked for another.
- The code is approved with `approveTvSignIn` where the user is signed in: the app's `TvApprovalScreen` (it opens tabslite.com links) or the website's `/tv` page, which iOS and the foss edition use too.
- A link only fills the code in. Approving takes a tap on a screen that shows the code and the account and warns about codes from other people, because approving somebody else's code lets them into the account.
