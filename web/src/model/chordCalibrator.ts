/**
 * Fits how chord following reads the microphone to one player. Port of the app's `audio/ChordFollowCalibrator.kt`; keep both in step.
 */
import { ChordFollower, type FrameUse } from './chordFollower';
import {
  MAX_REPORTED_CHORDS,
  MAX_TRACE_STEPS,
  percentile,
  percentiles,
  PitchRangeAccumulator,
  QUIETEST_RMS,
  round3,
  share,
  TRACE_MS,
  type ChordFollowCalibrationReport,
  type ChordFollowTab,
  type Replay,
  type ReportedChord,
} from './chordFollowReport';
import { distinctChords, nextDifferentChord, type ChordSequence } from './chordSequence';
import { chordMatch, chordTemplate, DEFAULT_CALIBRATION, DEFAULTS_VERSION, mod12, type ChordFollowCalibration } from './chordTemplate';
import { isSilent, type ChromaFrame } from './chroma';

/** The fewest moves to the next chord a calibration needs */
export const MIN_CHORD_CHANGES = 6;
/** The fewest seconds of sound a calibration needs */
export const MIN_SOUND_SECONDS = 20;

/**
 * A frame is on the chord the player tapped for up to this many ms after it: they tap about 200 ms after changing chord, and
 * frames are timed at the end of their 170 ms window, 85 ms after its middle.
 */
const TAP_LATENCY_MS = 115;
/** Frames this close to a chord change, in ms, could be either chord, so they aren't used */
const GUARD_MS = 250;
/** The fewest usable frames to fit to, about ten seconds */
const MIN_FRAMES = 200;
/** Template weights for the chord's third and fifth tried, relative to the root's */
const TONE_WEIGHTS = [0.5, 0.65, 0.8, 1];
/** Template weights for notes added to the triad tried, relative to the root's */
const EXTENSION_WEIGHTS = [0.2, 0.35, 0.5, 0.8];
/** Weights for the fifth above each note tried */
const FIFTH_WEIGHTS = [0, 0.1, 0.25, 0.4, 0.6];
/** Weights for the major third above each note tried */
const THIRD_WEIGHTS = [0, 0.1, 0.2, 0.35];
/** `ChordFollowCalibration.sharpness` values tried */
const SHARPNESSES = [3, 5, 8];
/** How much better (a share of frames, 0..1) a fit must follow the recording than the calibration in use to be kept */
const MIN_GAIN = 0.03;
/** A fit whose replay misses this share of the chord changes or more isn't kept, however its accuracy compares */
const MAX_MISSED_CHANGES = 0.5;
/** The loosest `ChordFollowCalibration.maxFlatness` fitted: flatter than this is noise for anyone */
const MAX_FITTED_FLATNESS = 0.6;
/** The loosest `ChordFollowCalibration.minMatch` fitted */
const MIN_FITTED_MATCH = 0.2;

/** `value` limited to `min`..`max` */
const clamp = (value: number, min: number, max: number): number => Math.min(max, Math.max(min, value));

/**
 * What was heard while the player calibrated chord following, and when they moved to each chord. Only in memory, as the notes
 * heard rather than audio, and gone once the calibration is worked out.
 */
export class ChordCalibrationRecording {
  /** Each frame heard, in order, with when it was heard in ms */
  readonly frames: { frame: ChromaFrame; timeMs: number }[] = [];
  /** When the player moved to each chord, in ms on the frames' clock (-Infinity before any), with its index in the sequence */
  readonly changes: { atMs: number; index: number }[];
  /** How many times the player moved to the next chord */
  chordChanges = 0;
  /** Seconds of sound heard: louder than the quietest a calibration accepts */
  soundSeconds = 0;

  /** `startIndex` is the chord of `sequence` the player starts on, and `tab` the one played, or null if it isn't known */
  constructor(
    readonly sequence: ChordSequence,
    startIndex: number,
    readonly tab: ChordFollowTab | null = null,
  ) {
    this.changes = [{ atMs: -Infinity, index: clamp(startIndex, 0, sequence.events.length - 1) }];
  }

  /** When the latest frame was heard, or null before the first */
  get lastTimeMs(): number | null {
    return this.frames.at(-1)?.timeMs ?? null;
  }

