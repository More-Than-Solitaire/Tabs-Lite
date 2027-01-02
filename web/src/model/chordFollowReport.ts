/**
 * What's sent to improve chord following: how a stretch of it went, and what a calibration found. Numbers and the tab's ID, never audio
 * or who played. Port of the app's `audio/ChordFollowSessionRecorder.kt` and the reports of `audio/ChordFollowCalibrator.kt`, without the
 * numbers only its usage metrics have; keep both in step.
 */
import type { ChordFollowState, FrameUse } from './chordFollower';
import { distinctChords, type ChordSequence } from './chordSequence';
import { DEFAULT_CALIBRATION, DEFAULTS_VERSION, type ChordFollowCalibration } from './chordTemplate';
import { isSilent, OCTAVE_BANDS, type ChromaFrame } from './chroma';

/** Frames quieter than this aren't counted as the player playing, whatever the calibration */
export const QUIETEST_RMS = 0.0005;
/** The step of the position traces in a report, in ms */
export const TRACE_MS = 500;
/** Traces stop after this many steps (10 minutes): the backend refuses more */
export const MAX_TRACE_STEPS = 1200;
/** At most this many chords are reported: the backend refuses more */
export const MAX_REPORTED_CHORDS = 24;
/** Sessions with less sound than this, in seconds, aren't reported */
export const MIN_SESSION_SOUND_SECONDS = 30;
/** At most this many corrections are reported: the backend refuses more */
export const MAX_CORRECTIONS = 100;
/** Moves of the position in this many ms of audio from the start aren't corrections */
const CORRECTIONS_IGNORED_MS = 5_000;
/** The longest time between frames counted, in ms, so a stall in the audio isn't counted as playing */
const MAX_FRAME_MS = 500;

/** Which tab's chords were followed, and as what, as its content can't be rebuilt from its ID alone once it's transposed or simplified */
export interface ChordFollowTab {
  /** The tab's ID */
  tabId: string;
  /** Half steps the tab was transposed by */
  transpose: number;
  /** Whether its chords were simplified, so they aren't all the tab's own */
  simplified: boolean;
}

/** The range of what was heard while playing: a ukulele has nothing below middle C, a bass a lot below low E */
export interface PitchRange {
  /** The share of the sound in each octave from 30 Hz (`OCTAVE_BANDS`), averaged over the frames */
  octaveEnergy: number[];
  /** The 10th, 50th and 90th percentiles of each frame's lowest strong note, in Hz */
  lowestHzPercentiles: number[];
  /** The same for each frame's highest strong note */
  highestHzPercentiles: number[];
}

/** The player moved the position by hand: where following had them, and where they really were */
export interface Correction {
  /** Seconds of audio since the session started */
  atSeconds: number;
  /** The chord following was on just before */
  from: number;
  /** The chord the player moved it to */
  to: number;
}

/** How one stretch of chord following went in real use, as the backend's rules take it; times are in seconds and shares from 0 to 1 */
export interface ChordFollowSessionReport {
  /** `DEFAULTS_VERSION` when it was made */
  defaultsVersion: number;
  /** The calibration following used */
  calibration: ChordFollowCalibration;
  /** Whether `calibration` was fitted to the player */
  calibrated: boolean;
  /** The tab's capo fret */
  capo: number;
  /** The last key offset following worked out, 0..11, or null if it never did */
  keyOffset: number | null;
  /** Whether the key offset was known from calibrating on this tab */
  keyFromCalibration: boolean;
  /** The microphone's sample rate, in Hz */
  sampleRate: number;
  /** The instrument picked in the settings. The website's names start with a small letter and the app's with a capital, which tells them apart */
  instrument: string;
  /** How many chords the tab has, repeats included */
  tabChords: number;
  /** How many different chords the tab has */
  distinctChords: number;
  /** How many times the followed position moved, the player's corrections included */
  chordChanges: number;
  /** Audio heard, silence included */
  durationSeconds: number;
  /** Sound heard: louder than `QUIETEST_RMS` */
  soundSeconds: number;
  /** The share of the sound frames dropped as quieter than the calibration's quietest sound */
  droppedSilent: number;
  /** The share dropped as noise */
  droppedNoise: number;
  /** The share dropped as matching none of the song's chords */
  droppedNoMatch: number;
  /** Sound until the key offset was worked out, or null if it never was */
  keyFoundSeconds: number | null;
  /** Audio spent working out the key */
  listeningSeconds: number;
  /** Audio spent following */
  followingSeconds: number;
  /** Audio spent lost */
  lostSeconds: number;
  /** Whether following was struggling at any point */
  struggled: boolean;
  /** Audio during which it was */
  strugglingSeconds: number;
  /** Each time the player put the position right by hand, up to `MAX_CORRECTIONS` */
  corrections: Correction[];
  /** Whether calibrating was offered during this session */
  calibrationOffered: boolean;
  /** Whether the player started calibrating, which ended this session */
  calibrationStarted: boolean;
  /** Where following was, every `TRACE_MS` */
  positions: number[];
  /** What range the instrument sounded in while `positions` was recorded */
  pitchRange: PitchRange;
  /** The tab followed, or null if it isn't known */
  tab: ChordFollowTab | null;
}

