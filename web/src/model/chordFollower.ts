/**
 * Works out which chord of a tab is being played from what's heard (Smart Scroll). Port of the app's `audio/ChordFollower.kt`; keep
 * both in step, constants included. The counts the app keeps only for its usage metrics are left out.
 */
import { distinctChords, type ChordSequence } from './chordSequence';
import { chordTemplate, DEFAULT_CALIBRATION, mod12, simplified, type ChordFollowCalibration } from './chordTemplate';
import { isSilent, type ChromaFrame } from './chroma';

/**
 * What `ChordFollower.process` did with a frame: ignored it as silence or noise, found nothing in the song that matched it
 * (though it may still have weighed the keys), or used it to work out the position.
 */
export type FrameUse = 'Silent' | 'Noise' | 'NoMatch' | 'Used';

/**
 * How the player told `ChordFollower.seek` where they are. Exact: they tapped the chord. Near: they tapped its line, so it's that
 * chord or one beside it. Scrolled: they scrolled it to the reading line, which is only a hint, as they may be reading ahead.
 */
export type SeekPrecision = 'Exact' | 'Near' | 'Scrolled';

/**
 * How sure it is of where the player is. Listening: still working out the key (capo or tuning), or nothing heard yet, though the
 * position moves. Lost: the position is held until what's played matches the followed chords well again.
 */
export type ChordFollowStatus = 'Listening' | 'Following' | 'Lost';

/** Where the player is */
export interface ChordFollowState {
  /** The index in `ChordSequence.events` of the chord being played */
  eventIndex: number;
  /** How likely that position is, from 0 to 1 */
  confidence: number;
  /** How sure it is of the position */
  status: ChordFollowStatus;
  /** Semitones between the chords as shown and as played, or null while still working it out */
  keyOffset: number | null;
  /** Whether, over the last half minute or so of playing, it mostly couldn't tell where the player was */
  struggling: boolean;
}

/** An inclusive range of chords */
type Range = [first: number, last: number];

/** The time constant, in seconds of sound, over which struggling is judged */
const STRUGGLE_WINDOW_SECONDS = 30;
/** It can't be struggling before hearing this many seconds of sound */
const MIN_STRUGGLE_SECONDS = 20;
/** The share of recent sound it couldn't place from which it's struggling */
const STRUGGLE_SHARE = 0.6;
/** Relative chance of moving on by 1, 2 or 3 chords */
const SKIP_WEIGHTS = [0.85, 0.12, 0.03];
/** The chance of jumping back to a section start, as a share of the chance of moving on */
const BACK_JUMP_SHARE = 0.01;
/** How many lines of the tab ahead of the chord being played the position can move to, on a large screen */
const MAX_LINES_AHEAD = 4;
/** The recovery weight of positions behind the chord being played, relative to those ahead */
const BEHIND_RECOVERY_SHARE = 0.1;
/** Spread over the positions it may move to, mostly just ahead, so it can recover from a missed chord */
const RECOVERY = 1e-4;
/** The most the chance of moving on can be in one frame */
const MAX_ADVANCE = 0.6;
/** Seconds per chord before any is learned */
const DEFAULT_SECONDS_PER_CHORD = 2;
/** The shortest chord length learned, in seconds */
const MIN_SECONDS_PER_CHORD = 0.4;
/** The longest chord length learned, in seconds */
const MAX_SECONDS_PER_CHORD = 8;
/** How far each measured chord length moves the average, from 0 to 1 */
const TEMPO_SMOOTHING = 0.3;
/** The most times the shortest chord length a chord is expected to last */
const MAX_MULTIPLE = 4;
/** How many recent chord lengths the shortest one is learned from */
const UNIT_SAMPLES = 8;
/** Chord lengths learned before the shortest one sets how fast it moves through repeated chords */
const MIN_UNIT_SAMPLES = 3;
/** The time between frames that calibrations are fitted for: a hop of 2048 samples at 48 kHz */
const DEFAULT_FRAME_SECONDS = 0.043;
/** The longest time between frames counted, in seconds */
const MAX_FRAME_SECONDS = 0.5;
/** How likely a position a few chords ahead must be to move to it */
const COMMIT_PROBABILITY = 0.5;
/** How likely any other position ahead, or one a few chords behind, must be to move to it */
const JUMP_PROBABILITY = 0.6;
/** How likely a position further behind must be to move back to it */
const BACK_PROBABILITY = 0.8;
/** How long a position a few chords ahead must stay the likeliest before moving to it */
const FORWARD_HOLD_MS = 120;
/** How long a position a few chords behind must stay the likeliest before moving back to it */
const NEAR_BACK_HOLD_MS = 500;
/** How long any other position must stay the likeliest before moving to it */
const JUMP_HOLD_MS = 1000;
/** While lost, how far below the best match (a correlation) a chord may be and still be moved to */
const WELL_MATCHED_GAP = 0.1;
/** How much worse (a correlation) a chord's simpler form counts than the chord as written, so an A and an A6 are still told apart */
const SIMPLER_GAP = 0.02;
/** Seconds of silence after which following carries on from the chord it was on, whatever else seemed likely before */
const PAUSE_SECONDS = 1;
/** The least audio, in seconds, heard before a key offset is chosen */
const MIN_SEARCH_SECONDS = 2.5;
/** After this many seconds of audio the likeliest key offset is chosen, however unsure */
const MAX_SEARCH_SECONDS = 10;
/** How likely a key offset must be to choose it, or to switch to it */
const KEY_PROBABILITY = 0.95;
/** How many chord changes another key offset must follow before switching to it */
const SWITCH_CHANGES = 3;
/** The least seconds of sound another key offset must be likeliest before switching to it */
const MIN_SWITCH_SECONDS = 2;
/** How much better, on average (a correlation), another key offset's best match must be than the followed one's to switch to it */
const MIN_SWITCH_GAIN = 0.05;
/** Seconds of sound after a tap in which a key offset that's likely enough is switched to without chord changes */
const TAP_TRUST_SECONDS = 5;
/** How many seconds of sound a key offset must be likeliest for after a tap before switching to it */
const TAP_SWITCH_SECONDS = 1;
/** The average seconds of playing between key changes (a capo moving), which sets how likely one is each frame */
const KEY_CHANGE_SECONDS = 600;
/** The most a key's best chord falling short of the best in any key counts against it in a frame (a correlation) */
const FILLER_GAP = 0.15;
/** How much less likely, as a log, every other key offset is when calibrating on this tab found one */
const KNOWN_KEY_PRIOR = 3;
/** How many chords either side of a chord tapped near the belief is spread over */
const NEAR_CHORDS = 2;
/** How many chords either side of the chord scrolled to the reading line the belief is spread over */
const SCROLLED_CHORDS = 4;
/** The longest, in seconds of sound, to wait after a tap for the tapped chord while the last one still rings */
const TAP_GRACE_SECONDS = 2;
/** The time constant, in seconds, chroma is averaged over while the chord stays the same */
const SMOOTH_SECONDS = 0.3;
/** A frame correlating less than this with the average is a new chord, so the average starts again */
const CHANGE_CORRELATION = 0.6;
/** After a tap, sound correlating at least this with what was heard at the tap is that chord still ringing */
const RINGING_CORRELATION = 0.75;
/** The time constant `agreement` is smoothed with, in seconds */
const AGREEMENT_SECONDS = 2;
/** Below this `agreement`, the status is lost */
const LOST_AGREEMENT = -0.25;
/** How far each frame moves `fluxMean` and `fluxDeviation`, from 0 to 1 */
const FLUX_SMOOTHING = 0.05;
/** How many `fluxDeviation`s above `fluxMean` the flux must be for an onset */
const ONSET_DEVIATIONS = 2.5;
/** The least flux that can be an onset */
const MIN_ONSET_FLUX = 1e-3;
/** The shortest time between two onsets */
const ONSET_REFRACTORY_MS = 120;
/** How far back onsets are counted for the strumming rate */
const ONSET_RATE_WINDOW_MS = 4000;
/** From this many onsets a second, the player counts as strumming */
const MIN_STRUM_RATE = 1;
/** While strumming, the share of the usual chance of moving on that frames between strums get */
const BETWEEN_STRUMS_SHARE = 0.1;
/** How much a chord with the same notes but the wrong bass counts against it, as a correlation it falls short by */
const BASS_GAP = 0.05;
/** C0, in Hz, from which `pitchClassOf` counts half steps */
const C0_HZ = 16.351597831287414;