  /** The chord the player said they're on */
  get eventIndex(): number {
    return this.changes[this.changes.length - 1].index;
  }

  /** Whether there's enough to fit a calibration to */
  get canFinish(): boolean {
    return this.chordChanges >= MIN_CHORD_CHANGES && this.soundSeconds >= MIN_SOUND_SECONDS;
  }

  /** Records a frame heard at `timeMs` */
  add(frame: ChromaFrame, timeMs: number): void {
    const last = this.frames.at(-1);
    if (last && last.frame.rms >= QUIETEST_RMS) this.soundSeconds += clamp(timeMs - last.timeMs, 0, 500) / 1000;
    this.frames.push({ frame, timeMs });
  }

  /**
   * The player moved on to the next chord just now: the next one with a different name, since a chord written several times in a
   * row (G G G G) is one chord to play. Does nothing on the last chord.
   */
  next(): void {
    const next = nextDifferentChord(this.sequence, this.eventIndex);
    if (next === null) return;
    this.moveTo(next);
    this.chordChanges++;
  }

  /** The player says they're on the chord at `index` (they tapped it or scrolled to it) */
  setPosition(index: number): void {
    this.moveTo(clamp(index, 0, this.sequence.events.length - 1));
  }

  /** Records the move to `index` as happening at the latest frame */
  private moveTo(index: number): void {
    const atMs = this.lastTimeMs ?? -Infinity;
    // a move before any new audio replaces the last one, so its frames aren't labelled twice
    if (this.changes.length > 1 && this.changes[this.changes.length - 1].atMs === atMs) this.changes.pop();
    this.changes.push({ atMs, index });
  }
}

/** The result of calibrating */
export interface ChordFollowCalibrationResult {
  /** The calibration fitted to the recording */
  calibration: ChordFollowCalibration;
  /** Semitones between the chords as shown and as played, 0..11 */
  keyOffset: number;
  /** Whether `calibration` follows the recording clearly better than the one in use before, so it's worth using */
  improved: boolean;
  /** What's sent to improve the defaults: numbers about the recording, never the audio */
  report: ChordFollowCalibrationReport;
}

/** A frame the player labelled, with the index in the sequence of the chord they were on */
interface Labelled {
  /** What was heard */
  frame: ChromaFrame;
  /** The chord played */
  eventIndex: number;
}

/** How chord templates fared on frames one at a time; compared by `accuracy`, then by `meanMargin` */
interface Scores {
  /** The share of frames whose likeliest chord in the song was the one played, or one with the same notes */
  accuracy: number;
  /** The played chord's match minus the best of the chords with other notes, averaged over the frames */
  meanMargin: number;
  /** Each frame's best match with any of the song's chords */
  bestMatches: number[];
  /** Each frame's match with the chord played */
  playedMatches: number[];
  /** For each chord name played, how many of its frames it, or one with the same notes, was the likeliest for */
  correctByName: Map<string, number>;
}

/**
 * Fits a calibration to `recording` of a tab with `capo`, comparing it with `current` (the one in use); null if too little of it can
 * be used. `sampleRate` (Hz) and `instrument` only go into the report. It takes a second or more on a phone, so call it in a worker.
 */
