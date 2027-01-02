// Ported from the app's PitchDetectorTest, PitchTrackerTest and NoteTest; keep them in step.
import { describe, expect, it } from 'vitest';
import { DEFAULT_MIN_CLARITY, Fft, PitchDetector, PitchTracker, type PitchResult, type TunerReading, windowSizeFor } from '../src/model/pitch';
import {
  cents,
  currentTuning,
  INSTRUMENT_GROUPS,
  proFeature,
  freeFallback,
  frequency,
  fromStored,
  GUITAR_STANDARD,
  INSTRUMENT_IDS,
  INSTRUMENTS,
  isAvailable,
  midiFromFrequency,
  nameWithOctave,
  nearestMidi,
  presetById,
  presetsFor,
  PRESETS,
  toStored,
} from '../src/model/tuner';

const SAMPLE_RATE = 48000;

function sine(hz: number, size: number, amplitude = 0.5): Float32Array {
  return Float32Array.from({ length: size }, (_, i) => amplitude * Math.sin((2 * Math.PI * hz * i) / SAMPLE_RATE));
}

/** A plucked-string-like tone whose 2nd and 3rd harmonics are stronger than the fundamental. */
function pluck(hz: number, size: number): Float32Array {
  const harmonics = [0.25, 0.4, 0.35, 0.2, 0.15, 0.1, 0.08, 0.05];
  return Float32Array.from({ length: size }, (_, i) => {
    let v = 0;
    harmonics.forEach((amp, h) => {
      const f = hz * (h + 1);
      if (f < SAMPLE_RATE / 2) v += amp * Math.sin((2 * Math.PI * f * i) / SAMPLE_RATE + h);
    });
    return v * 0.6 * Math.exp(-i / (SAMPLE_RATE * 2));
  });
}

/** A seeded PRNG, so noise tests are repeatable. */
function random(seed: number): () => number {
  let s = seed >>> 0;
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0;
    return s / 2 ** 32;
  };
}

const centsOff = (detected: number, expected: number) => Math.abs(1200 * Math.log2(detected / expected));

function expectDetects(expectedHz: number, samples: Float32Array, windowSize: number, tolerance = 1) {
  const result = new PitchDetector(SAMPLE_RATE, windowSize).detect(samples);
  expect(result, `no pitch for ${expectedHz} Hz`).not.toBeNull();
  expect(centsOff(result!.hz, expectedHz)).toBeLessThanOrEqual(tolerance);
}

describe('PitchDetector', () => {
  it('detects pure sines', () => {
    for (const midi of [40, 45, 55, 64, 67, 81]) {
      const hz = frequency(midi);
      expectDetects(hz, sine(hz, 4096), 4096);
    }
  });

  it('detects low bass with a larger window', () => {
    const b0 = frequency(23);
    expectDetects(b0, sine(b0, 8192), 8192);
    const e1 = frequency(28);
    expectDetects(e1, pluck(e1, 8192), 8192);
  });

  it("detects a baritone guitar's low A with the normal window", () => {
    const aStandard = PRESETS.find((p) => p.id === 'baritone_a_standard')!;
    const window = windowSizeFor(aStandard.strings);
    expect(window).toBe(4096);
    const a1 = frequency(33);
    expectDetects(a1, pluck(a1, window), window);
  });

  it('makes no octave errors on harmonic-rich tones', () => {
    for (const midi of [40, 45, 50, 55, 59, 64, 69, 76]) {
      const hz = frequency(midi);
      expectDetects(hz, pluck(hz, 4096), 4096, 2);
    }
  });

  it('measures slightly out-of-tune notes', () => {
    const flat = frequency(45) * 2 ** (-12 / 1200);
    const result = new PitchDetector(SAMPLE_RATE, 4096).detect(pluck(flat, 4096));
    expect(cents(result!.hz, 45)).toBeCloseTo(-12, 0);
  });

  it('tolerates noise', () => {
    const rnd = random(42);
    const hz = frequency(50);
    const samples = pluck(hz, 4096).map((v) => v + (rnd() - 0.5) * 0.05);
    expectDetects(hz, samples, 4096, 3);
  });

  it('returns null for silence', () => {
    expect(new PitchDetector(SAMPLE_RATE, 4096).detect(new Float32Array(4096))).toBeNull();
    expect(new PitchDetector(SAMPLE_RATE, 4096).detect(sine(110, 4096, 0.0005))).toBeNull();
  });

  it("doesn't find a clear pitch in white noise", () => {
    const rnd = random(7);
    const noise = Float32Array.from({ length: 4096 }, () => (rnd() - 0.5) * 0.5);
    const result = new PitchDetector(SAMPLE_RATE, 4096).detect(noise);
    expect(result === null || result.clarity < DEFAULT_MIN_CLARITY).toBe(true);
  });

  it('round-trips the FFT', () => {
    const fft = new Fft(16);
    const input = Float64Array.from({ length: 16 }, (_, i) => Math.sin(i * 0.7) + i * 0.1);
    const re = input.slice();
    const im = new Float64Array(16);
    fft.transform(re, im);
    fft.transform(re, im, true);
    input.forEach((v, i) => expect(re[i]).toBeCloseTo(v, 9));
  });
});