/** `value` limited to `min`..`max` */
const clamp = (value: number, min: number, max: number): number => Math.min(max, Math.max(min, value));

/** An array of `n` numbers for each of the twelve key offsets */
const perKey = (n: number): Float64Array[] => Array.from({ length: 12 }, () => new Float64Array(n));

/** The index of the largest value, the first if several are */
function indexOfMax(values: Float64Array): number {
  let best = 0;
  for (let i = 1; i < values.length; i++) if (values[i] > values[best]) best = i;
  return best;
}

/** The pitch class (C = 0) of the note nearest `hz` */
const pitchClassOf = (hz: number): number => mod12(Math.round(12 * Math.log2(hz / C0_HZ)));

/** `values` with its mean removed, at unit length, written to `into`; null if it's flat (silence) */
function centred(values: Float64Array, into: Float64Array): Float64Array | null {
  let mean = 0;
  for (let p = 0; p < 12; p++) mean += values[p];
  mean /= 12;
  let length = 0;
  for (let p = 0; p < 12; p++) {
    into[p] = values[p] - mean;
    length += into[p] * into[p];
  }
  if (length === 0) return null;
  const scale = 1 / Math.sqrt(length);
  for (let p = 0; p < 12; p++) into[p] *= scale;
  return into;
}

/** The dot product of two 12-bin vectors */
function dot(a: Float64Array, b: Float64Array): number {
  let sum = 0;
  for (let p = 0; p < 12; p++) sum += a[p] * b[p];
  return sum;
}

/** What following can be told when it starts */
export interface ChordFollowerOptions {
  /** The tab's capo fret, the likeliest key offset after none */
  capo?: number;
  /** The chord the player starts on */
  startIndex?: number;
  /** How to read the audio: the defaults, or fitted to the player */
  calibration?: ChordFollowCalibration;
  /** The key offset, if it's already known (from calibrating on this tab), so it's followed from the start */
  knownKeyOffset?: number | null;
}

/**
 * A hidden Markov model over the key offset and the position together. How long each chord usually lasts is learned as the player
 * goes, which moves it through repeated chords that sound the same. It never reads the clock, so tests can run it at any speed.
 */
export class ChordFollower {
  /** The chords followed, in order */
  private readonly events: ChordSequence['events'];
  /** How many chords `events` has */
  private readonly n: number;
  /** How many different chord names there are */
  private readonly distinctCount: number;
  /** How to read the audio */
  private readonly calibration: ChordFollowCalibration;
  /** The tab's capo as a key offset, 0..11 */
  private readonly capoOffset: number;
  /**
   * For each event, the index of the first distinct chord with its notes, which it's matched as: D/F# has D's notes, so only the
   * lowest note heard (`bassOf`) tells them apart, and without one moving between them is timing
   */
  private readonly chordOf: Int32Array;
  /** For each event, the pitch class its lowest note should be (C = 0): a slash chord's bass, else its root */
  private readonly bassOf: Int32Array;
  /** For each `chordOf` index, the basses (a bit per pitch class) of the chords with those notes; with several, the bass tells them apart */
  private readonly bassesOf: Int32Array;
  /** templates[offset][distinct chord], centred, so a dot product with a centred frame is `chordMatch` */
  private readonly templates: Float64Array[][];
  /**
   * Like `templates`, but of each chord's simpler forms (A for A6), as players often leave the added notes out or they fade first.
   * Empty for a plain chord; more than one where chords with the same notes have different roots (A6 and F#m7).
   */
  private readonly simplerTemplates: Float64Array[][][];
  /** For each position, the section starts at least two chords before it (places to jump back to), in order */
  private readonly backTargets: number[][];
  /** For each position, where the second chord change after it is (or the last chord) */
  private readonly twoChangesAhead: Int32Array;
  /** For each position, the last chord at most `MAX_LINES_AHEAD` lines below its own */
  private readonly lineCap: Int32Array;

