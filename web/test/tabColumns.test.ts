import { describe, expect, it } from 'vitest';
import { defaultFontSize, isHeading, pageTurnTarget, paginate, showChordRail, tabColumnCount } from '../src/model/tabColumns';
import { parseTabContent } from '../src/model/tabContent';

const r = (start: number, end: number) => ({ start, end });

describe('tabColumnCount', () => {
  it('shows one column with One', () => {
    expect(tabColumnCount('one', 1280, 800)).toBe(1);
  });

  it('shows two columns with Two from 600 px wide', () => {
    expect(tabColumnCount('two', 600, 1000)).toBe(2);
    expect(tabColumnCount('two', 599, 1000)).toBe(1);
    expect(tabColumnCount('two', 390, 844)).toBe(1);
  });

  it('shows two columns with Auto only from 840 px wide in landscape', () => {
    expect(tabColumnCount('auto', 1280, 800)).toBe(2);
    expect(tabColumnCount('auto', 840, 600)).toBe(2);
    expect(tabColumnCount('auto', 839, 600)).toBe(1);
    expect(tabColumnCount('auto', 900, 1200)).toBe(1);
    expect(tabColumnCount('auto', 900, 900)).toBe(1);
    expect(tabColumnCount('auto', 390, 844)).toBe(1);
  });

  it('shows one column on short viewports (phones in landscape), whatever the setting', () => {
    expect(tabColumnCount('auto', 932, 430)).toBe(1);
    expect(tabColumnCount('two', 932, 430)).toBe(1);
    expect(tabColumnCount('two', 932, 479)).toBe(1);
    expect(tabColumnCount('two', 932, 480)).toBe(2);
  });
});

describe('showChordRail', () => {
  it('is shown with two columns, or on wide viewports that are not short', () => {
    expect(showChordRail(2, 700, 1000)).toBe(true);
    expect(showChordRail(1, 900, 1200)).toBe(true);
    expect(showChordRail(1, 839, 1200)).toBe(false);
    expect(showChordRail(1, 932, 430)).toBe(false);
    expect(showChordRail(1, 390, 844)).toBe(false);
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
  });
});

describe('paginate', () => {
  it('returns no pages for no blocks', () => {
    expect(paginate([], 100, 2)).toEqual([]);
  });

  it('puts everything in one column without a usable height', () => {
    expect(paginate([10, 20], 0, 2)).toEqual([[r(0, 2)]]);
    expect(paginate([10, 20], 100, 0)).toEqual([[r(0, 2)]]);
  });

  it('fills columns in order and groups them into pages', () => {
    expect(paginate([40, 40, 40, 40, 40, 40], 100, 2)).toEqual([[r(0, 2), r(2, 4)], [r(4, 6)]]);
  });

  it('fills a column exactly', () => {
    expect(paginate([50, 50, 50], 100, 2)).toEqual([[r(0, 2), r(2, 3)]]);
  });

  it('gives a block taller than a column a column of its own', () => {
    expect(paginate([30, 250, 30], 100, 2)).toEqual([[r(0, 1), r(1, 2)], [r(2, 3)]]);
    expect(paginate([250], 100, 2)).toEqual([[r(0, 1)]]);
  });

  it('moves a heading that would end a column to the next one with the block after it', () => {
    const heading = (i: number) => i === 1;
    expect(paginate([60, 20, 40], 100, 2, heading)).toEqual([[r(0, 1), r(1, 3)]]);
    // without the rule it stays at the bottom
    expect(paginate([60, 20, 40], 100, 2)).toEqual([[r(0, 2), r(2, 3)]]);
  });

  it('keeps a heading at the top of a column even when the next block is too tall', () => {
    expect(paginate([20, 150], 100, 2, (i) => i === 0)).toEqual([[r(0, 1), r(1, 2)]]);
  });

  it('leaves a heading that is the last block where it is', () => {
    expect(paginate([90, 5], 100, 2, (i) => i === 1)).toEqual([[r(0, 2)]]);
  });
});

describe('isHeading', () => {
  const blocks = (content: string) => parseTabContent(content).blocks;

  it('is a short single line outside [tab]', () => {
    expect(isHeading(blocks('[Verse 1]')[0])).toBe(true);
    expect(isHeading(blocks('Chorus:')[0])).toBe(true);
  });

  it('is not lyrics, long lines, several lines or tablature', () => {
    expect(isHeading(blocks('[tab]{ch:G}Hello[/tab]')[0])).toBe(false);
    expect(isHeading(blocks('This line is much too long to be a heading of any section')[0])).toBe(false);
    expect(isHeading(blocks('Intro\nG C D')[0])).toBe(false);
    expect(isHeading(blocks('e|---3---|')[0])).toBe(false);
  });
});

describe('pageTurnTarget', () => {
  const tops = [200, 1000, 1800];

  it('goes forward to the next page top', () => {
    expect(pageTurnTarget(tops, 0, 'forward')).toBe(200);
    expect(pageTurnTarget(tops, 200, 'forward')).toBe(1000);
    expect(pageTurnTarget(tops, 195, 'forward')).toBe(1000);
    expect(pageTurnTarget(tops, 500, 'forward')).toBe(1000);
  });

  it('goes back to the previous page top', () => {
    expect(pageTurnTarget(tops, 1000, 'back')).toBe(200);
    expect(pageTurnTarget(tops, 1005, 'back')).toBe(200);
    expect(pageTurnTarget(tops, 1300, 'back')).toBe(1000);
  });

  it('is null with no page in that direction', () => {
    expect(pageTurnTarget(tops, 1800, 'forward')).toBeNull();
    expect(pageTurnTarget(tops, 200, 'back')).toBeNull();
    expect(pageTurnTarget([], 0, 'forward')).toBeNull();
  });
});
