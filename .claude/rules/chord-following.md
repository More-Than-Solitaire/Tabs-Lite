---
paths:
  - "**/*ChordFollow*"
  - "shared/src/**/audio/**"
---

# Chord following (Smart Scroll)

Before changing how chord following (Smart Scroll) works, replay real players' recordings through it with the code as it is and again with the change: `./gradlew -q :shared:replayChordFollowing --args="<folder> --save before.json"`, then `--args="<folder> --compare before.json"`. Download the recordings with `gcloud storage cp "gs://tabslite.firebasestorage.app/chordFollowRecordings/*.tlcf" <folder>` to a folder outside the repo, and don't commit them. The scoring is `ChordFollowReplay` (`shared/src/androidHostTest`): calibrations are the best evidence, since the player said where they were throughout; in sessions only taps say so. A change to `ChordFollowCalibration.DEFAULT` needs a new `DEFAULTS_VERSION` and its values in `ChordFollowReplay.PAST_DEFAULTS`.