  /** The chord the player last tapped (or a scroll went back to); following never moves before it */
  private floor: number;
  /**
   * The last chord on the player's screen, or null if unknown. The position never moves past it (or past `MAX_LINES_AHEAD`
   * lines) except to the next two chords, since the player plays what they can see.
   */
  lastVisibleEventIndex: number | null = null;

  /** The probability of each key offset and position together, alpha[offset][position]; sums to 1 over both */
  private readonly alpha: Float64Array[];
  /** For each key offset, its probability: alpha's sum over positions */
  private readonly keyProbability = new Float64Array(12);
  /** Working space for `transition` */
  private readonly scratch: Float64Array;
  /** The probability of each position: over all key offsets while none is chosen, else in the chosen one */
  private readonly positionBelief: Float64Array;
  /** For each key offset and distinct chord, how well the latest frame matches it, from -1 to 1 */
  private readonly scores: Float64Array[];
  /** For each key offset and distinct chord, the latest frame's likelihood relative to that offset's best chord */
  private readonly likelihoods: Float64Array[];
  /** For each key offset, its best score in `scores` */
  private readonly bestScores = new Float64Array(12);

  /** The latest chroma, smoothed until the chord changes; all zeros before the first frame */
  private readonly smoothed = new Float64Array(12);
  /** `smoothed`, centred, as matched against `templates` */
  private readonly frameCentred = new Float64Array(12);
  /** Working space for `smooth` */
  private readonly scratchCentred = new Float64Array(12);
  /** The pitch class of the lowest note in the latest frame, C = 0, or -1 if none stood out */
  private heardBass = -1;
  /** `bassFactor`'s factor for this frame, weighed like the chord match */
  private wrongBassFactor = 1;

  /** The key offset found by calibrating on this tab, 0..11, or null */
  private readonly knownOffset: number | null;
  /** The key offset being followed, or null while still working it out */
  private chosenOffset: number | null;
  /** Seconds of sound heard while working out the first key offset */
  private searchSeconds = 0;
  /** A key offset at least `KEY_PROBABILITY` likely other than `chosenOffset`, or null */
  private challenger: number | null = null;
  /** Seconds of sound `challenger` has stayed likeliest for */
  private challengerSeconds = 0;
  /** How much better `challenger` has explained the sound than the followed key, summed over its seconds */
  private challengerGain = 0;
  /** For each key offset, how many chord changes its likeliest position has moved through since it became likelier than `chosenOffset`; -1 while it isn't */
  private readonly changesWhileLikelier = new Int32Array(12).fill(-1);
  /** For each key offset, where its likeliest position was at its last counted change */
  private readonly likelierAt = new Int32Array(12);
  /** Seconds of sound after a tap during which a key that explains the tapped chord is switched to without waiting for chord changes */
  private tapTrustSeconds = 0;
  /** The chords just tapped, which are waited for while the last chord may still ring; null when not waiting */
  private graceChords: Range | null = null;
  /** Seconds of sound left to wait for `graceChords` */
  private graceSeconds = 0;
  /** What was heard when the player tapped (centred chroma), the chord that may still ring; null if nothing yet */
  private graceSound: Float64Array | null = null;

  /** Seconds of silence since sound was last used */
  private pausedSeconds = 0;
  /** Whether an onset was heard in a frame not yet used (dropped as noise, say), so the next used frame counts as one */
  private onsetPending = false;
  /** The position reported */
  private committed: number;
  /** A likelier position than `committed` that hasn't stayed likeliest long enough to move to, or null */
  private candidate: number | null = null;
  /** When `candidate` became the candidate */
  private candidateSinceMs = 0;
  /** When the previous frame was heard, or null before the first */
  private lastTimeMs: number | null = null;

  /** The learned average seconds per chord */
  secondsPerChord = DEFAULT_SECONDS_PER_CHORD;
  /** The shortest chord length learned, in seconds, of which longer ones are mostly whole multiples; null before any */
  unitSeconds: number | null = null;
  /** The last `UNIT_SAMPLES` chord lengths learned, in seconds, oldest first */
  private readonly unitSamples: number[] = [];
  /** How many chord lengths have been learned */
  private tempoSamples = 0;
  /** When `commit` last moved the position, or null since the start or a `seek` */
  private lastCommitMs: number | null = null;
  /** Whether `commit` last moved the position forward to a chord with different notes */
  private lastCommitWasChange = false;
  /** The committed chord's match minus the best match, smoothed over time; never above 0 */
  private agreement = 0;

  /** The spectral flux's smoothed mean, for spotting onsets */
  private fluxMean = 0;
  /** The spectral flux's smoothed mean distance from `fluxMean` */
  private fluxDeviation = 0;
  /** When the last onset was detected, or null before the first */
  private lastOnsetMs: number | null = null;
  /** The times of recent onsets, trimmed to the last `ONSET_RATE_WINDOW_MS` */
  private recentOnsets: number[] = [];

  /** Seconds of sound heard, decaying with `STRUGGLE_WINDOW_SECONDS` */
  private heardSeconds = 0;
  /** Of `heardSeconds`, those it couldn't place: noise, nothing like the song's chords, or not following */
  private unplacedSeconds = 0;
  /** Seconds of sound heard since the start, not decayed */
  private totalHeardSeconds = 0;

  /** The latest position and status; replaced rather than changed */
  state: ChordFollowState;
  /** What the last call to `process` did with its frame, for measuring how well a calibration suits the player */
  lastFrameUse: FrameUse = 'Silent';

