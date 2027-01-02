/**
 * What the worker behind Smart Scroll does with the microphone's samples: follows the chords, or calibrates. Port of the app's
 * `audio/ChordFollowListener.kt` and the recording part of `ui/tab/ChordFollowSession.kt`. Free of Web Audio, so it's tested in Node.
 */
import { ChordCalibrationRecording, fitCalibration, type ChordFollowCalibrationResult } from './chordCalibrator';
import { ChordFollower, type ChordFollowerOptions, type ChordFollowState, type SeekPrecision } from './chordFollower';
import { ChordFollowSessionRecorder, QUIETEST_RMS, type ChordFollowSessionReport, type ChordFollowTab, type SessionDetails } from './chordFollowReport';
import type { ChordSequence } from './chordSequence';
import { DEFAULT_CALIBRATION, type ChordFollowCalibration } from './chordTemplate';
import { ChromaExtractor, SlidingWindows, WINDOW_SIZE, type ChromaFrame } from './chroma';

/** New samples between analyses, as in the app: about 23 times a second at 48 kHz */
export const HOP_SIZE = 2048;

/** What following needs to know to start */
export interface FollowOptions extends ChordFollowerOptions {
  /** The tab's chords; there must be some */
  sequence: ChordSequence;
  /** The last chord on the player's screen, or null if unknown */
  lastVisible?: number | null;
  /** The tab the chords are of, for the report; null if unknown */
  tab?: ChordFollowTab | null;
}

/** How far a calibration is */
export interface CalibrationProgress {
  /** The chord the player said they're on */
  eventIndex: number;
  /** How many times they moved to the next chord */
  chordChanges: number;
  /** Whether enough was heard to work out a calibration */
  canFinish: boolean;
}

/** Something that takes in samples from the microphone */
export interface SampleListener {
  /** The microphone was opened (again), at `sampleRate` Hz; what was heard before it is over */
  open(sampleRate: number): void;
  /** Takes in the next samples */
  hear(samples: Float32Array): void;
}

/** Follows the chords heard, calling `onState` when what the screen shows changes: the chord, status, key or struggling. */
export class FollowListener implements SampleListener {
  /** Works out the position */
  private readonly follower: ChordFollower;
  /** Summarizes how it goes */
  private readonly recorder: ChordFollowSessionRecorder;
  /** The microphone's sample rate in Hz, or 0 before it opens */
  private sampleRate = 0;
  /** Turns the samples into windows, or null before the microphone opens */
  private windows: SlidingWindows | null = null;
  /** The state last reported */
  private shown: ChordFollowState | null = null;

  /** Reports the state it starts in at once */
  constructor(
    private readonly options: FollowOptions,
    private readonly onState: (state: ChordFollowState) => void,
  ) {
    this.follower = new ChordFollower(options.sequence, options);
    this.follower.lastVisibleEventIndex = options.lastVisible ?? null;
    const { sequence, capo = 0, calibration = DEFAULT_CALIBRATION, knownKeyOffset, tab } = options;
    this.recorder = new ChordFollowSessionRecorder(sequence, capo, calibration, knownKeyOffset != null, tab);
    this.report();
  }

  open(sampleRate: number): void {
    this.sampleRate = sampleRate;
    this.windows = chromaWindows(sampleRate, this.options.calibration?.minRms, (frame, timeMs) => {
      this.follower.process(frame, timeMs);
      this.recorder.add(frame, timeMs, this.follower.state, this.follower.lastFrameUse);
      this.report();
    });
  }

  hear(samples: Float32Array): void {
    this.windows?.add(samples);
  }

  /** Moves to the chord at `eventIndex`, as `ChordFollower.seek` does */
  seek(eventIndex: number, precision: SeekPrecision): void {
    this.follower.seek(eventIndex, precision);
    this.recorder.correction(eventIndex);
    this.report();
  }

  /** How following went, to send; null if too little was heard to say anything */
  sessionReport(details: SessionDetails): ChordFollowSessionReport | null {
    return this.recorder.report(this.sampleRate, details);
  }

  /** The last chord on the player's screen is now `eventIndex` (null if unknown), which it doesn't move past */
  setLastVisible(eventIndex: number | null): void {
    this.follower.lastVisibleEventIndex = eventIndex;
  }

  /** Calls `onState` if the state changed in anything but its confidence */
  private report(): void {
    const { state } = this.follower;
    const { shown } = this;
    const same =
      shown !== null &&
      shown.eventIndex === state.eventIndex &&
      shown.status === state.status &&
      shown.keyOffset === state.keyOffset &&
      shown.struggling === state.struggling;
    if (same) return;
    this.shown = state;
    this.onState(state);
  }
}

/** Records what's heard while the player says which chord they're on, calling `onProgress` when that or `canFinish` changes. */
export class CalibrationListener implements SampleListener {
  /** What was heard, and the player's moves */
  private readonly recording: ChordCalibrationRecording;
  /** The microphone's sample rate in Hz, or 0 before it opens */
  private sampleRate = 0;
  /** Turns the samples into windows, or null before the microphone opens */
  private windows: SlidingWindows | null = null;

  /** Starts at the chord at `startIndex` of `sequence`, which is `tab`'s (null if unknown) */
  constructor(
    sequence: ChordSequence,
    startIndex: number,
    private readonly onProgress: (progress: CalibrationProgress) => void,
    tab: ChordFollowTab | null = null,
  ) {
    this.recording = new ChordCalibrationRecording(sequence, startIndex, tab);
    this.report();
  }

  open(sampleRate: number): void {
    this.sampleRate = sampleRate;
    // the microphone closes while the screen is away; carry on the clock so the chord changes stay in order
    const startMs = (this.recording.lastTimeMs ?? 0) + 1;
    this.windows = chromaWindows(sampleRate, QUIETEST_RMS, (frame, timeMs) => {
      const couldFinish = this.recording.canFinish;
      this.recording.add(frame, startMs + timeMs);
      if (this.recording.canFinish !== couldFinish) this.report();
    });
  }

  hear(samples: Float32Array): void {
    this.windows?.add(samples);
  }

  /** The player moved on to the next chord */
  next(): void {
    this.recording.next();
    this.report();
  }

  /** The player says they're on the chord at `eventIndex` */
  setPosition(eventIndex: number): void {
    this.recording.setPosition(eventIndex);
    this.report();
  }

  /** Works out a calibration to use instead of `current` on a tab with `capo`, or null if too little was heard. Takes a while. `instrument` is for its report. */
  finish(capo: number, current: ChordFollowCalibration, instrument: string): ChordFollowCalibrationResult | null {
    return fitCalibration(this.recording, capo, current, this.sampleRate, instrument);
  }

  /** Calls `onProgress` with where the recording is */
  private report(): void {
    const { eventIndex, chordChanges, canFinish } = this.recording;
    this.onProgress({ eventIndex, chordChanges, canFinish });
  }
}

/** Takes in samples and calls `onFrame` with what's heard, and when in ms; blocks quieter than `minRms` are silent */
function chromaWindows(sampleRate: number, minRms: number | undefined, onFrame: (frame: ChromaFrame, timeMs: number) => void): SlidingWindows {
  const extractor = new ChromaExtractor(sampleRate, minRms);
  // time is counted in samples heard, so pauses in delivery don't look like the player stopping
  let samplesHeard = 0;
  return new SlidingWindows(WINDOW_SIZE, HOP_SIZE, (window) => {
    samplesHeard += HOP_SIZE;
    onFrame(extractor.process(window), Math.floor((samplesHeard * 1000) / sampleRate));
  });
}
