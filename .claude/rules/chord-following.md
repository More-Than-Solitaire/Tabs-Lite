---
paths:
  - "**/*ChordFollow*"
  - "shared/src/**/audio/**"
  - "web/src/audio/chord*"
  - "web/src/model/{chordFollower,chordCalibrator,chordListening,chroma}.ts"
---

# Chord following (Smart Scroll)

`ChordFollowSession` (`ui/tab/`) is the tab screen's side of it: it opens and closes the microphone, keeps the position and runs calibrations. `TabViewModel` only forwards to it and shows its state. The microphone must be off whenever the screen is hidden or closed, which `ChordFollowingTest` checks with `FakeMicrophone.openCount`.

Before changing how chord following (Smart Scroll) works, replay real players' recordings through it with the code as it is and again with the change: `./gradlew -q :shared:replayChordFollowing --args="<folder> --save before.json"`, then `--args="<folder> --compare before.json"`. Download the recordings with `gcloud storage cp "gs://tabslite.firebasestorage.app/chordFollowRecordings/*.tlcf" <folder>` to a folder outside the repo, and don't commit them. The scoring is `ChordFollowReplay` (`shared/src/androidHostTest`): calibrations are the best evidence, since the player said where they were throughout; in sessions only taps say so, and players only tap once it's far off, often later in a break, so few taps don't mean it was right. A change to `ChordFollowCalibration.DEFAULT` needs a new `DEFAULTS_VERSION` and its values in `ChordFollowReplay.PAST_DEFAULTS`.

The website has a port of the detection, following and calibration (`web/src/model/chordFollower.ts` and the files it imports, heard through `web/src/audio/chordAudio.ts` in a worker). It gave the same result as the Kotlin on every frame of the recordings, so change both together, constants included. It sends the same session and calibration reports (`web/src/model/chordFollowReport.ts`) to the same Firestore collections, but no recordings or usage metrics. A report's `instrument` tells them apart: the website's starts with a small letter (`guitar`), the app's with a capital (`Guitar`), so ignore case when grouping by it. `web/src/audio/chordFollowSession.ts` is its `ChordFollowSession`, and `web/test/chordFollowSession.test.ts` has the scenarios of `ChordFollowingTest` that are the session's.