  /** Follows `sequence`, which must have chords */
  constructor(sequence: ChordSequence, options: ChordFollowerOptions = {}) {
    const { capo = 0, startIndex = 0, calibration = DEFAULT_CALIBRATION, knownKeyOffset = null } = options;
    const events = sequence.events;
    const n = events.length;
    if (n === 0) throw new Error('Nothing to follow');
    const distinct = distinctChords(sequence);
    this.events = events;
    this.n = n;
    this.distinctCount = distinct.length;
    this.calibration = calibration;
    this.capoOffset = mod12(capo);

    this.chordOf = Int32Array.from(events, (e) => distinct.findIndex((d) => d.pitchClasses === e.pitchClasses));
    this.bassOf = Int32Array.from(events, (e) => e.bass ?? e.root);
    this.bassesOf = new Int32Array(distinct.length);
    for (let i = 0; i < n; i++) this.bassesOf[this.chordOf[i]] |= 1 << this.bassOf[i];

    const offsets = Array.from({ length: 12 }, (_, offset) => offset);
    this.templates = offsets.map((offset) =>
      distinct.map((chord) => centred(chordTemplate(chord, offset, calibration), new Float64Array(12)) ?? new Float64Array(12)),
    );
    const simplerForms = distinct.map((_, d) => {
      const roots = new Set<number>();
      return events.flatMap(({ pitchClasses, root }, i) => {
        if (this.chordOf[i] !== d || roots.has(root)) return [];
        roots.add(root);
        const simpler = simplified(pitchClasses, root);
        return simpler === pitchClasses ? [] : [{ pitchClasses: simpler, root, bass: null }];
      });
    });
    this.simplerTemplates = offsets.map((offset) =>
      simplerForms.map((forms) => forms.flatMap((form) => centred(chordTemplate(form, offset, calibration), new Float64Array(12)) ?? [])),
    );

    const sectionStarts = [...sequence.sectionStarts].sort((a, b) => a - b);
    this.backTargets = events.map((_, i) => sectionStarts.filter((start) => start < i - 1));
    const nextChange = new Int32Array(n).fill(n - 1);
    for (let i = n - 2; i >= 0; i--) nextChange[i] = events[i + 1].name !== events[i].name ? i + 1 : nextChange[i + 1];
    this.twoChangesAhead = nextChange.map((next) => nextChange[next]);
    this.lineCap = new Int32Array(n);
    for (let i = 0, j = 0; i < n; i++) {
      j = Math.max(i, j);
      while (j + 1 < n && events[j + 1].line <= events[i].line + MAX_LINES_AHEAD) j++;
      this.lineCap[i] = j;
    }

    this.alpha = perKey(n);
    this.scratch = new Float64Array(n);
    this.positionBelief = new Float64Array(n);
    this.scores = perKey(distinct.length);
    this.likelihoods = perKey(distinct.length);

    this.knownOffset = knownKeyOffset === null ? null : mod12(knownKeyOffset);
    this.chosenOffset = this.knownOffset;
    this.committed = clamp(startIndex, 0, n - 1);
    this.floor = this.committed;
    this.state = {
      eventIndex: this.committed,
      confidence: 1,
      status: this.chosenOffset === null ? 'Listening' : 'Following',
      keyOffset: this.chosenOffset,
      struggling: false,
    };
    this.seed([this.committed, this.committed]);
  }

  /** How many onsets were heard in about the last `ONSET_RATE_WINDOW_MS`, for tests */
  get recentOnsetCount(): number {
    return this.recentOnsets.length;
  }

  /**
   * Moves the position to `eventIndex`, spread over the chords beside it unless `precision` is exact. After a tap it waits a moment
   * and works out the key again: players tap the chord they're about to play while the last one rings. A scroll says less.
   */
  seek(eventIndex: number, precision: SeekPrecision = 'Exact'): void {
    const center = clamp(eventIndex, 0, this.n - 1);
    this.committed = center;
    const around: Range =
      precision === 'Exact' ? [center, center] : this.around(center, precision === 'Near' ? NEAR_CHORDS : SCROLLED_CHORDS);
    this.floor = around[0];
    this.candidate = null;
    this.lastCommitWasChange = false;
    this.lastCommitMs = null;
    this.agreement = 0;
    this.challenger = null;
    if (precision === 'Scrolled') {
      this.graceChords = null;
    } else {
      this.tapTrustSeconds = TAP_TRUST_SECONDS;
      this.graceChords = around;
      this.graceSeconds = TAP_GRACE_SECONDS;
      this.graceSound = centred(this.smoothed, new Float64Array(12));
    }
    // A correction is nearly always of the position, so how likely each key is stays as it was. Players often tap
    // the chord they're about to play, so the position isn't held there either.
    this.seed(around, true);
    this.state = { ...this.state, eventIndex: center, confidence: 1 };
  }

  /** The chords at most `chords` either side of `center` and at most a line from it */
  private around(center: number, chords: number): Range {
    const { events, n } = this;
    const line = events[center].line;
    let first = center;
    while (first > 0 && center - first < chords && Math.abs(events[first - 1].line - line) <= 1) first--;
    let last = center;
    while (last < n - 1 && last - center < chords && Math.abs(events[last + 1].line - line) <= 1) last++;
    return [first, last];
  }

