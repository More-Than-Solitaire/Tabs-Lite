import { describe, expect, it } from 'vitest';
import { chordTapped } from './tabGestures';

/** A chord `width` px wide and 21 px tall with its top left corner at `left`, `top` */
const chord = (left: number, top: number, width = 9) => ({ left, top, right: left + width, bottom: top + 21 });

describe('taps near a chord', () => {
  it('opens the chord under or just beside the finger', () => {
    const chords = [chord(100, 100)];
    expect(chordTapped(104, 110, chords)).toBe(0);
    expect(chordTapped(88, 110, chords)).toBe(0);
    expect(chordTapped(120, 128, chords)).toBe(0);
    expect(chordTapped(104, 94, chords)).toBe(0);
  });

  it('leaves taps further away to the tab', () => {
    const chords = [chord(100, 100)];
    expect(chordTapped(80, 110, chords)).toBe(-1);
    expect(chordTapped(104, 136, chords)).toBe(-1);
    expect(chordTapped(104, 90, chords)).toBe(-1);
    expect(chordTapped(104, 110, [])).toBe(-1);
  });

  it('opens the nearest of chords close together', () => {
    const chords = [chord(100, 100), chord(118, 100), chord(100, 130)];
    expect(chordTapped(111, 110, chords)).toBe(0);
    expect(chordTapped(116, 110, chords)).toBe(1);
    expect(chordTapped(104, 123, chords)).toBe(0);
    expect(chordTapped(104, 128, chords)).toBe(2);
  });
});
