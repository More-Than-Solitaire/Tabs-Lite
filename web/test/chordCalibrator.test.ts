// Port of the app's `ChordFollowCalibratorTest.kt`.
import { beforeEach, expect, it } from 'vitest';
import { ChordCalibrationRecording, fitCalibration } from '../src/model/chordCalibrator';
import type { ChordSequence } from '../src/model/chordSequence';
import { DEFAULT_CALIBRATION, DEFAULTS_VERSION } from '../src/model/chordTemplate';
import { OCTAVE_BANDS, type ChromaFrame } from '../src/model/chroma';
import { seededRandom, sequenceOf, unitLength, type Random } from './syntheticGuitar';

/** Milliseconds between frames */
const FRAME_MS = 43;
/** Eight chords, played in order while calibrating */
const SONG = sequenceOf('[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}');

/** The noise in the frames, the same every run */
let random: Random;
beforeEach(() => void (random = seededRandom(11)));

/** What a player's phone hears, and what they play */
interface Setup {
  flatness?: number;
  /** How loud the fifth above each note is */
  fifth?: number;
  /** Semitones of capo */
  offset?: number;
  song?: ChordSequence;
  /** How many of the song's chords they play */
  chords?: number;
}

/** What a phone hears for the chord at `index`: each note, some of the fifth above it and a little noise */
function heard(index: number, { flatness = 0.05, fifth = 0.25, offset = 0, song = SONG }: Setup = {}): ChromaFrame {
  const chroma = Float64Array.from({ length: 12 }, () => random(0, 0.2));
  for (let p = 0; p < 12; p++) {
    if (!(song.events[index].pitchClasses & (1 << p))) continue;
    chroma[(p + offset) % 12] += 1;
    chroma[(p + offset + 7) % 12] += fifth;
  }
  return { chroma: unitLength(chroma), rms: 0.05, flux: 0, flatness, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS) };
}

/** Records the player playing each chord for `seconds`, tapping Next about 200 ms after each change */
function record(seconds: number, setup: Setup = {}): ChordCalibrationRecording {
  const { song = SONG, chords = song.events.length } = setup;
  const recording = new ChordCalibrationRecording(song, 0);
  let timeMs = 0;
  for (let index = 0; index < chords; index++) {
    for (let f = 0; f < Math.trunc((seconds * 1000) / FRAME_MS); f++) {
      if (index > 0 && f === 4) recording.next();
      recording.add(heard(index, setup), timeMs);
      timeMs += FRAME_MS;
    }
  }
  return recording;
}

const fit = (recording: ChordCalibrationRecording, capo = 0) => fitCalibration(recording, capo, DEFAULT_CALIBRATION);

it('loosens the noise limit for a phone that hears notes as noisy', () => {
  const recording = record(3, { flatness: 0.55 });
  expect(recording.canFinish).toBe(true);
  expect(recording.chordChanges).toBe(7);
  const { calibration, improved, report } = fit(recording)!;
  const { accuracyBefore, defaultReplay, fittedReplay } = report;
  expect(calibration.maxFlatness).toBeGreaterThan(0.55);
  expect(accuracyBefore).toBeLessThan(0.2);
  expect(improved).toBe(true);
  // the defaults threw nearly every frame away as noise, so never found the key or reached a chord change
  expect(defaultReplay.droppedNoise).toBeGreaterThan(0.9);
  expect(defaultReplay.keyFoundSeconds).toBeNull();
  expect(defaultReplay.missedChanges).toBeGreaterThan(0.9);
  // the fit used them, found the key quickly and landed on most changes within a second or so
  expect(fittedReplay.accuracy).toBeGreaterThan(0.7);
  expect(fittedReplay.droppedNoise).toBeLessThan(0.1);
  expect(fittedReplay.keyFoundSeconds).toBeLessThan(10);
  expect(fittedReplay.missedChanges).toBeLessThan(0.3);
  expect(fittedReplay.landingSecondsPercentiles[0]).toBeLessThan(1.5);
});