  /** Takes in the next frame, heard at `timeMs` (from any fixed starting point), and returns the new state. */
  process(frame: ChromaFrame, timeMs: number): ChordFollowState {
    const { calibration } = this;
    const dt = clamp(this.lastTimeMs === null ? DEFAULT_FRAME_SECONDS : (timeMs - this.lastTimeMs) / 1000, 0, MAX_FRAME_SECONDS);
    this.lastTimeMs = timeMs;

    // hold the position through silence and noise
    this.lastFrameUse = 'Silent';
    if (isSilent(frame) || frame.rms < calibration.minRms) {
      this.pausedSeconds += dt;
      return this.state;
    }
    // A strum's attack is broadband, so its frame is often dropped as noise below: look for onsets first
    if (this.detectOnset(frame.flux, timeMs)) this.onsetPending = true;
    this.lastFrameUse = 'Noise';
    const decay = Math.exp(-dt / STRUGGLE_WINDOW_SECONDS);
    this.heardSeconds = this.heardSeconds * decay + dt;
    this.unplacedSeconds *= decay;
    this.totalHeardSeconds += dt;
    if (frame.flatness > calibration.maxFlatness) return this.unplaced(dt);

    if (!this.smooth(frame.chroma, dt)) return this.unplaced(dt);
    const best = this.match();
    // nothing in the song sounds like this in any key: someone talking, or noodling between songs
    if (best < calibration.minMatch) {
      this.lastFrameUse = 'NoMatch';
      return this.unplaced(dt);
    }

    if (this.waitingForTapped(dt)) {
      // the strums of the chord still ringing aren't the tapped chord's
      this.onsetPending = false;
      this.lastFrameUse = 'Used';
      return this.withStruggling();
    }

    // Players stop to work a chord out rather than pause following, and a chord's fading tail sounds like others, so what
    // it suggested would move the position on with the first sounds after the pause
    if (this.pausedSeconds >= PAUSE_SECONDS) {
      this.seed([this.committed, this.committed], true);
      this.candidate = null;
    }
    this.pausedSeconds = 0;

    const onset = this.onsetPending;
    this.onsetPending = false;
    this.tapTrustSeconds -= dt;
    // Successive frames overlap about four times, so their evidence isn't independent; sharpness (which calibration
    // fits) absorbs that, and is per frame of the usual length, so other frame rates weigh the same per second
    const weight = calibration.sharpness * Math.min(1, dt / DEFAULT_FRAME_SECONDS);
    this.weighChords(best, weight);
    this.heardBass = frame.lowestHz > 0 ? pitchClassOf(frame.lowestHz) : -1;
    this.wrongBassFactor = Math.exp(-weight * BASS_GAP);
    const advance = this.advanceProbability(dt, onset, timeMs, this.secondsPerChord);
    const unit = this.tempoSamples >= MIN_UNIT_SAMPLES ? this.unitSeconds : null;
    this.update(advance, unit === null ? advance : this.advanceProbability(dt, onset, timeMs, unit), dt);
    this.chooseOffset(dt);

    const chosen = this.chosenOffset;
    if (this.bestScores[chosen ?? this.likeliestOffset()] < calibration.minMatch) {
      this.lastFrameUse = 'NoMatch';
      if (chosen === null) this.state = { ...this.state, status: 'Listening', keyOffset: null };
      return this.unplaced(dt);
    }
    this.lastFrameUse = 'Used';

    // until a key is chosen the position comes from every key, so it moves from the first chord change
    this.fillPositionBelief(chosen);
    this.updateCommitted(timeMs, chosen, best);
    const status = chosen === null ? 'Listening' : this.updatedStatus(this.scores[chosen], dt);
    const { struggling } = this.state;
    this.state = { eventIndex: this.committed, confidence: this.positionBelief[this.committed], status, keyOffset: chosen, struggling };
    return status === 'Following' ? this.withStruggling() : this.unplaced(dt);
  }

  /**
   * Brings `smoothed` up to date with `chroma` and centres it into `frameCentred`; false if the frame has no pitch to match. Averaging
   * until the chord changes fills in picked notes, which ring one by one, and starting again at a change keeps strummed changes prompt.
   */
  private smooth(chroma: Float64Array, dt: number): boolean {
    const { smoothed, frameCentred } = this;
    if (!centred(chroma, frameCentred)) return false;
    const hasSmoothed = smoothed.some((v) => v !== 0);
    if (!hasSmoothed || dot(frameCentred, centred(smoothed, this.scratchCentred) ?? frameCentred) < CHANGE_CORRELATION) {
      smoothed.set(chroma);
    } else {
      const keep = Math.exp(-dt / SMOOTH_SECONDS);
      for (let p = 0; p < 12; p++) smoothed[p] = keep * smoothed[p] + (1 - keep) * chroma[p];
    }
    return centred(smoothed, frameCentred) !== null;
  }

  /**
   * Whether it's still waiting for the chords just tapped, so this frame (the chord heard at the tap, still ringing) shouldn't move
   * anything; stops waiting once one of them or anything else is heard, or after `TAP_GRACE_SECONDS` of sound
   */
  private waitingForTapped(dt: number): boolean {
    if (!this.graceChords) return false;
    const key = this.chosenOffset ?? this.likeliestOffset();
    const ringing = this.graceSound !== null && dot(this.frameCentred, this.graceSound) >= RINGING_CORRELATION;
    let heardTapped = false;
    for (let i = this.graceChords[0]; i <= this.graceChords[1]; i++) {
      if (this.scores[key][this.chordOf[i]] >= this.bestScores[key] - WELL_MATCHED_GAP) heardTapped = true;
    }
    if (ringing && !heardTapped) {
      this.graceSeconds -= dt;
      if (this.graceSeconds > 0) return true;
    }
    this.graceChords = null;
    return false;
  }

  /** Fills `scores` and `bestScores` from `frameCentred`; returns the best score over every key offset */
  private match(): number {
    let best = -Infinity;
    for (let offset = 0; offset < 12; offset++) {
      let offsetBest = -Infinity;
      for (let d = 0; d < this.distinctCount; d++) {
        let score = dot(this.frameCentred, this.templates[offset][d]);
        for (const simpler of this.simplerTemplates[offset][d]) score = Math.max(score, dot(this.frameCentred, simpler) - SIMPLER_GAP);
        this.scores[offset][d] = score;
        if (score > offsetBest) offsetBest = score;
      }
      this.bestScores[offset] = offsetBest;
      if (offsetBest > best) best = offsetBest;
    }
    return best;
  }