export function fitCalibration(
  recording: ChordCalibrationRecording,
  capo: number,
  current: ChordFollowCalibration,
  sampleRate = 0,
  instrument = '',
): ChordFollowCalibrationResult | null {
  const { sequence } = recording;
  const labels = labelFrames(recording);
  const usable = usableFrames(recording, labels);
  const playedNotes = new Set(usable.map(({ eventIndex }) => sequence.events[eventIndex].pitchClasses));
  if (usable.length < MIN_FRAMES || playedNotes.size < 2) return null;

  const keyOffset = likeliestKeyOffset(usable, sequence, capo);
  let templates: ChordFollowCalibration = DEFAULT_CALIBRATION;
  const defaultScores = classify(usable, sequence, keyOffset, templates);
  let fittedScores = defaultScores;
  for (const toneWeight of TONE_WEIGHTS) {
    for (const extensionWeight of EXTENSION_WEIGHTS) {
      for (const fifthAboveWeight of FIFTH_WEIGHTS) {
        for (const majorThirdAboveWeight of THIRD_WEIGHTS) {
          const weights = { rootWeight: 1, toneWeight, extensionWeight, fifthAboveWeight, majorThirdAboveWeight };
          const candidate = { ...DEFAULT_CALIBRATION, ...weights };
          const scores = classify(usable, sequence, keyOffset, candidate);
          const better =
            scores.accuracy !== fittedScores.accuracy
              ? scores.accuracy > fittedScores.accuracy
              : scores.meanMargin > fittedScores.meanMargin;
          if (!better) continue;
          fittedScores = scores;
          templates = candidate;
        }
      }
    }
  }

  const { minRms: defaultRms, maxFlatness: defaultFlatness, minMatch: defaultMatch } = DEFAULT_CALIBRATION;
  const levels = usable.map(({ frame }) => frame.rms);
  const minRms = clamp(percentile(levels, 0.1) * 0.5, QUIETEST_RMS, defaultRms);
  const flatness = usable.filter(({ frame }) => frame.rms >= minRms).map(({ frame }) => frame.flatness);
  const maxFlatness = clamp(percentile(flatness, 0.9) * 1.1, defaultFlatness, MAX_FITTED_FLATNESS);
  const minMatch = clamp(percentile(fittedScores.bestMatches, 0.1) - 0.05, MIN_FITTED_MATCH, defaultMatch);

  const replayWith = (calibration: ChordFollowCalibration) => replay(recording, labels, capo, calibration);
  const fits = SHARPNESSES.map((sharpness) => {
    const calibration = { ...templates, minRms, maxFlatness, minMatch, sharpness };
    return { calibration, fittedReplay: replayWith(calibration) };
  });
  const { calibration, fittedReplay } = fits.reduce((best, fit) => (fit.fittedReplay.accuracy > best.fittedReplay.accuracy ? fit : best));
  const defaultReplay = replayWith(DEFAULT_CALIBRATION);
  const accuracyBefore = replayWith(current).accuracy;
  // a point or two better is chance, and a replay that misses most changes measured nothing: both of the app's
  // first real calibrations were kept that way, and one followed far worse than the defaults
  const improved = fittedReplay.accuracy >= accuracyBefore + MIN_GAIN && fittedReplay.missedChanges < MAX_MISSED_CHANGES;
  const changeTimes = recording.changes.slice(1).flatMap(({ atMs }) => (Number.isFinite(atMs) ? [atMs] : []));
  const pitchRange = new PitchRangeAccumulator();
  for (const { frame } of usable) pitchRange.add(frame);
  const report: ChordFollowCalibrationReport = {
    defaultsVersion: DEFAULTS_VERSION,
    calibration,
    applied: improved,
    accuracyBefore,
    accuracyDefault: defaultReplay.accuracy,
    accuracyAfter: fittedReplay.accuracy,
    capo,
    keyOffset,
    soundSeconds: recording.soundSeconds,
    frames: usable.length,
    chordChanges: recording.chordChanges,
    rmsPercentiles: percentiles(levels),
    flatnessPercentiles: percentiles(usable.map(({ frame }) => frame.flatness)),
    bestMatchPercentiles: percentiles(defaultScores.bestMatches),
    playedMatchPercentiles: percentiles(defaultScores.playedMatches),
    chords: reportedChords(usable, sequence, defaultScores, fittedScores),
    defaultReplay,
    fittedReplay,
    tappedPositions: tappedTrace(recording),
    chordSecondsPercentiles: percentiles(changeTimes.slice(1).map((atMs, i) => (atMs - changeTimes[i]) / 1000)),
    tabChords: sequence.events.length,
    distinctChords: distinctChords(sequence).length,
    sampleRate,
    instrument,
    pitchRange: pitchRange.result(),
    tab: recording.tab,
  };
  return { calibration, keyOffset, improved, report };
}

