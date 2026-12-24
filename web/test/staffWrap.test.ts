import { describe, expect, it } from 'vitest';
import { findStaves, plainText, sliceTabLine, staffRows } from '../src/model/staffWrap';

const cut = (texts: string[], columns: number) => staffRows(texts, columns).map(({ start, end }) => texts.map((t) => t.slice(start, end)));

describe('staffRows', () => {
  it('goes on to a chord written past the end of the strings', () => {
    const strings = ['e|--0--|--1--|', 'B|--1--|--1--|'];
    expect(staffRows(strings, 10, 18)).toEqual([
      { start: 0, end: 8 },
      { start: 8, end: 18 },
    ]);
    // a staff that fits is still one row
    expect(staffRows(strings, 20, 18)).toHaveLength(1);
  });
});

describe('findStaves', () => {
  it('finds each run of strings, leaving out headings and lyrics', () => {
    const lines = ['[Intro]', 'e|--0--|', 'B|--1--|', '', 'So close no matter how far', 'e|--0--|', 'B|--1--|'];
    expect(findStaves(lines)).toEqual([
      { start: 1, end: 3 },
      { start: 5, end: 7 },
    ]);
  });

  it('includes the lines written over and under the columns', () => {
    expect(findStaves(['Riff', '      NH----|', 'e|--12--|', 'B|--12--|', '  1 & 2 &'])).toEqual([{ start: 1, end: 5 }]);
  });

  it('gives a chord row between two staves to the one below it', () => {
    const lines = ['e|--0--|', 'B|--1--|', ' ', 'e|--0--|', 'B|--1--|'];
    expect(findStaves(lines, (i) => i === 2)).toEqual([
      { start: 0, end: 2 },
      { start: 2, end: 5 },
    ]);
  });

  it('keeps strings with a note after them in the staff', () => {
    expect(findStaves(['e|--0--| let ring', 'B|--1--|'])).toEqual([{ start: 0, end: 2 }]);
  });

  it('counts a string with no bar after its name', () => {
    expect(findStaves(['e--0---|', 'B|-1---|', 'G|-0---|'])).toEqual([{ start: 0, end: 3 }]);
  });

  it('counts a string of held notes, with few dashes', () => {
    expect(findStaves(['e|------|', 'B|-8~~~~|', 'G|-9~~~~|'])).toEqual([{ start: 0, end: 3 }]);
  });

  it('leaves a single line alone', () => {
    expect(findStaves(['e|--0--|', 'lyrics'])).toEqual([]);
  });
});

describe('staffRows', () => {
  it('keeps a staff that fits in one row', () => {
    expect(staffRows(['e|--0--|', 'B|--1--|'], 8)).toEqual([{ start: 0, end: 8 }]);
  });

  it('cuts every string after the last bar line that fits', () => {
    expect(cut(['e|--0--|--1--|--2--|', 'B|--1--|--3--|--4--|'], 16)).toEqual([
      ['e|--0--|--1--|', 'B|--1--|--3--|'],
      ['--2--|', '--4--|'],
    ]);
  });

  it('cuts a bar wider than the screen without splitting a fret', () => {
    const texts = ['e|-----12----5h7--|', 'B|----------------|'];
    const rows = cut(texts, 8);
    expect(rows[0]).toEqual(['e|-----', 'B|-----']);
    expect(rows.map((r) => r[0]).join('')).toBe(texts[0]);
    expect(rows.every((r) => r[0].length <= 8)).toBe(true);
  });

  it('keeps a repeat bar together', () => {
    expect(cut(['e|--0--||:-1-|', 'B|--0--||:-1-|'], 9)[0][0]).not.toMatch(/\|\|$/);
  });

  it('always moves on, even with nowhere good to cut', () => {
    expect(staffRows(['e|1234567890--', 'B|1234567890--'], 4).every((r) => r.end > r.start)).toBe(true);
    expect(staffRows(['e|--0--|', 'B|--1--|'], 0).at(-1)?.end).toBe(8);
  });
});

it('sliceTabLine keeps each chord over its column', () => {
  const line = { text: 'e|--0--|--1--|', chords: [{ column: 4, chord: 'Em' }, { column: 10, chord: 'G' }] };
  expect(sliceTabLine(line, { start: 8, end: 14 })).toEqual({ text: '--1--|', chords: [{ column: 2, chord: 'G' }] });
});

it('plainText is null for lines with chords or links', () => {
  expect(plainText([{ kind: 'text', text: 'e|--' }, { kind: 'text', text: '0--|' }])).toBe('e|--0--|');
  expect(plainText([{ kind: 'chord', chord: 'Em' }])).toBeNull();
});