/** How following a replay of the recording went with one calibration; shares are from 0 to 1 */
export interface Replay {
  /** The share of labelled sound frames on which it was on the chord the player was on */
  accuracy: number;
  /** The share of the sound frames dropped as quieter than the calibration's quietest sound */
  droppedSilent: number;
  /** The share dropped as noise */
  droppedNoise: number;
  /** The share dropped as matching none of the song's chords */
  droppedNoMatch: number;
  /** Seconds of sound until it worked out the key, or null if it never did */
  keyFoundSeconds: number | null;
  /** The 50th and 90th percentiles of seconds from each chord change to following being on that chord, over those it reached */
  landingSecondsPercentiles: number[];
  /** The share of chord changes it never reached before the next one */
  missedChanges: number;
  /** Where following was, every `TRACE_MS` */
  positions: number[];
}

/** What was heard while the player was on one chord */
export interface ReportedChord {
  /** The chord's name as the tab shows it */
  name: string;
  /** How many frames were heard */
  frames: number;
  /** Their average chroma, C = 0, as heard (so shifted by the key offset) */
  chroma: number[];
  /** The share of them, 0..1, that the default templates took for this chord or one with the same notes */
  defaultAccuracy: number;
  /** The same with the fitted templates */
  fittedAccuracy: number;
}

/** What a calibration found, as the backend's rules take it; lists of percentiles are the 10th, 50th and 90th */
export interface ChordFollowCalibrationReport {
  /** `DEFAULTS_VERSION` when it was made */
  defaultsVersion: number;
  /** The fitted calibration */
  calibration: ChordFollowCalibration;
  /** Whether it's used from now on */
  applied: boolean;
  /** How well the calibration in use before followed the recording, as in `Replay.accuracy` */
  accuracyBefore: number;
  /** How well the defaults followed it */
  accuracyDefault: number;
  /** How well `calibration` followed it */
  accuracyAfter: number;
  /** The tab's capo fret */
  capo: number;
  /** Semitones between the chords as shown and as played, 0..11 */
  keyOffset: number;
  /** Seconds of sound heard */
  soundSeconds: number;
  /** Frames used to fit it */
  frames: number;
  /** How many times the player moved to the next chord */
  chordChanges: number;
  /** The frames' RMS level */
  rmsPercentiles: number[];
  /** The frames' spectral flatness */
  flatnessPercentiles: number[];
  /** Each frame's best match with the song's chords, with the default templates */
  bestMatchPercentiles: number[];
  /** The same for the chord being played */
  playedMatchPercentiles: number[];
  /** What was heard for each chord played, up to `MAX_REPORTED_CHORDS` */
  chords: ReportedChord[];
  /** How following went with the defaults */
  defaultReplay: Replay;
  /** How it went with `calibration` */
  fittedReplay: Replay;
  /** The chord the player said they were on, every `TRACE_MS`, to compare with `Replay.positions` */
  tappedPositions: number[];
  /** The seconds between the player's moves to the next chord */
  chordSecondsPercentiles: number[];
  /** As in `ChordFollowSessionReport` */
  tabChords: number;
  /** As in `ChordFollowSessionReport` */
  distinctChords: number;
  /** As in `ChordFollowSessionReport` */
  sampleRate: number;
  /** As in `ChordFollowSessionReport` */
  instrument: string;
  /** What range the instrument being played sounds in */
  pitchRange: PitchRange;
  /** The tab played, or null if it isn't known */
  tab: ChordFollowTab | null;
}

/** What only the page knows about a session, for its report */
export interface SessionDetails {
  /** As in `ChordFollowSessionReport` */
  instrument: string;
  /** As in `ChordFollowSessionReport` */
  calibrationOffered: boolean;
  /** As in `ChordFollowSessionReport` */
  calibrationStarted: boolean;
}