/** What was heard for each chord played, the most heard first */
function reportedChords(frames: Labelled[], { events }: ChordSequence, defaults: Scores, fitted: Scores): ReportedChord[] {
  const heard = new Map<string, ChromaFrame[]>();
  for (const { frame, eventIndex } of frames) {
    const { name } = events[eventIndex];
    const same = heard.get(name);
    if (same) same.push(frame);
    else heard.set(name, [frame]);
  }
  return [...heard]
    .sort(([, a], [, b]) => b.length - a.length)
    .slice(0, MAX_REPORTED_CHORDS)
    .map(([name, played]) => ({
      name,
      frames: played.length,
      chroma: Array.from({ length: 12 }, (_, p) => round3(played.reduce((sum, { chroma }) => sum + chroma[p], 0) / played.length)),
      defaultAccuracy: share(defaults.correctByName.get(name) ?? 0, played.length),
      fittedAccuracy: share(fitted.correctByName.get(name) ?? 0, played.length),
    }));
}

/** The chord the player said they were on, every `TRACE_MS` of the recording */
function tappedTrace({ frames, changes }: ChordCalibrationRecording): number[] {
  const trace: number[] = [];
  let nextTraceMs = frames[0].timeMs;
  let c = 0;
  for (const { timeMs } of frames) {
    if (timeMs < nextTraceMs || trace.length >= MAX_TRACE_STEPS) continue;
    while (c + 1 < changes.length && changes[c + 1].atMs - TAP_LATENCY_MS <= timeMs) c++;
    trace.push(changes[c].index);
    nextTraceMs += TRACE_MS;
  }
  return trace;
}

/** The key offset the default templates tell the frames' chords apart best in */
function likeliestKeyOffset(frames: Labelled[], sequence: ChordSequence, capo: number): number {
  let keyOffset = 0;
  let best = -Infinity;
  for (let offset = 0; offset < 12; offset++) {
    // in the order of the follower's prior, or following would start out expecting a key calibrating didn't find
    const prior = offset === 0 ? 0.02 : offset === mod12(capo) ? 0.01 : 0;
    const score = classify(frames, sequence, offset, DEFAULT_CALIBRATION).accuracy + prior;
    if (score > best) [best, keyOffset] = [score, offset];
  }
  return keyOffset;
}

/** For each frame of `recording`, the index of the chord the player was on, or -1 if it's too close to a change to tell */
function labelFrames({ frames, changes }: ChordCalibrationRecording): number[] {
  let c = 0;
  return frames.map(({ timeMs }) => {
    const heardMs = timeMs + TAP_LATENCY_MS;
    while (c + 1 < changes.length && changes[c + 1].atMs <= heardMs) c++;
    const nearPrevious = c > 0 && heardMs - changes[c].atMs < GUARD_MS;
    const nearNext = c + 1 < changes.length && changes[c + 1].atMs - heardMs < GUARD_MS;
    return nearPrevious || nearNext ? -1 : changes[c].index;
  });
}

/** The frames that are sound (not silence) and clearly on one chord */
function usableFrames({ frames }: ChordCalibrationRecording, labels: number[]): Labelled[] {
  return frames.flatMap(({ frame }, f) => (labels[f] >= 0 && isSound(frame) ? [{ frame, eventIndex: labels[f] }] : []));
}

/** Whether `frame` counts as the player playing */
const isSound = (frame: ChromaFrame): boolean => !isSilent(frame) && frame.rms >= QUIETEST_RMS;

/**
 * How well `calibration`'s templates, shifted by `offset`, tell each frame's chord from the song's others. As when following, chords
 * with the same notes (D and D/F#) count as one: only the lowest note tells them apart, so templates shouldn't be chosen for doing it.
 */
function classify(frames: Labelled[], sequence: ChordSequence, offset: number, calibration: ChordFollowCalibration): Scores {
  const templates = new Map<number, Float64Array>();
  for (const chord of distinctChords(sequence)) {
    if (!templates.has(chord.pitchClasses)) templates.set(chord.pitchClasses, chordTemplate(chord, offset, calibration));
  }
  const bestMatches: number[] = [];
  const playedMatches: number[] = [];
  const correctByName = new Map<string, number>();
  let correct = 0;
  let margin = 0;
  for (const { frame, eventIndex } of frames) {
    const { name, pitchClasses: played } = sequence.events[eventIndex];
    let bestOther = -Infinity;
    let playedScore = 0;
    for (const [notes, template] of templates) {
      const score = chordMatch(frame.chroma, template);
      if (notes === played) playedScore = score;
      else if (score > bestOther) bestOther = score;
    }
    if (playedScore > bestOther) {
      correct++;
      correctByName.set(name, (correctByName.get(name) ?? 0) + 1);
    }
    margin += playedScore - bestOther;
    bestMatches.push(Math.max(playedScore, bestOther));
    playedMatches.push(playedScore);
  }
  return { accuracy: correct / frames.length, meanMargin: margin / frames.length, bestMatches, playedMatches, correctByName };
}