  /**
   * Fills `likelihoods`. A key's best chord falling short of the best in any key costs it at most `FILLER_GAP`, or a riff the tab
   * doesn't have would count as strong evidence for whichever key happens to have that chord, and switch to it.
   */
  private weighChords(best: number, weight: number): void {
    for (let offset = 0; offset < 12; offset++) {
      const offsetBest = this.bestScores[offset];
      const keyFactor = Math.exp(weight * Math.max(offsetBest - best, -FILLER_GAP));
      for (let d = 0; d < this.distinctCount; d++) {
        this.likelihoods[offset][d] = keyFactor * Math.exp(weight * (this.scores[offset][d] - offsetBest));
      }
    }
  }

  /**
   * One step of the model: each key's position moves on (by `advance`, or `advanceRepeat` to a chord that sounds the same), then the
   * frame weighs every key and position. A key the frame sounds like nothing in learns nothing about the position; only its probability falls.
   */
  private update(advance: number, advanceRepeat: number, dt: number): void {
    const { alpha, n, bestScores, calibration, keyProbability, chordOf } = this;
    const reach = this.reach();
    for (let offset = 0; offset < 12; offset++) {
      if (bestScores[offset] >= calibration.minMatch) this.transition(alpha[offset], advance, advanceRepeat, reach);
    }

    // A capo moved: the key changes, the place in the song doesn't. The followed key takes no positions from the
    // others, or one that explains the audio far better would drag the followed position to its own chords.
    const change = 1 - Math.exp(-dt / KEY_CHANGE_SECONDS);
    const chosen = this.chosenOffset;
    const receivers = chosen === null ? 12 : 11;
    for (let i = 0; i < n; i++) {
      let total = 0;
      for (let offset = 0; offset < 12; offset++) total += alpha[offset][i];
      if (total === 0) continue;
      for (let offset = 0; offset < 12; offset++) {
        const received = offset === chosen ? 0 : (change * total) / receivers;
        alpha[offset][i] = (1 - change) * alpha[offset][i] + received;
      }
    }

    let sum = 0;
    for (let offset = 0; offset < 12; offset++) {
      const belief = alpha[offset];
      const likelihoods = this.likelihoods[offset];
      const matches = bestScores[offset] >= calibration.minMatch;
      const keyFactor = matches ? 1 : likelihoods[indexOfMax(likelihoods)];
      for (let i = 0; i < n; i++) {
        belief[i] *= matches ? likelihoods[chordOf[i]] * this.bassFactor(offset, i) : keyFactor;
        sum += belief[i];
      }
    }
    if (!(sum > 0)) {
      this.seed([this.committed, this.committed]);
      return;
    }
    for (let offset = 0; offset < 12; offset++) {
      const belief = alpha[offset];
      let offsetSum = 0;
      for (let i = 0; i < n; i++) {
        belief[i] /= sum;
        offsetSum += belief[i];
      }
      keyProbability[offset] = offsetSum;
    }
  }

  /**
   * Moves `belief` (one key's positions) on by `advance` (`advanceRepeat` where the next chord sounds the same), within `floor`..`reach`,
   * keeping its total. A little goes back to section starts and nearby, to recover from a missed chord.
   */
  private transition(belief: Float64Array, advance: number, advanceRepeat: number, reach: number): void {
    const { n, scratch, floor, chordOf } = this;
    let mass = 0;
    for (let i = 0; i < n; i++) mass += belief[i];
    if (mass === 0) return;
    scratch.fill(0);
    for (let i = floor; i <= reach; i++) {
      const here = belief[i];
      if (here < 1e-300) continue;
      const forward = Math.min(n - 1 - i, SKIP_WEIGHTS.length);
      const back = this.backTargets[i];
      let firstBack = 0;
      while (firstBack < back.length && back[firstBack] < floor) firstBack++;
      const backCount = back.length - firstBack;
      // The last chord is left as fast as the others until the player is on it, or a song starting and ending on one chord would drift to the end.
      // Only timing moves through chords that sound the same, and those last a bar each though others are held for two.
      const rate = forward > 0 && chordOf[i + 1] === chordOf[i] ? advanceRepeat : advance;
      const moveAway = forward > 0 || i !== this.committed ? rate : 0;
      const jumpBack = backCount > 0 ? rate * BACK_JUMP_SHARE : 0;
      scratch[i] += here * (1 - moveAway - jumpBack);
      let total = 0;
      for (let s = 0; s < forward; s++) total += SKIP_WEIGHTS[s];
      for (let s = 0; s < forward; s++) scratch[i + 1 + s] += (here * moveAway * SKIP_WEIGHTS[s]) / total;
      for (let b = firstBack; b < back.length; b++) scratch[back[b]] += (here * jumpBack) / backCount;
    }

    // Recovery only reaches positions near the player, mostly just ahead: spread over the whole song,
    // it let a matching verse far ahead win, and the screen jumped off the page.
    let recoveryTotal = 0;
    let kept = 0;
    for (let i = floor; i <= reach; i++) {
      recoveryTotal += this.recoveryWeight(i);
      kept += scratch[i];
    }
    // what moved outside floor..reach is dropped, so scale back up to keep this key's probability
    const recovery = kept > 0 ? RECOVERY : 1;
    for (let i = 0; i < n; i++) {
      belief[i] =
        i < floor || i > reach
          ? 0
          : mass * ((1 - recovery) * (kept > 0 ? scratch[i] / kept : 0) + (recovery * this.recoveryWeight(i)) / recoveryTotal);
    }
  }

  /**
   * How much the lowest note heard counts against chord `i` in key `offset`: `wrongBassFactor` when it's the bass of another chord
   * with the same notes (the D of a D, heard on a D/F#), else 1
   */
  private bassFactor(offset: number, i: number): number {
    if (this.heardBass < 0) return 1;
    const bass = mod12(this.heardBass - offset);
    return bass !== this.bassOf[i] && (this.bassesOf[this.chordOf[i]] & (1 << bass)) !== 0 ? this.wrongBassFactor : 1;
  }