/** `value` rounded to one decimal place */
const round1 = (value: number): number => Math.round(value * 10) / 10;
/** `value` rounded to three decimal places, so uploads stay small */
export const round3 = (value: number): number => Math.round(value * 1000) / 1000;
/** `count` out of `total`, rounded to three decimal places; 0 when there's no total */
export const share = (count: number, total: number): number => (total === 0 ? 0 : round3(count / total));

/** The `fraction` percentile of `values` (nearest rank); 0 if there are none */
export const percentile = (values: number[], fraction: number): number => percentilesOf(values, [fraction])[0];
/** The 10th, 50th and 90th percentiles of `values`, to three decimal places */
export const percentiles = (values: number[]): number[] => percentilesOf(values, [0.1, 0.5, 0.9]).map(round3);

/** Each of the `fractions` percentiles of `values` (nearest rank); 0s if there are none */
function percentilesOf(values: number[], fractions: number[]): number[] {
  const sorted = [...values].sort((a, b) => a - b);
  return fractions.map((fraction) => sorted[Math.round((sorted.length - 1) * fraction)] ?? 0);
}

/** Adds up what range sound frames were in */
export class PitchRangeAccumulator {
  /** The sum of the frames' `octaveEnergy` */
  private readonly octaveEnergy = new Float64Array(OCTAVE_BANDS);
  /** How many frames were added */
  private frames = 0;
  /** Each frame's lowest strong note, in Hz, where it had one */
  private readonly lowestHz: number[] = [];
  /** Each frame's highest strong note, in Hz, where it had one */
  private readonly highestHz: number[] = [];

  /** Counts `frame`, which should be sound rather than silence */
  add(frame: ChromaFrame): void {
    this.frames++;
    for (let b = 0; b < OCTAVE_BANDS; b++) this.octaveEnergy[b] += frame.octaveEnergy[b];
    if (frame.lowestHz > 0) this.lowestHz.push(frame.lowestHz);
    if (frame.highestHz > 0) this.highestHz.push(frame.highestHz);
  }

  /** The range of the frames added; all zeros if there were none */
  result(): PitchRange {
    return {
      octaveEnergy: Array.from(this.octaveEnergy, (energy) => (this.frames === 0 ? 0 : round3(energy / this.frames))),
      lowestHzPercentiles: percentiles(this.lowestHz).map(round1),
      highestHzPercentiles: percentiles(this.highestHz).map(round1),
    };
  }
}

/** Builds a `ChordFollowSessionReport` while following runs, without keeping the audio. */
export class ChordFollowSessionRecorder {
  /** How many sound frames the follower used in each way */
  private readonly uses: Record<FrameUse, number> = { Silent: 0, Noise: 0, NoMatch: 0, Used: 0 };
  /** How many sound frames were heard */
  private soundFrames = 0;
  /** As in `ChordFollowSessionReport` */
  private durationSeconds = 0;
  /** As in `ChordFollowSessionReport` */
  private soundSeconds = 0;
  /** As in `ChordFollowSessionReport` */
  private keyFoundSeconds: number | null = null;
  /** As in `ChordFollowSessionReport` */
  private keyOffset: number | null = null;
  /** Seconds of audio in each status */
  private readonly statusSeconds: Record<ChordFollowState['status'], number> = { Listening: 0, Following: 0, Lost: 0 };
  /** As in `ChordFollowSessionReport` */
  private struggled = false;
  /** As in `ChordFollowSessionReport` */
  private strugglingSeconds = 0;
  /** As in `ChordFollowSessionReport` */
  private chordChanges = 0;
  /** As in `ChordFollowSessionReport` */
  private readonly corrections: Correction[] = [];
  /** As in `ChordFollowSessionReport` */
  private readonly positions: number[] = [];
  /** When the next trace step is due, or null before the first frame */
  private nextTraceMs: number | null = null;
  /** The pitch range of the sound frames while the trace runs */
  private readonly pitchRange = new PitchRangeAccumulator();
  /** When the first frame was heard, or null before it */
  private firstTimeMs: number | null = null;
  /** When the latest frame was heard, or null before the first */
  private lastTimeMs: number | null = null;
  /** The chord following was on at the latest frame, or null before the first */
  private lastIndex: number | null = null;

