---
paths:
  - "**/cast/**"
  - "**/*Cast*"
  - "**/cast*.ts"
  - "**/*{Dial,LineServer,LineConnect,Bonjour,WebRtc,TvTab}*"
  - "ios/TabsLiteTV/**"
  - "scripts/fake-*.mjs"
---

# Casting

**Casting (Pro, full edition).** The phone is a remote for a TV through `CastRepository` (`data/cast/`), whose `CastTransport` is a `CompositeCastTransport` of these: Google Cast to the Tabs Lite Android TV app (`CastReceiver` on the TV side), and `WebRtcCastTransport`, which connects to a TV browser showing tabslite.com/cast (`web/src/views/TvCastPage.tsx`), connected with the code it shows through the `castPairings` document (`FirestoreCastSignaling`; the backend's rules allow only that exchange), and a `LanCastTransport` for each kind of TV app on the Wi-Fi. Don't add a WebRTC library, which was 43 MB of the APK (CI checks): `TinyWebRtcPeerChannel` (one in `app/src/full`, one in `iosMain`) uses our own [tiny-webrtc](https://github.com/More-Than-Solitaire/tiny-webrtc), which runs WebRTC in the system's web view, in a page that's never shown. `LanCastTransport` casts to the Roku and Fire TV apps: `DialTvs` finds and launches them over DIAL, and they then take a TCP connection on port 8791 (`SocketLineConnector`; `SocketLineServer` is Fire TV's end, in the `amazon` flavor) carrying a line of JSON per message, in the clear. It casts to Apple TVs the same way (`LanTvs` is what differs: `LaunchedTvs`, `AppleTvs`): the TV app (`BonjourLineServer` in `ios/TabsLiteTV`) advertises `_tabslite._tcp` with Bonjour while it's open (`NsdBonjourSearch` finds it) and serves phones with `LanCastReceiverTransport`; `TvTabRemote` lets the phone control its tab screen, and the Android TV app's (`rememberTvRemote`). Nothing can open an app on an Apple TV from outside, and tvOS shows no notification banners for apps, so TVs cast to before are saved in `Settings.savedAppleTvs`, and picking one while the app is closed waits 2 minutes for the user to open it. `node scripts/fake-apple-tv.mjs` stands in for the TV app, to try the phone's side, and `scripts/fake-phone.mjs` for a phone, which CI casts from. All carry `CastProtocol`'s JSON. The Cast button opens `ui/cast/CastPicker.kt`, which lists every transport's devices and takes a code, and the one picked decides the transport. The iOS app (`createIosCastTransport`, `ios/TabsLite/Cast/CastPicker.swift`) has Google Cast and TV browsers, but not Fire TV or Roku, which it would need Apple's multicast entitlement to find, or Apple TV yet.