it('keeps the defaults where they already work', () => {
  const { calibration, improved, report } = fit(record(3))!;
  expect(calibration.maxFlatness).toBe(DEFAULT_CALIBRATION.maxFlatness);
  expect(report.fittedReplay.accuracy).toBeGreaterThanOrEqual(report.defaultReplay.accuracy);
  // following was already good, so a fit can't be clearly better
  expect(improved).toBe(false);
});

it('replays a player moving back for a repeat', () => {
  const recording = record(3);
  // the player goes back to the fifth chord and plays to the end again
  let timeMs = recording.lastTimeMs! + FRAME_MS;
  recording.setPosition(4);
  for (let index = 4; index < 8; index++) {
    for (let f = 0; f < 69; f++) {
      if (index > 4 && f === 5) recording.next();
      recording.add(heard(index), timeMs);
      timeMs += FRAME_MS;
    }
  }
  const { defaultReplay, fittedReplay } = fit(recording)!.report;
  expect(defaultReplay.accuracy).toBeGreaterThan(0.7);
  expect(fittedReplay.missedChanges).toBeLessThan(0.3);
});

it('finds the capo, also with a chord written two ways', () => {
  expect(fit(record(3, { offset: 3 }), 3)!.keyOffset).toBe(3);
  // C#m and Dbm are the same chord
  const song = sequenceOf('{ch:C#m} {ch:E} {ch:Dbm} {ch:E} {ch:C#m} {ch:E} {ch:Dbm} {ch:E}');
  expect(fit(record(3, { offset: 3, song }), 3)!.keyOffset).toBe(3);
});

it('expects no capo where the capo fits as well', () => {
  // three frets up, a diminished seventh has the same four notes, so both keys tell these chords apart as well
  const song = sequenceOf('{ch:Cdim7} {ch:C#dim7} {ch:Ddim7} {ch:Cdim7} {ch:C#dim7} {ch:Ddim7}');
  const recording = new ChordCalibrationRecording(song, 0);
  song.events.forEach(({ pitchClasses }, index) => {
    if (index > 0) recording.next();
    for (let f = 0; f < 70; f++) {
      const chroma = Float64Array.from({ length: 12 }, (_, p) => (pitchClasses & (1 << p) ? 0.5 : 0));
      recording.add({ chroma, rms: 0.05, flux: 0, flatness: 0.05, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS) }, (index * 70 + f) * FRAME_MS);
    }
  });
  // most players play the chords as written, without the capo the tab asks for
  expect(fit(recording, 3)!.keyOffset).toBe(0);
});

it('weighs overtones as this instrument sounds them', () => {
  expect(fit(record(3, { fifth: 0.6 }))!.calibration.fifthAboveWeight).toBeGreaterThanOrEqual(0.4);
});

it.each(['{ch:C#m} {ch:Dbm}', '{ch:D} {ch:D/F#}'])('cannot fit to one chord written two ways (%s)', (tab) => {
  expect(fit(record(3, { song: sequenceOf(`${tab} ${tab} ${tab} ${tab}`) }))).toBeNull();
});

it('cannot fit to silence', () => {
  const recording = new ChordCalibrationRecording(SONG, 0);
  for (let i = 0; i < 1000; i++) recording.add({ chroma: new Float64Array(12), rms: 0, flux: 0, flatness: 1, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS) }, i * FRAME_MS);
  for (let i = 0; i < 7; i++) recording.next();
  expect(fit(recording)).toBeNull();
});

it('needs enough chord changes', () => {
  const recording = record(8, { chords: 4 });
  expect(recording.chordChanges).toBe(3);
  expect(recording.canFinish).toBe(false);
});

it('replaces the start with a move before any audio', () => {
  const recording = new ChordCalibrationRecording(SONG, 0);
  recording.setPosition(4);
  expect(recording.eventIndex).toBe(4);
  recording.next();
  expect(recording.eventIndex).toBe(5);
  expect(recording.chordChanges).toBe(1);
});

