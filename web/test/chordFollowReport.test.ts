// Port of the app's `ChordFollowSessionRecorderTest.kt`, without its tests of the usage metrics.
import { expect, it } from 'vitest';
import { ChordFollower, type ChordFollowState, type FrameUse } from '../src/model/chordFollower';
import { ChordFollowSessionRecorder, MAX_CORRECTIONS, MAX_TRACE_STEPS } from '../src/model/chordFollowReport';
import { DEFAULT_CALIBRATION, DEFAULTS_VERSION } from '../src/model/chordTemplate';
import { OCTAVE_BANDS, type ChromaFrame } from '../src/model/chroma';
import { sequenceOf } from './syntheticGuitar';

/** Milliseconds between frames */
const FRAME_MS = 50;
/** Eight chords, four of them different */
const SONG = sequenceOf('[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}');

/** A frame of a chord at a normal level, with its lowest and highest notes at these frequencies */
const sound = (lowestHz = 110, highestHz = 660): ChromaFrame => ({
  chroma: Float64Array.from({ length: 12 }, (_, p) => (p === 0 ? 1 : 0)),
  rms: 0.05,
  flux: 0,
  flatness: 0.1,
  lowestHz,
  highestHz,
  octaveEnergy: Float64Array.from({ length: OCTAVE_BANDS }, (_, b) => (b === 2 ? 1 : 0)),
});
/** A frame with no notes at the level `rms` */
const noNotes = (rms: number): ChromaFrame => ({ ...sound(0, 0), chroma: new Float64Array(12), rms, flatness: 1 });
const silence = noNotes(0);
/** Quieter than the default calibration's quietest sound but loud enough to be playing */
const quiet = noNotes(0.001);

/** A recorder, and what it's told */
class Session {
  readonly recorder: ChordFollowSessionRecorder;
  private timeMs = 0;

  constructor(calibration = DEFAULT_CALIBRATION, knownKey = false) {
    this.recorder = new ChordFollowSessionRecorder(SONG, 2, calibration, knownKey);
  }

  /** Hears `seconds` of `frame`, following being at `state` */
  play(seconds: number, state: ChordFollowState, use: FrameUse = 'Used', frame = sound()): this {
    for (let i = 0; i < (seconds * 1000) / FRAME_MS; i++) {
      this.recorder.add(frame, this.timeMs, state, use);
      this.timeMs += FRAME_MS;
    }
    return this;
  }

  report = (sampleRate = 48_000, instrument = 'guitar', calibrationOffered = false) =>
    this.recorder.report(sampleRate, { instrument, calibrationOffered, calibrationStarted: false });
}

/** Following at `eventIndex` */
const following = (eventIndex: number, rest: Partial<ChordFollowState> = {}): ChordFollowState => ({
  eventIndex,
  confidence: 0.9,
  status: 'Following',
  keyOffset: 2,
  struggling: false,
  ...rest,
});
/** Still searching for the key */
const listening = (eventIndex: number) => following(eventIndex, { status: 'Listening', keyOffset: null });

it('sends nothing for under half a minute of sound', () => {
  expect(new Session().play(20, following(0)).play(60, following(0), 'Silent', silence).report()).toBeNull();
});

it('reports what frames were dropped and why', () => {
  const session = new Session().play(20, following(0)).play(10, following(0), 'Noise').play(5, following(0), 'NoMatch');
  // true silence isn't sound, so it's in no share
  const report = session.play(5, following(0), 'Silent', quiet).play(30, following(0), 'Silent', silence).report()!;
  expect(report.droppedNoise).toBeCloseTo(0.25, 2);
  expect(report.droppedNoMatch).toBeCloseTo(0.125, 2);
  expect(report.droppedSilent).toBeCloseTo(0.125, 2);
  expect(report.soundSeconds).toBeCloseTo(40, 0);
  expect(report.durationSeconds).toBeCloseTo(70, 0);
});

