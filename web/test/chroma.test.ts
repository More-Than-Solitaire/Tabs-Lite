// Port of the app's `ChromaExtractorTest.kt`, `ChordTemplateTest.kt` and `SlidingWindowsTest.kt`.
import { expect, it } from 'vitest';
import { pitchClassSet } from '../src/model/chordSequence';
import { chordMatch, chordTemplate, DEFAULT_CALIBRATION, isExtension, simplified } from '../src/model/chordTemplate';
import { ChromaExtractor, isSilent, SlidingWindows, WINDOW_SIZE } from '../src/model/chroma';
import { frequency } from '../src/model/tuner';
import { seededRandom, sequenceOf, SHAPES, SyntheticGuitar } from './syntheticGuitar';

const RATE = 48_000;

/** One window of `sample` at each index */
const window = (sample: (i: number) => number) => Float32Array.from({ length: WINDOW_SIZE }, (_, i) => sample(i));

/** One window of `midiNotes` sounding together, each with a few harmonics, like a sustained instrument */
const tones = (midiNotes: number[]) =>
  window((i) => {
    let v = 0;
    for (const midi of midiNotes) {
      [0.5, 0.3, 0.2, 0.1].forEach((a, h) => (v += a * Math.sin((2 * Math.PI * frequency(midi) * (h + 1) * i) / RATE + midi + h)));
    }
    return v * 0.1;
  });

/** One window of `midiNotes` strummed, starting 100 ms after the strum */
function strum(midiNotes: number[]): Float32Array {
  const out = new Float32Array(WINDOW_SIZE + RATE / 10);
  new SyntheticGuitar(RATE).strum(out, 0, midiNotes);
  return out.slice(RATE / 10);
}

const hear = (samples: Float32Array) => new ChromaExtractor(RATE).process(samples);
const chord = (name: string) => sequenceOf(`{ch:${name}}`).events[0];
const G = chordTemplate(chord('G'));

it('puts the notes of a sustained triad on top', () => {
  const { chroma } = hear(tones([60, 64, 67])); // C4 E4 G4
  const top = [...chroma.keys()].sort((a, b) => chroma[b] - chroma[a]).slice(0, 3);
  expect(top.sort((a, b) => a - b)).toEqual([0, 4, 7]);
  expect(chroma.reduce((sum, v) => sum + v * v, 0)).toBeCloseTo(1, 9);
});

it.each(['G', 'C', 'Am', 'D', 'Em', 'E'])('recognizes a strummed open %s', (name) => {
  const { chroma } = hear(strum(SHAPES[name]));
  const common = ['C', 'G', 'Am', 'F', 'D', 'Em', 'E', 'A', 'Dm', 'Bm', 'E7', 'G7'];
  const match = (c: string) => chordMatch(chroma, chordTemplate(chord(c)));
  expect(common.sort((a, b) => match(b) - match(a))[0]).toBe(name);
});

it('matches a strummed chord with its template well', () => {
  expect(chordMatch(hear(strum(SHAPES.G)).chroma, G)).toBeGreaterThan(0.6);
});

it('hears silence as silent', () => {
  const frame = hear(new Float32Array(WINDOW_SIZE));
  expect(isSilent(frame)).toBe(true);
  expect(frame.rms).toBe(0);
});

it('hears noise as flat, and chords as not', () => {
  const random = seededRandom(3);
  expect(hear(window(() => random(-0.2, 0.2))).flatness).toBeGreaterThan(DEFAULT_CALIBRATION.maxFlatness);
  expect(hear(strum(SHAPES.G)).flatness).toBeLessThan(DEFAULT_CALIBRATION.maxFlatness / 2);
});

