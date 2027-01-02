import { describe, expect, it } from 'vitest';
import { canSwipeFrom, chordTapped, pinchedSize, swipeOffset, touchIntent } from '../src/model/tabGestures';

describe('swiping', () => {
  it("leaves the screen's edges to the system", () => {
    expect(canSwipeFrom(10, 390)).toBe(false);
    expect(canSwipeFrom(385, 390)).toBe(false);
    expect(canSwipeFrom(200, 390)).toBe(true);
  });
  it('is only for a clearly sideways move', () => {
    expect(touchIntent(5, 2)).toBeNull();
    expect(touchIntent(-30, 8)).toBe('swipe');
    expect(touchIntent(20, 15)).toBe('scroll');
    expect(touchIntent(2, 30)).toBe('scroll');
  });
  it('hardly moves past the ends of the playlist', () => {
    expect(swipeOffset(-100, true)).toBe(-100);
    expect(swipeOffset(-100, false)).toBe(-20);
  });
});

describe('pinchedSize', () => {
  it('scales the size it started at, in whole px, within the limits', () => {
    expect(pinchedSize(15, 1.21, 10, 28)).toBe(18);
    expect(pinchedSize(15, 0.2, 10, 28)).toBe(10);
    expect(pinchedSize(15, 5, 10, 28)).toBe(28);
  });
});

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