/**
 * Follows `recording` with `calibration` as the site would (searching for the key) and says how it went. A frame counts as right
 * when following is on the chord the player was on, anywhere in a run of it written several times.
 */
function replay(recording: ChordCalibrationRecording, labels: number[], capo: number, calibration: ChordFollowCalibration): Replay {
  const { sequence, changes, frames } = recording;
  const { events } = sequence;
  const follower = new ChordFollower(sequence, { capo, startIndex: changes[0].index, calibration });
  const uses: Record<FrameUse, number> = { Silent: 0, Noise: 0, NoMatch: 0, Used: 0 };
  let sound = 0;
  let counted = 0;
  let right = 0;
  let soundSeconds = 0;
  let keyFoundSeconds: number | null = null;
  // chord changes after the start: when the chord really changed, and whether following has reached it yet
  let change = 0;
  let reached = true;
  const landings: number[] = [];
  let missed = 0;
  let lastMs: number | null = null;
  const positions: number[] = [];
  let nextTraceMs = frames[0]?.timeMs ?? 0;
  // the player taps once for a chord written several times in a row, so anywhere in that run counts
  const runStart = events.map((_, i) => i);
  for (let i = 1; i < events.length; i++) if (events[i].name === events[i - 1].name) runStart[i] = runStart[i - 1];

  frames.forEach(({ frame, timeMs }, f) => {
    // not the frame's returned state: a move below may change it
    follower.process(frame, timeMs);
    const followed = follower.state.eventIndex;
    const heard = isSound(frame);
    if (heard) {
      sound++;
      uses[follower.lastFrameUse]++;
      soundSeconds += lastMs === null ? 0 : clamp(timeMs - lastMs, 0, 500) / 1000;
      if (follower.state.keyOffset !== null) keyFoundSeconds ??= soundSeconds;
    }
    lastMs = timeMs;

    while (change + 1 < changes.length && changes[change + 1].atMs - TAP_LATENCY_MS <= timeMs) {
      change++;
      if (!reached) missed++;
      reached = false;
      // A move that isn't Next is the player putting the position right (a repeat, say), as they would while
      // following; without it, following can't go back and the replay measures nothing
      const target = changes[change].index;
      if (target !== nextDifferentChord(sequence, changes[change - 1].index)) {
        follower.seek(target);
        // the player moved it there, so it's not a change following had to find
        reached = true;
      }
    }
    if (!reached && runStart[followed] === runStart[changes[change].index]) {
      reached = true;
      // a move before any audio has no time, so it was landed on at once
      const changedAtMs = changes[change].atMs - TAP_LATENCY_MS;
      landings.push(Number.isFinite(changedAtMs) ? Math.max(0, timeMs - changedAtMs) / 1000 : 0);
    }

    if (timeMs >= nextTraceMs && positions.length < MAX_TRACE_STEPS) {
      positions.push(followed);
      nextTraceMs += TRACE_MS;
    }

    if (labels[f] < 0 || !heard) return;
    counted++;
    if (runStart[followed] === runStart[labels[f]]) right++;
  });
  if (!reached) missed++;
  return {
    accuracy: counted === 0 ? 0 : right / counted,
    droppedSilent: share(uses.Silent, sound),
    droppedNoise: share(uses.Noise, sound),
    droppedNoMatch: share(uses.NoMatch, sound),
    keyFoundSeconds: keyFoundSeconds === null ? null : round3(keyFoundSeconds),
    landingSecondsPercentiles: [0.5, 0.9].map((fraction) => round3(percentile(landings, fraction))),
    missedChanges: share(missed, changes.length - 1),
    positions,
  };
}