it("makes a chord stand out better once the room's noise is known", () => {
  const random = seededRandom(5);
  // a hum with its harmonics on C# and G#, steady like a fan or a fridge, plus some hiss
  const room = () =>
    window((i) => {
      let v = random(-0.02, 0.02);
      for (let h = 1; h <= 4; h++) v += (0.04 / h) * Math.sin((2 * Math.PI * frequency(49) * h * i) / RATE + h);
      return v;
    });
  const notes = tones([55, 59, 62, 67]); // G3 B3 D4 G4
  const withRoom = () => room().map((v, i) => v + notes[i]);
  const fresh = chordMatch(hear(withRoom()).chroma, G);
  const extractor = new ChromaExtractor(RATE);
  for (let i = 0; i < 300; i++) extractor.process(room());
  expect(chordMatch(extractor.process(withRoom()).chroma, G)).toBeGreaterThan(fresh + 0.05);
});

it('has more flux on a strum', () => {
  const extractor = new ChromaExtractor(RATE);
  const quiet = window((i) => 0.01 * Math.sin((2 * Math.PI * 220 * i) / RATE));
  extractor.process(quiet);
  const steady = extractor.process(quiet).flux;
  expect(extractor.process(strum(SHAPES.C)).flux).toBeGreaterThan(steady * 10 + 1e-3);
});

it('measures what range an instrument plays in', () => {
  expect(Math.abs(hear(tones([67, 60, 64, 72])).lowestHz - 261.6)).toBeLessThan(3);
  expect(Math.abs(hear(tones([40, 52])).lowestHz - 82.4)).toBeLessThan(3);
  const sum = (values: Float64Array) => values.reduce((total, v) => total + v, 0);
  // a ukulele has nothing below middle C
  expect(sum(hear(tones([67, 60, 64, 72])).octaveEnergy.slice(0, 3))).toBeLessThan(0.05);
  expect(hear(tones([67, 60, 64, 72])).highestHz).toBeGreaterThan(500);
  expect(hear(tones([40, 52])).octaveEnergy[1]).toBeGreaterThan(0.2);
  // a bass's low E is below the notes the chroma counts, but shows in the lowest octave
  const bass = hear(tones([28])).octaveEnergy;
  expect(bass[0]).toBeGreaterThan(0.2);
  expect(sum(bass)).toBeCloseTo(1, 9);
});

it('shifts templates up by the offset', () => {
  const c = chordTemplate(chord('C'));
  const d = chordTemplate(chord('C'), 2);
  for (let i = 0; i < 12; i++) expect(d[(i + 2) % 12]).toBe(c[i]);
});

it.each([
  ['G9', ['F', 'A']],
  ['G6', ['E']],
  ['Cadd9', ['D']],
  ['Gsus4', []],
  ['Dsus2', []],
  ['Bdim', []],
  ['Caug', []],
  // the b5 is its fifth
  ['C7b5', ['Bb']],
])('knows which notes of %s are added to its triad', (name, added) => {
  const { pitchClasses, root } = chord(name);
  const notes = pitchClassSet(added.map((n) => chord(n).root));
  const extensions = pitchClassSet([...Array(12).keys()].filter((p) => pitchClasses & (1 << p) && isExtension(p, pitchClasses, root)));
  expect(extensions).toBe(notes);
  expect(simplified(pitchClasses, root)).toBe(pitchClasses & ~notes);
});

it('matches a plain triad with the extended chord written over others', () => {
  // the player plays G where the tab says G9, in a song that also has Bm
  expect(chordMatch(G, chordTemplate(chord('G9')))).toBeGreaterThan(chordMatch(G, chordTemplate(chord('Bm'))));
});

it('overlaps windows by the hop, whatever the size of the chunks', () => {
  const windows: number[][] = [];
  const sliding = new SlidingWindows(4, 2, (w) => windows.push([...w]));
  for (const chunk of [[1], [2, 3, 4], [5, 6, 7]]) sliding.add(Float32Array.from(chunk));
  expect(windows).toEqual([
    [0, 0, 1, 2],
    [1, 2, 3, 4],
    [3, 4, 5, 6],
  ]);
});