it("keeps the first chord's frames after a move before any audio", () => {
  const moved = new ChordCalibrationRecording(SONG, 0);
  moved.setPosition(1);
  const results = [moved, new ChordCalibrationRecording(SONG, 1)].map((recording) => {
    random = seededRandom(11);
    let timeMs = 0;
    for (let index = 1; index < 8; index++) {
      if (index > 1) recording.next();
      for (let f = 0; f < 70; f++) recording.add(heard(index), (timeMs += FRAME_MS));
    }
    return fit(recording)!.calibration;
  });
  expect(results[0]).toEqual(results[1]);
});

it('moves past a chord written several times in a row', () => {
  const recording = new ChordCalibrationRecording(sequenceOf('{ch:G} {ch:G} {ch:G} {ch:C} {ch:C} {ch:D}'), 0);
  const positions = [1, 2, 3].map(() => {
    recording.next();
    return recording.eventIndex;
  });
  expect(positions).toEqual([3, 5, 5]);
  expect(recording.chordChanges).toBe(2);
});

/** The report of calibrating with what `record` recorded */
const reportOf = (setup: Setup = {}) => fit(record(3, setup))!.report;

it('reports what was heard for each chord', () => {
  const { chords, flatnessPercentiles, defaultsVersion, applied } = reportOf();
  expect(chords.map(({ name }) => name).sort()).toEqual(['Am', 'C', 'F', 'G']);
  expect(chords.every(({ chroma }) => chroma.length === 12)).toBe(true);
  expect(flatnessPercentiles).toHaveLength(3);
  expect(defaultsVersion).toBe(DEFAULTS_VERSION);
  expect(applied).toBe(false);
});

it.each(['{ch:C#m} {ch:A} {ch:Dbm} {ch:E}', '{ch:C7sus} {ch:F} {ch:C7sus4} {ch:Gm}', '{ch:D} {ch:G} {ch:D/F#} {ch:A}'])(
  'takes a chord heard as another name for its notes as right (%s)',
  (tab) => {
    const song = sequenceOf(`${tab} ${tab}`);
    const { chords, frames, distinctChords } = reportOf({ song });
    // each name is still reported by itself, with only its own frames
    expect(chords.map(({ name }) => name).sort()).toEqual([...new Set(song.events.map(({ name }) => name))].sort());
    expect(chords.reduce((sum, chord) => sum + chord.frames, 0)).toBe(frames);
    expect(distinctChords).toBe(4);
    for (const chord of chords) {
      expect(chord.defaultAccuracy).toBeGreaterThan(0.9);
      expect(chord.fittedAccuracy).toBeGreaterThan(0.9);
    }
  },
);

it('reports where the player and following were, every half second', () => {
  const { tappedPositions, fittedReplay, chordSecondsPercentiles } = reportOf();
  // 24 seconds of playing
  expect(tappedPositions.length).toBeGreaterThanOrEqual(46);
  expect(tappedPositions.length).toBeLessThanOrEqual(49);
  expect([tappedPositions[0], tappedPositions.at(-1)]).toEqual([0, 7]);
  expect(fittedReplay.positions).toHaveLength(tappedPositions.length);
  expect(fittedReplay.positions.filter((index, i) => index === tappedPositions[i]).length).toBeGreaterThan(tappedPositions.length / 2);
  expect(chordSecondsPercentiles[1]).toBeCloseTo(3, 0);
});

it('reports the setup', () => {
  const tab = { tabId: '42', transpose: 2, simplified: true };
  const recording = new ChordCalibrationRecording(SONG, 0, tab);
  const played = record(3);
  played.changes.slice(1).forEach((change) => recording.changes.push(change));
  recording.frames.push(...played.frames);
  const { report } = fitCalibration(recording, 0, DEFAULT_CALIBRATION, 44_100, 'ukulele')!;
  expect(report).toMatchObject({ tabChords: 8, distinctChords: 4, sampleRate: 44_100, instrument: 'ukulele', tab });
  expect(report.pitchRange.octaveEnergy).toHaveLength(OCTAVE_BANDS);
  expect(report.pitchRange.lowestHzPercentiles).toHaveLength(3);
});