  /** `keyFromCalibration` is whether the key was known from calibrating on this tab, so following didn't search for it */
  constructor(
    private readonly sequence: ChordSequence,
    private readonly capo: number,
    private readonly calibration: ChordFollowCalibration,
    private readonly keyFromCalibration: boolean,
    private readonly tab: ChordFollowTab | null = null,
  ) {}

  /** Records a frame heard at `timeMs`, after which following was at `state`, having used the frame as `use` */
  add(frame: ChromaFrame, timeMs: number, state: ChordFollowState, use: FrameUse): void {
    const seconds = this.lastTimeMs === null ? 0 : Math.min(MAX_FRAME_MS, Math.max(0, timeMs - this.lastTimeMs)) / 1000;
    this.firstTimeMs ??= timeMs;
    this.lastTimeMs = timeMs;
    this.durationSeconds += seconds;
    this.statusSeconds[state.status] += seconds;
    if (state.struggling) {
      this.struggled = true;
      this.strugglingSeconds += seconds;
    }
    if (this.lastIndex !== null && state.eventIndex !== this.lastIndex) this.chordChanges++;
    this.lastIndex = state.eventIndex;

    const tracing = this.positions.length < MAX_TRACE_STEPS;
    // frames quieter than the calibration's quietest sound have no chroma, but still their level, so sound is judged by level
    // alone, or droppedSilent would always be 0
    if (frame.rms >= QUIETEST_RMS) {
      this.soundFrames++;
      this.uses[use]++;
      this.soundSeconds += seconds;
      if (tracing && !isSilent(frame)) this.pitchRange.add(frame);
    }
    if (state.keyOffset !== null) {
      this.keyOffset = state.keyOffset;
      this.keyFoundSeconds ??= this.soundSeconds;
    }

    const due = this.nextTraceMs ?? timeMs;
    if (tracing && timeMs >= due) {
      this.positions.push(state.eventIndex);
      this.nextTraceMs = due + TRACE_MS;
    }
  }

  /** The player put the position right by hand, to the chord at `eventIndex`; ignored in the first seconds, when the page does as following starts */
  correction(eventIndex: number): void {
    const { firstTimeMs, lastTimeMs, lastIndex } = this;
    if (firstTimeMs === null || lastTimeMs === null || lastIndex === null) return;
    if (lastTimeMs - firstTimeMs < CORRECTIONS_IGNORED_MS || this.corrections.length >= MAX_CORRECTIONS) return;
    this.corrections.push({ atSeconds: round3((lastTimeMs - firstTimeMs) / 1000), from: lastIndex, to: eventIndex });
  }

  /** What was recorded with a microphone at `sampleRate` Hz; null if under `MIN_SESSION_SOUND_SECONDS` of sound was heard, too little to say anything */
  report(sampleRate: number, { instrument, calibrationOffered, calibrationStarted }: SessionDetails): ChordFollowSessionReport | null {
    if (this.soundSeconds < MIN_SESSION_SOUND_SECONDS) return null;
    const { calibration, uses, soundFrames, statusSeconds } = this;
    return {
      defaultsVersion: DEFAULTS_VERSION,
      calibration,
      calibrated: !isDefault(calibration),
      capo: this.capo,
      keyOffset: this.keyOffset,
      keyFromCalibration: this.keyFromCalibration,
      sampleRate,
      instrument,
      tabChords: this.sequence.events.length,
      distinctChords: distinctChords(this.sequence).length,
      chordChanges: this.chordChanges,
      durationSeconds: round3(this.durationSeconds),
      soundSeconds: round3(this.soundSeconds),
      droppedSilent: share(uses.Silent, soundFrames),
      droppedNoise: share(uses.Noise, soundFrames),
      droppedNoMatch: share(uses.NoMatch, soundFrames),
      keyFoundSeconds: this.keyFoundSeconds === null ? null : round3(this.keyFoundSeconds),
      listeningSeconds: round3(statusSeconds.Listening),
      followingSeconds: round3(statusSeconds.Following),
      lostSeconds: round3(statusSeconds.Lost),
      struggled: this.struggled,
      strugglingSeconds: round3(this.strugglingSeconds),
      corrections: this.corrections,
      calibrationOffered,
      calibrationStarted,
      positions: this.positions,
      pitchRange: this.pitchRange.result(),
      tab: this.tab,
    };
  }
}

/** Whether `calibration` is the same as the defaults */
const isDefault = (calibration: ChordFollowCalibration): boolean =>
  (Object.keys(DEFAULT_CALIBRATION) as (keyof ChordFollowCalibration)[]).every((key) => calibration[key] === DEFAULT_CALIBRATION[key]);
