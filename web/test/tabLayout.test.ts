import { describe, expect, it } from 'vitest';
import {
  chordRailColumns,
  chordRailWidth,
  heightRatio,
  defaultFontSize,
  draggedChordRailColumns,
  draggedPinnedChordRows,
  isLandscape,
  pinnedChordsPerRow,
  tallestPinnedChords,
  widestChordRail,
} from '../src/model/tabLayout';
import { parseTabContent } from '../src/model/tabContent';

describe('heightRatio with compact spacing', () => {
  const ratio = (content: string) => {
    const { blocks } = parseTabContent(content);
    return heightRatio(blocks, blocks, true);
  };

  it('is how much shorter a song is, for its gaps, blank lines and chords', () => {
    expect(ratio('[tab]{ch:G}Paper boats[/tab]\n\n[tab]{ch:D}on the gutter line[/tab]')).toBeCloseTo(5 / 7.6);
    expect(ratio('[Intro]\nlet it ring\n\n[Verse]')).toBeCloseTo(4.375 / 5.6);
  });

  it('only brings the lines closer where there are no chords or gaps, and is 1 for an empty tab', () => {
    expect(ratio('Just words')).toBeCloseTo(1.25 / 1.4);
    expect(ratio('')).toBe(1);
  });
});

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

describe('isLandscape', () => {
  it('is wider than high, so a square viewport is portrait', () => {
    expect(isLandscape(844, 390)).toBe(true);
    expect(isLandscape(390, 844)).toBe(false);
    expect(isLandscape(800, 800)).toBe(false);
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

describe('widestChordRail', () => {
  it('is as wide as fits', () => {
    // three chords and the two gaps between them take 286
    expect(widestChordRail(286, 90, 8, 10)).toBe(3);
    expect(widestChordRail(285, 90, 8, 10)).toBe(2);
    expect(widestChordRail(50, 90, 8, 10)).toBe(1);
  });

  it('is never wider than its chords', () => {
    expect(widestChordRail(600, 90, 8, 2)).toBe(2);
    expect(widestChordRail(600, 90, 8, 0)).toBe(1);
  });
});

describe('draggedChordRailColumns', () => {
  it('snaps to whole chords', () => {
    expect(draggedChordRailColumns(2, 40, 100, 4)).toBe(2);
    expect(draggedChordRailColumns(2, 60, 100, 4)).toBe(3);
    expect(draggedChordRailColumns(2, -60, 100, 4)).toBe(1);
  });

  it('stops shut, or at the widest that fits', () => {
    expect(draggedChordRailColumns(2, -500, 100, 4)).toBe(0);
    expect(draggedChordRailColumns(2, 500, 100, 4)).toBe(4);
  });

  it('shuts from one chord wide past half a chord', () => {
    expect(draggedChordRailColumns(1, -40, 100, 1)).toBe(1);
    expect(draggedChordRailColumns(1, -60, 100, 1)).toBe(0);
  });
});

describe('the chords pinned above the tab', () => {
  it('are as tall as fits, with no more rows than chords', () => {
    expect(tallestPinnedChords(400, 128, 8, 10)).toBe(3);
    expect(tallestPinnedChords(400, 128, 8, 2)).toBe(2);
    expect(tallestPinnedChords(100, 128, 8, 10)).toBe(1);
  });

  it('are shared out between the rows', () => {
    expect(pinnedChordsPerRow(1, 7)).toBe(7);
    expect(pinnedChordsPerRow(2, 7)).toBe(4);
    expect(pinnedChordsPerRow(3, 7)).toBe(3);
    expect(pinnedChordsPerRow(1, 0)).toBe(1);
  });

  it('are dragged by whole rows, and shut', () => {
    expect(draggedPinnedChordRows(1, 60, 100, 3)).toBe(2);
    expect(draggedPinnedChordRows(1, 900, 100, 3)).toBe(3);
    expect(draggedPinnedChordRows(1, -60, 100, 3)).toBe(0);
  });
});