describe('PitchTracker', () => {
  const guitar = GUITAR_STANDARD.strings;
  const result = (hz: number): PitchResult => ({ hz, clarity: 0.97, rms: 0.1 });
  const hzAt = (midi: number, c: number) => frequency(midi) * 2 ** (c / 1200);
  const tracker = (setup: Partial<Pick<PitchTracker, 'strings' | 'mode' | 'selectedString' | 'a4Hz'>>) =>
    Object.assign(new PitchTracker(), setup);

  it('picks the nearest string in auto mode', () => {
    const reading = tracker({ strings: guitar, mode: 'Auto' }).process(result(hzAt(45, -30)), 0)!;
    expect(reading.stringIndex).toBe(1);
    expect(reading.targetMidi).toBe(45);
    expect(reading.cents).toBeCloseTo(-30, 0);
  });

  it('finds every string of every preset', () => {
    for (const tuning of PRESETS) {
      for (const midi of new Set(tuning.strings)) {
        const reading = tracker({ strings: tuning.strings, mode: 'Auto' }).process(result(frequency(midi)), 0)!;
        expect(reading.targetMidi, `${tuning.id} ${midi}`).toBe(midi);
        expect(tuning.strings[reading.stringIndex!]).toBe(midi);
      }
    }
  });

  const twelveString = presetById('guitar12_standard')!.strings;
  /** Plays `midi`, `off` cents from it, for `durationMs` from `startMs`, one frame every 40 ms, returning the readings in order */
  const play = (t: PitchTracker, midi: number, startMs: number, durationMs = 1000, off = 0): TunerReading[] => {
    const readings: TunerReading[] = [];
    for (let time = startMs; time < startMs + durationMs; time += 40) readings.push(t.process(result(hzAt(midi, off)), time)!);
    return readings;
  };
  const tunedIn = (t: PitchTracker) => [...t.tunedStrings].sort((a, b) => a - b);

  it('tunes every string in auto mode when several have the same note', () => {
    const custom = [50, 57, 50, 57, 62, 62];
    for (const strings of [twelveString, presetById('guitar12_drop_d')!.strings, custom]) {
      const t = tracker({ strings, mode: 'Auto' });
      const shown = new Set<number>();
      strings.forEach((midi, i) => {
        // plucked, then silent for long enough to let go of the note
        for (const reading of play(t, midi, i * 2000)) if (reading.inTune) shown.add(reading.stringIndex!);
        expect(t.process(null, i * 2000 + 1500)).toBeNull();
      });
      expect(tunedIn(t)).toEqual(strings.map((_, i) => i));
      expect(shown.size).toBe(strings.length);
    }
  });

  it('picks up the second string of a pair once the first is tuned', () => {
    const t = tracker({ strings: twelveString, mode: 'Auto' });
    const first = play(t, 59, 0);
    expect(first.every((r) => r.stringIndex === 8)).toBe(true);
    expect(first.at(-1)!.inTune).toBe(true);
    // the other B, 30 cents flat, plucked while the first still rings
    const second = play(t, 59, 1000, 1000, -30);
    expect(second.at(-1)!.stringIndex).toBe(9);
    expect(tunedIn(t)).toEqual([8]);
    expect(play(t, 59, 2000, 1500).at(-1)).toMatchObject({ inTune: true, stringIndex: 9 });
    expect(tunedIn(t)).toEqual([8, 9]);
  });

  it('never tunes the other string of a pair with one that rings on', () => {
    const auto = tracker({ strings: twelveString, mode: 'Auto' });
    expect(play(auto, 64, 0, 2000).every((r) => r.stringIndex === 10)).toBe(true);
    expect(tunedIn(auto)).toEqual([10]);

    const manual = tracker({ strings: twelveString, mode: 'Manual', selectedString: 8 });
    play(manual, 59, 0);
    // the tuner moves on to the other B while the first rings
    manual.selectedString = 9;
    expect(play(manual, 59, 1000, 2000).some((r) => r.inTune)).toBe(false);
    expect(tunedIn(manual)).toEqual([8]);
    // plucked once the first has stopped
    expect(manual.process(null, 3500)).toBeNull();
    expect(play(manual, 59, 4000).at(-1)!.inTune).toBe(true);
    expect(tunedIn(manual)).toEqual([8, 9]);
  });

  it('tunes an out of tune second string in manual mode without waiting', () => {
    const t = tracker({ strings: twelveString, mode: 'Manual', selectedString: 8 });
    play(t, 59, 0);
    t.selectedString = 9;
    play(t, 59, 1000, 1000, -20);
    expect(play(t, 59, 2000, 1500).at(-1)!.inTune).toBe(true);
  });

  it('stays on one string once both of a pair are tuned', () => {
    const t = tracker({ strings: twelveString, mode: 'Auto' });
    for (const start of [0, 2000]) {
      play(t, 64, start);
      t.process(null, start + 1500);
    }
    expect(tunedIn(t)).toEqual([10, 11]);
    expect(new Set(play(t, 64, 4000).map((r) => r.stringIndex)).size).toBe(1);
  });

  it('forgets which strings are tuned when the tuning changes', () => {
    const t = tracker({ strings: guitar, mode: 'Auto' });
    play(t, 40, 0);
    t.mode = 'Manual';
    expect(tunedIn(t)).toEqual([0]);
    t.strings = presetById('guitar_drop_d')!.strings;
    expect(tunedIn(t)).toEqual([]);
  });

  it('uses the selected string in manual mode', () => {
    const reading = tracker({ strings: guitar, mode: 'Manual', selectedString: 0 }).process(result(frequency(45)), 0)!;
    expect(reading.targetMidi).toBe(40);
    expect(reading.cents).toBeCloseTo(500, 0);
  });

  it('uses the nearest note in chromatic mode', () => {
    const reading = tracker({ strings: guitar, mode: 'Chromatic' }).process(result(hzAt(61, 20)), 0)!;
    expect(reading.targetMidi).toBe(61);
    expect(reading.stringIndex).toBeNull();
  });

  it('shifts targets with calibration', () => {
    const reading = tracker({ mode: 'Chromatic', a4Hz: 432 }).process(result(432), 0)!;
    expect(reading.targetMidi).toBe(69);
    expect(reading.cents).toBeCloseTo(0, 2);
  });

  it('ignores a single octave jump', () => {
    const t = tracker({ strings: guitar, mode: 'Chromatic' });
    let time = 0;
    for (let i = 0; i < 4; i++, time += 40) t.process(result(frequency(45)), time);
    expect(t.process(result(frequency(57)), time)!.targetMidi).toBe(45);
  });

  it('is in tune after holding', () => {
    const t = tracker({ strings: guitar, mode: 'Auto' });
    let time = 0;
    let reading: TunerReading | null = null;
    for (; time < 500; time += 40) reading = t.process(result(hzAt(50, 1)), time);
    expect(reading!.inTune).toBe(false);
    for (; time < 800; time += 40) reading = t.process(result(hzAt(50, 1)), time);
    expect(reading!.inTune).toBe(true);
  });

  it('holds briefly, then clears', () => {
    const t = tracker({ strings: guitar, mode: 'Auto' });
    t.process(result(frequency(40)), 0);
    expect(t.process(null, 200)).not.toBeNull();
    expect(t.process(null, 1000)).toBeNull();
  });

  it('ignores unclear frames', () => {
    expect(new PitchTracker().process({ hz: 110, clarity: 0.5, rms: 0.1 }, 0)).toBeNull();
  });
});