it('reports how long finding the key took and the time in each status', () => {
  const session = new Session().play(8, listening(0)).play(20, following(1)).play(5, following(1, { status: 'Lost' }));
  const report = session.play(10, following(2, { struggling: true })).report()!;
  expect(report.keyFoundSeconds).toBeCloseTo(8, 0);
  expect(report).toMatchObject({ keyOffset: 2, keyFromCalibration: false, struggled: true, chordChanges: 2 });
  expect(report.listeningSeconds).toBeCloseTo(8, 0);
  expect(report.followingSeconds).toBeCloseTo(30, 0);
  expect(report.lostSeconds).toBeCloseTo(5, 0);
  expect(report.strugglingSeconds).toBeCloseTo(10, 0);
});

it('reports null if it never finds the key', () => {
  expect(new Session().play(40, listening(0)).report()).toMatchObject({ keyFoundSeconds: null, keyOffset: null, struggled: false });
});

it('records corrections with where following was', () => {
  const session = new Session().play(12, following(3));
  session.recorder.correction(5);
  const { corrections } = session.play(30, following(5)).report()!;
  expect(corrections).toMatchObject([{ from: 3, to: 5 }]);
  expect(corrections[0].atSeconds).toBeCloseTo(12, 0);
});

it('ignores corrections at the start and caps them', () => {
  const session = new Session();
  session.recorder.correction(1);
  session.play(1, following(0)).recorder.correction(1);
  session.play(5, following(0));
  for (let i = 0; i < MAX_CORRECTIONS + 10; i++) session.recorder.correction(i % 8);
  const { corrections } = session.play(40, following(0)).report()!;
  expect(corrections).toHaveLength(MAX_CORRECTIONS);
  expect(corrections[0].to).toBe(0);
});

it('traces the position every half second, up to the cap', () => {
  const { positions } = new Session().play(10, following(1)).play(1000, following(2)).report()!;
  expect(positions).toHaveLength(MAX_TRACE_STEPS);
  expect(positions.slice(0, 20)).toEqual(Array(20).fill(1));
  expect(positions.at(-1)).toBe(2);
});

it('reports the pitch range of the first ten minutes', () => {
  const session = new Session().play(600, following(0), 'Used', sound(80, 400));
  // after the trace is full a ukulele's range wouldn't change the report
  const { pitchRange } = session.play(600, following(0), 'Used', sound(260, 1000)).report()!;
  expect(pitchRange).toEqual({ octaveEnergy: [0, 0, 1, 0, 0, 0, 0], lowestHzPercentiles: [80, 80, 80], highestHzPercentiles: [400, 400, 400] });
});

it('reports the setup and calibration', () => {
  const fitted = { ...DEFAULT_CALIBRATION, maxFlatness: 0.6 };
  expect(new Session(fitted, true).play(40, following(0)).report(44_100, 'ukulele', true)).toMatchObject({
    defaultsVersion: DEFAULTS_VERSION,
    calibration: fitted,
    calibrated: true,
    keyFromCalibration: true,
    keyFoundSeconds: 0,
    capo: 2,
    sampleRate: 44_100,
    instrument: 'ukulele',
    tabChords: 8,
    distinctChords: 4,
    calibrationOffered: true,
    calibrationStarted: false,
  });
});

it('records a real follower with the defaults', () => {
  const { recorder, report } = new Session({ ...DEFAULT_CALIBRATION });
  const follower = new ChordFollower(SONG);
  for (let timeMs = 0; timeMs < 40_000; timeMs += FRAME_MS) {
    const frame = sound();
    follower.process(frame, timeMs);
    recorder.add(frame, timeMs, follower.state, follower.lastFrameUse);
  }
  const { calibrated, soundSeconds, durationSeconds, listeningSeconds, followingSeconds, lostSeconds } = report()!;
  expect(calibrated).toBe(false);
  expect(soundSeconds).toBeCloseTo(40, 0);
  expect(listeningSeconds + followingSeconds + lostSeconds).toBeCloseTo(durationSeconds, 2);
});