  /** Fills `positionBelief` from the `chosen` key's positions, or from every key's while none is chosen */
  private fillPositionBelief(chosen: number | null): void {
    const { alpha, positionBelief, n } = this;
    if (chosen !== null) {
      const mass = this.keyProbability[chosen];
      for (let i = 0; i < n; i++) positionBelief[i] = mass > 0 ? alpha[chosen][i] / mass : 0;
      return;
    }
    positionBelief.fill(0);
    for (const belief of alpha) for (let i = 0; i < n; i++) positionBelief[i] += belief[i];
  }

  /** The key offset that best explains the audio so far */
  private likeliestOffset(): number {
    return indexOfMax(this.keyProbability);
  }

  /** Counts `dt` seconds of sound it couldn't place, and returns the state */
  private unplaced(dt: number): ChordFollowState {
    this.unplacedSeconds += dt;
    return this.withStruggling();
  }

  /** The state, with `struggling` brought up to date */
  private withStruggling(): ChordFollowState {
    const struggling = this.totalHeardSeconds >= MIN_STRUGGLE_SECONDS && this.unplacedSeconds >= this.heardSeconds * STRUGGLE_SHARE;
    if (struggling !== this.state.struggling) this.state = { ...this.state, struggling };
    return this.state;
  }

  /** The last chord the position may move to now: the next two chords, else the screen within `MAX_LINES_AHEAD` lines */
  private reach(): number {
    const shown = Math.min(this.lastVisibleEventIndex ?? Infinity, this.lineCap[this.committed]);
    return Math.max(this.twoChangesAhead[this.committed], shown, this.committed);
  }

  /** How much of the recovery chance position `i` gets, relative to the others: most just ahead of `committed` */
  private recoveryWeight(i: number): number {
    return i >= this.committed ? 1 / (1 + i - this.committed) : BEHIND_RECOVERY_SHARE / (1 + this.committed - i);
  }

  /**
   * The chance of moving on in this frame, for chords lasting `seconds` on average. When the player is strumming, chords change on
   * strums, so the chance is concentrated on onset frames; the average rate still matches.
   */
  private advanceProbability(dt: number, onset: boolean, timeMs: number, seconds: number): number {
    while (this.recentOnsets.length > 0 && timeMs - this.recentOnsets[0] > ONSET_RATE_WINDOW_MS) this.recentOnsets.shift();
    const onsetsPerSecond = (this.recentOnsets.length * 1000) / ONSET_RATE_WINDOW_MS;
    let probability = 1 - Math.exp(-dt / seconds);
    if (onsetsPerSecond >= MIN_STRUM_RATE) {
      // frames between strums take their share of the rate from the strums, so the two add up to `seconds`
      probability = onset ? 1 - Math.exp(-(1 - BETWEEN_STRUMS_SHARE) / (seconds * onsetsPerSecond)) : probability * BETWEEN_STRUMS_SHARE;
    }
    return Math.min(probability, MAX_ADVANCE);
  }

  /**
   * Learns `unitSeconds` from a chord's length `sample`: of the last few, each is divided by the whole number of times (up to
   * `MAX_MULTIPLE`) it holds the shortest, and the median taken, so jitter in one doesn't throw it off
   */
  private learnUnit(sample: number): void {
    this.unitSamples.push(sample);
    if (this.unitSamples.length > UNIT_SAMPLES) this.unitSamples.shift();
    const shortest = Math.min(...this.unitSamples);
    const units = this.unitSamples.map((s) => s / clamp(Math.round(s / shortest), 1, MAX_MULTIPLE)).sort((a, b) => a - b);
    this.unitSeconds = units[Math.floor(units.length / 2)];
  }

  /** Whether this frame's `flux` is an onset, well above its recent level; also updates that level */
  private detectOnset(flux: number, timeMs: number): boolean {
    const onset =
      flux > this.fluxMean + ONSET_DEVIATIONS * this.fluxDeviation &&
      flux > MIN_ONSET_FLUX &&
      (this.lastOnsetMs === null || timeMs - this.lastOnsetMs >= ONSET_REFRACTORY_MS);
    this.fluxDeviation += FLUX_SMOOTHING * (Math.abs(flux - this.fluxMean) - this.fluxDeviation);
    this.fluxMean += FLUX_SMOOTHING * (flux - this.fluxMean);
    if (onset) {
      this.lastOnsetMs = timeMs;
      this.recentOnsets.push(timeMs);
    }
    return onset;
  }

  /**
   * Chooses the first key offset once it's `KEY_PROBABILITY` likely (or the likeliest after `MAX_SEARCH_SECONDS`). Switching also needs
   * `SWITCH_CHANGES` chord changes in the new key, as a held chord or riff fits several keys, except soon after a tap.
   */
  private chooseOffset(dt: number): void {
    const { keyProbability, changesWhileLikelier, likelierAt, events, bestScores } = this;
    const chosen = this.chosenOffset;
    const likeliest = this.likeliestOffset();
    if (chosen === null) {
      this.searchSeconds += dt;
      if (this.searchSeconds < MIN_SEARCH_SECONDS) return;
      if (keyProbability[likeliest] >= KEY_PROBABILITY || this.searchSeconds >= MAX_SEARCH_SECONDS) this.choose(likeliest);
      return;
    }
    for (let offset = 0; offset < 12; offset++) {
      if (offset === chosen || keyProbability[offset] <= keyProbability[chosen]) {
        changesWhileLikelier[offset] = -1;
        continue;
      }
      const at = indexOfMax(this.alpha[offset]);
      if (changesWhileLikelier[offset] >= 0 && (at <= likelierAt[offset] || events[at].name === events[likelierAt[offset]].name)) continue;
      changesWhileLikelier[offset]++;
      likelierAt[offset] = at;
    }
    if (likeliest === chosen || keyProbability[likeliest] < KEY_PROBABILITY) {
      this.challenger = null;
      return;
    }
    if (likeliest !== this.challenger) {
      this.challenger = likeliest;
      this.challengerSeconds = 0;
      this.challengerGain = 0;
    }
    this.challengerSeconds += dt;
    this.challengerGain += dt * (bestScores[likeliest] - bestScores[chosen]);
    const afterTap = this.tapTrustSeconds > 0 && this.challengerSeconds >= TAP_SWITCH_SECONDS;
    const provedItself = changesWhileLikelier[likeliest] >= SWITCH_CHANGES && this.challengerSeconds >= MIN_SWITCH_SECONDS;
    if (!afterTap && !provedItself) return;
    // A capo moved makes the followed key's chords all sound off, so the new key matches clearly better. Keys that
    // share chords (C and G) match about as well, and switching between them was always wrong in real use.
    if (this.challengerGain / this.challengerSeconds >= MIN_SWITCH_GAIN) this.choose(likeliest);
  }