describe('notes and tunings', () => {
  it('computes frequencies', () => {
    expect(frequency(69)).toBeCloseTo(440, 9);
    expect(frequency(40)).toBeCloseTo(82.4069, 3);
    expect(frequency(60)).toBeCloseTo(261.6256, 3);
    expect(frequency(69, 432)).toBeCloseTo(432, 9);
  });

  it('round-trips MIDI notes', () => {
    for (let midi = 20; midi <= 100; midi++) {
      expect(nearestMidi(frequency(midi))).toBe(midi);
      expect(midiFromFrequency(frequency(midi))).toBeCloseTo(midi, 9);
    }
  });

  it('computes cents', () => {
    expect(cents(440, 69)).toBeCloseTo(0, 9);
    expect(cents(frequency(70), 69)).toBeCloseTo(100, 9);
    expect(cents(frequency(68.5), 69)).toBeCloseTo(-50, 9);
  });

  it('names notes', () => {
    expect(nameWithOctave(40, false)).toBe('E2');
    expect(nameWithOctave(60, false)).toBe('C4');
    expect(nameWithOctave(59, false, 'german')).toBe('H3');
    expect(nameWithOctave(64, false, 'solfege')).toBe('Mi4');
    expect(nameWithOctave(59, false)).toBe('B3');
    expect(nameWithOctave(61, false)).toBe('C#4');
    expect(nameWithOctave(61, true)).toBe('Db4');
    expect(nameWithOctave(23, false)).toBe('B0');
  });

  it('has well-formed presets', () => {
    expect(new Set(PRESETS.map((p) => p.id)).size).toBe(PRESETS.length);
    for (const instrument of INSTRUMENT_IDS) {
      const tunings = presetsFor(instrument);
      expect(tunings.length, instrument).toBeGreaterThan(0);
      expect(new Set(tunings.map((p) => p.strings.length)).size, instrument).toBe(1);
      if (!INSTRUMENTS[instrument].isPlus) expect(tunings[0].isPlus, instrument).toBe(false);
    }
  });

  it('falls back to a free tuning', () => {
    expect(freeFallback(presetById('guitar_dadgad')!)).toBe(GUITAR_STANDARD);
    expect(freeFallback(presetById('ukulele_low_g')!).id).toBe('ukulele_standard');
    const cello = presetById('cello_standard')!;
    expect(freeFallback(cello)).toBe(GUITAR_STANDARD);
    expect(isAvailable(cello, false)).toBe(false);
    expect(isAvailable(presetById('guitar_drop_d')!, false)).toBe(true);
  });

  it('lists every instrument under one heading', () => {
    expect(INSTRUMENT_GROUPS.flatMap((g) => g.instruments).sort()).toEqual([...INSTRUMENT_IDS].sort());
  });

  it('uses the saved tuning if it can', () => {
    const mine = fromStored({ id: 'custom_1', instrument: 'Bass', name: 'Mine', strings: [28, 33, 38, 43] })!;
    expect(currentTuning('custom_1', [mine], true)).toBe(mine);
    expect(currentTuning('custom_1', [mine], false).id).toBe('bass_standard');
    expect(currentTuning('baritone_b_standard', [], true).id).toBe('baritone_b_standard');
    expect(currentTuning('baritone_b_standard', [], false)).toBe(GUITAR_STANDARD);
    expect(currentTuning('gone', [mine], true)).toBe(GUITAR_STANDARD);
  });

  it('knows which Pro feature a tuning is', () => {
    expect(proFeature(GUITAR_STANDARD)).toBeNull();
    expect(proFeature(presetById('guitar_dadgad')!)).toBe('tuner_tuning');
    expect(proFeature({ ...GUITAR_STANDARD, isPlus: true, isCustom: true })).toBe('custom_tuning');
  });

  it('round-trips custom tunings', () => {
    const stored = { id: 'custom_1', instrument: 'Guitar', name: 'Open C', strings: [36, 43, 48, 55, 60, 64] };
    const tuning = fromStored(stored)!;
    expect(tuning.isCustom).toBe(true);
    expect(tuning.isPlus).toBe(true);
    expect(toStored(tuning)).toEqual(stored);
    expect(fromStored({ ...stored, instrument: 'Kazoo' })).toBeNull();
  });
});
