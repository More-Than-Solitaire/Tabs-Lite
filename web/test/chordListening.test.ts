import { expect, it } from 'vitest';
import type { ChordFollowState } from '../src/model/chordFollower';
import { CalibrationListener, FollowListener, type CalibrationProgress } from '../src/model/chordListening';
import { DEFAULT_CALIBRATION } from '../src/model/chordTemplate';
import { sequenceOf, SHAPES, SyntheticGuitar } from './syntheticGuitar';

const RATE = 44_100;
/** Samples in a 128-sample block from the audio thread, many at a time */
const CHUNK = 128 * 7;

/** `chords` strummed twice a second, two seconds each */
function strummed(chords: string[]): Float32Array {
  const audio = new Float32Array(chords.length * 2 * RATE);
  const guitar = new SyntheticGuitar(RATE);
  for (let i = 0; i < chords.length * 4; i++) guitar.strum(audio, (i * RATE) / 2, SHAPES[chords[i >> 2]], RATE / 2);
  return audio;
}

/** Has `listener` hear `audio` in small chunks */
function hearAll(listener: { hear(samples: Float32Array): void }, audio: Float32Array): void {
  for (let i = 0; i < audio.length; i += CHUNK) listener.hear(audio.subarray(i, i + CHUNK));
}

const CHORDS = ['G', 'D', 'Em', 'C', 'G', 'D', 'C'];
const SEQUENCE = sequenceOf(CHORDS.map((chord) => `{ch:${chord}}`).join(' '));

it('follows what it hears, reporting only changes', () => {
  const states: ChordFollowState[] = [];
  const listener = new FollowListener({ sequence: SEQUENCE }, (state) => states.push(state));
  expect(states).toMatchObject([{ eventIndex: 0, status: 'Listening' }]);
  listener.open(RATE);
  hearAll(listener, strummed(CHORDS));
  expect([...new Set(states.map((s) => s.eventIndex))]).toEqual([0, 1, 2, 3, 4, 5, 6]);
  expect(states.at(-1)).toMatchObject({ status: 'Following', keyOffset: 0 });
  // a handful of changes, though it heard over 300 frames
  expect(states.length).toBeLessThan(20);
});

const details = { instrument: 'guitar', calibrationOffered: false, calibrationStarted: false };
const tab = { tabId: '42', transpose: 1, simplified: false };

it('reports how following went, once half a minute was heard', () => {
  const listener = new FollowListener({ sequence: SEQUENCE, capo: 2, tab }, () => {});
  listener.open(RATE);
  hearAll(listener, strummed(CHORDS));
  listener.seek(0, 'Exact');
  expect(listener.sessionReport(details)).toBeNull();
  for (let i = 0; i < 2; i++) hearAll(listener, strummed(CHORDS));
  const report = listener.sessionReport(details)!;
  expect(report).toMatchObject({ capo: 2, sampleRate: RATE, instrument: 'guitar', tab, keyOffset: 0, tabChords: 7, calibrated: false });
  expect(report.corrections).toMatchObject([{ from: 6, to: 0 }]);
  expect(report.pitchRange.lowestHzPercentiles[0]).toBeGreaterThan(75);
});

it('moves at once when the player taps a chord', () => {
  const states: ChordFollowState[] = [];
  const listener = new FollowListener({ sequence: SEQUENCE, startIndex: 2 }, (state) => states.push(state));
  listener.seek(5, 'Exact');
  expect(states.map((s) => s.eventIndex)).toEqual([2, 5]);
});

it('does not hear anything before the microphone opens', () => {
  const states: ChordFollowState[] = [];
  hearAll(new FollowListener({ sequence: SEQUENCE }, (state) => states.push(state)), strummed(CHORDS));
  expect(states).toHaveLength(1);
});

it('calibrates, carrying on where it was after the microphone was closed', () => {
  const progress: CalibrationProgress[] = [];
  const chords = [...CHORDS, 'G', 'D', 'Em', 'C'];
  const sequence = sequenceOf(chords.map((chord) => `{ch:${chord}}`).join(' '));
  const listener = new CalibrationListener(sequence, 0, (p) => progress.push(p), tab);
  const audio = strummed(chords);
  listener.open(RATE);
  chords.forEach((_, i) => {
    if (i === 5) listener.open(RATE);
    if (i > 0) listener.next();
    hearAll(listener, audio.subarray(i * 2 * RATE, (i + 1) * 2 * RATE));
  });
  expect(progress[0]).toEqual({ eventIndex: 0, chordChanges: 0, canFinish: false });
  expect(progress.at(-1)).toEqual({ eventIndex: 10, chordChanges: 10, canFinish: true });
  const result = listener.finish(0, DEFAULT_CALIBRATION, 'guitar')!;
  expect(result.keyOffset).toBe(0);
  expect(result.report).toMatchObject({ sampleRate: RATE, instrument: 'guitar', tab });
  expect(result.report.fittedReplay.accuracy).toBeGreaterThan(0.7);
});