  /** Follows key `offset` from now on */
  private choose(offset: number): void {
    this.chosenOffset = offset;
    this.challenger = null;
    this.changesWhileLikelier.fill(-1);
    this.candidate = null;
    this.agreement = 0;
    this.state = { ...this.state, status: 'Following', keyOffset: offset };
  }

  /**
   * The log prior of a key offset: highest for the one calibrating found, then none, then the capo's, then the rest.
   * Most players play the chords as written, without the capo the tab asks for.
   */
  private logPrior(offset: number): number {
    const prior = offset === 0 ? 0 : offset === this.capoOffset ? -1 : -3;
    return this.knownOffset === null || offset === this.knownOffset ? prior : prior - KNOWN_KEY_PRIOR;
  }

  /**
   * Moves the position to the likeliest one once it has been likely enough for long enough. While lost, or another key is likelier than
   * `chosen`, only to a chord `chosen` matches about as well as `best`, or a bad belief would take the player's place with it.
   */
  private updateCommitted(timeMs: number, chosen: number | null, best: number): void {
    const { committed, chordOf, positionBelief } = this;
    const likeliest = indexOfMax(positionBelief);
    const previousCandidate = this.candidate;
    this.candidate = null;
    if (likeliest === committed) return;
    const scores = chosen === null ? null : this.scores[chosen];
    const doubtful = this.state.status === 'Lost' || this.challenger !== null;
    if (scores && doubtful && scores[chordOf[likeliest]] < best - WELL_MATCHED_GAP) return;

    const nearForward = likeliest > committed && likeliest - committed <= SKIP_WEIGHTS.length + 1;
    // a move on may have skipped chords the player hadn't played yet, so undoing one is easier
    const nearBack = likeliest < committed && committed - likeliest <= SKIP_WEIGHTS.length;
    // going further back is rare (a repeat), and a wrong move back loses the player's place
    const farBack = likeliest < committed && !nearBack;
    if (positionBelief[likeliest] < (nearForward ? COMMIT_PROBABILITY : farBack ? BACK_PROBABILITY : JUMP_PROBABILITY)) return;
    // the player hasn't moved on while what's heard still sounds more like their chord than the next one, however
    // long the tempo says it has been: moving on anyway jumped ahead on a held chord
    if (
      scores &&
      likeliest > committed &&
      chordOf[likeliest] !== chordOf[committed] &&
      scores[chordOf[likeliest]] < scores[chordOf[committed]]
    ) {
      return;
    }
    this.candidate = likeliest;
    if (likeliest !== previousCandidate) this.candidateSinceMs = timeMs;
    const hold = nearForward ? FORWARD_HOLD_MS : nearBack ? NEAR_BACK_HOLD_MS : JUMP_HOLD_MS;
    if (timeMs - this.candidateSinceMs >= hold) this.commit(likeliest, timeMs);
  }

  /** Moves the position to `index`, learning `secondsPerChord` from clear chord changes */
  private commit(index: number, timeMs: number): void {
    const steps = index - this.committed;
    const isChange = steps > 0 && this.chordOf[index] !== this.chordOf[this.committed];
    // learn the tempo from clear chord changes only; moving on through a repeated chord is a
    // guess based on the tempo, so learning from it would feed the guess back into itself
    if (isChange && this.lastCommitWasChange && this.lastCommitMs !== null && steps <= SKIP_WEIGHTS.length + 1) {
      const sample = (timeMs - this.lastCommitMs) / 1000 / steps;
      if (sample >= MIN_SECONDS_PER_CHORD && sample <= MAX_SECONDS_PER_CHORD) {
        this.tempoSamples++;
        this.learnUnit(sample);
        // between two values in range, so it stays in range
        this.secondsPerChord += TEMPO_SMOOTHING * (sample - this.secondsPerChord);
      }
    }
    this.lastCommitWasChange = isChange;
    this.lastCommitMs = timeMs;
    this.committed = index;
    this.candidate = null;
  }

  /** The status, from how well the chord it's on has matched lately compared with the best in its key */
  private updatedStatus(chordScores: Float64Array, dt: number): ChordFollowStatus {
    const difference = chordScores[this.chordOf[this.committed]] - chordScores[indexOfMax(chordScores)];
    this.agreement += (1 - Math.exp(-dt / AGREEMENT_SECONDS)) * (difference - this.agreement);
    return this.agreement < LOST_AGREEMENT ? 'Lost' : 'Following';
  }

  /**
   * Puts nearly all of the probability on `around` (most on `committed`, less the further from it), with each key offset as likely
   * as its prior, or as it was if `keepKeys`
   */
  private seed([first, last]: Range, keepKeys = false): void {
    const center = this.committed;
    let priorTotal = 0;
    for (let offset = 0; offset < 12; offset++) priorTotal += Math.exp(this.logPrior(offset));
    let spread = 0;
    for (let i = first; i <= last; i++) spread += 1 / (1 + Math.abs(i - center));
    for (let offset = 0; offset < 12; offset++) {
      const key = keepKeys ? this.keyProbability[offset] : Math.exp(this.logPrior(offset)) / priorTotal;
      const belief = this.alpha[offset].fill((key * RECOVERY) / this.n);
      for (let i = first; i <= last; i++) belief[i] += (key * (1 - RECOVERY)) / (1 + Math.abs(i - center)) / spread;
      this.keyProbability[offset] = key;
    }
  }
}
