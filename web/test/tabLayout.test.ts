import { describe, expect, it } from 'vitest';
import { chordRailColumns, chordRailWidth, defaultFontSize } from '../src/model/tabLayout';

describe('defaultFontSize', () => {
  it('is 1.3 times bigger when the shorter side is at least 600 px', () => {
    expect(defaultFontSize(15, 1280, 800)).toBe(20);
    expect(defaultFontSize(15, 600, 960)).toBe(20);
  });

  it('stays the same on phones, in either orientation', () => {
    expect(defaultFontSize(15, 390, 844)).toBe(15);
    expect(defaultFontSize(15, 844, 390)).toBe(15);
    expect(defaultFontSize(15, 960, 599)).toBe(15);
  });
});

describe('chordRailWidth', () => {
  it('has no rail in portrait or a square viewport', () => {
    expect(chordRailWidth(390, 844)).toBe(0);
    expect(chordRailWidth(800, 1280)).toBe(0);
    expect(chordRailWidth(800, 800)).toBe(0);
  });

  it('is two diagrams wide on landscape tablets', () => {
    expect(chordRailWidth(1280, 800)).toBe(2);
    expect(chordRailWidth(960, 600)).toBe(2);
  });

  it('is one diagram wide on landscape phones', () => {
    expect(chordRailWidth(844, 390)).toBe(1);
    expect(chordRailWidth(960, 599)).toBe(1);
  });
});

describe('chordRailColumns', () => {
  it('is one diagram wide when the chords fit in one column', () => {
    expect(chordRailColumns(2, 600, 700)).toBe(1);
    expect(chordRailColumns(2, 700, 700)).toBe(1);
  });

  it('is two diagrams wide on a tablet when one column does not fit', () => {
    expect(chordRailColumns(2, 900, 700)).toBe(2);
  });

  it('stays one diagram wide on a phone, which scrolls instead', () => {
    expect(chordRailColumns(1, 900, 700)).toBe(1);
  });
});
