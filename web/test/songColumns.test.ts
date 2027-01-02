import { describe, expect, it } from 'vitest';
import { columnCount, columnsHeight, FITTED_SIZES, largestTextSize, longestFixedLine, mostColumns, narrowestFor, songColumnsLayout, type SongColumns } from '../src/model/songColumns';
import { parseTabContent } from '../src/model/tabContent';

// Ported from the app's SongColumnsLayoutTest and TabPageLayoutTest, except for which column an item is put in: here the page is
// drawn once for each column.

/** Two columns on a screen with 320 to read on, with lines with chords 50 tall */
const two = songColumnsLayout('Two', { width: 616, top: 24, bottom: 344 }, 20, 2.5, 0);

/** The columns that fit for `chosen` on a phone on its side with its chords pinned, unless it's `width` wide */
const count = (chosen: SongColumns, { width = 680, textSize = 16, longestLine = 0 } = {}) => columnCount(chosen, width, textSize, longestLine);

describe('songColumnsLayout', () => {
  it('starts the next column a line before the end of the last', () => {
    expect(two).toMatchObject({ count: 2, width: 300, overlap: 50, stride: 270 });
  });

  it('can be read in all the columns', () => {
    expect(songColumnsLayout('One', { width: 616, top: 24, bottom: 344 }, 20, 2.5, 0).readableHeight).toBe(320);
    // the second repeats a line of the first
    expect(two.readableHeight).toBe(320 + 270);
  });

  it('has one column for text too big for more', () => {
    expect(songColumnsLayout('Two', { width: 616, top: 24, bottom: 344 }, 45, 2.5, 0).count).toBe(1);
  });

  it('ends the song at the end of the last column', () => {
    expect(columnsHeight(two, 1000)).toBe(1000 - 270);
    // and a song that fits in one can be scrolled up to the top of the screen
    expect(columnsHeight(two, 400)).toBe(320);
    expect(columnsHeight(two, 100)).toBe(100);
  });
});

describe('columnCount', () => {
  it('fits two columns on a phone on its side', () => {
    expect(count('One')).toBe(1);
    expect(count('Two')).toBe(2);
    expect(count('Three')).toBe(2);
    expect(count('Auto')).toBe(2);
    expect(count('Two', { width: 480 })).toBe(1);
  });

  it('uses fewer columns for bigger text with Auto', () => {
    expect(count('Auto', { width: 1200 })).toBe(3);
    expect(count('Auto', { width: 1200, textSize: 21 })).toBe(2);
    expect(count('Auto', { width: 1200, textSize: 36 })).toBe(1);
    expect(count('Three', { width: 1200, textSize: 36 })).toBe(3);
  });

  it('only makes room for wide tablature with Auto', () => {
    expect(count('Auto', { longestLine: 40 })).toBe(2);
    expect(count('Auto', { longestLine: 70 })).toBe(1);
    expect(count('Two', { longestLine: 70 })).toBe(2);
  });
});

it('goes by the width for how many can be picked', () => {
  expect(mostColumns(100)).toBe(1);
  expect(mostColumns(400)).toBe(1); // phone upright
  expect(mostColumns(narrowestFor(2))).toBe(2);
  expect(mostColumns(768)).toBe(2); // tablet upright
  expect(mostColumns(narrowestFor(3))).toBe(3);
});

it('finds the longest line that has to line up', () => {
  expect(longestFixedLine(parseTabContent('[tab]A long line of {ch:G}lyrics that can wrap[/tab]').blocks)).toBe(0);
  expect(longestFixedLine(parseTabContent('[tab]e|--0--|\nB|--1--|  x2  [/tab]').blocks)).toBe(12);
});

it('finds the largest text that fits', () => {
  const size = largestTextSize((candidate) => candidate <= 17.3)!;
  expect(size).toBeLessThanOrEqual(17.3);
  expect(size).toBeGreaterThan(17.1);
  expect(largestTextSize(() => true)).toBe(FITTED_SIZES.biggest);
  expect(largestTextSize(() => false)).toBeNull();
  expect(largestTextSize((candidate) => candidate <= FITTED_SIZES.smallest)).toBeGreaterThanOrEqual(FITTED_SIZES.smallest);
});
