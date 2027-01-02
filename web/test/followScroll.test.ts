import { expect, it } from 'vitest';
import { chordSequence, withEvents } from '../src/model/chordSequence';
import { easeMove, hiddenPlaces, lastChordAbove, moveMs, readingChord, readingLine } from '../src/model/followScroll';
import { toLyricUnits, parseTabContent } from '../src/model/tabContent';
import { sliceTabLine } from '../src/model/staffWrap';
import { blocksInMode } from '../src/model/tabViewMode';

/** Two chords on the line at 100 px, one at 200 px */
const places = [
  { index: 0, top: 100, bottom: 120 },
  { index: 1, top: 100, bottom: 120 },
  { index: 2, top: 200, bottom: 220 },
];

it('keeps the chord being played below the pinned chords', () => {
  expect(readingLine(0, 800)).toBe(240);
  expect(readingLine(100, 800)).toBe(310);
});

it('reads from the start of the line at the reading line', () => {
  expect(readingChord(places, 150)).toBe(0);
  // as the page is left once it has moved there, a few px off
  expect(readingChord(places, 190)).toBe(2);
  expect(readingChord(places, 900)).toBe(2);
  // the song is further down the page
  expect(readingChord(places, 10)).toBe(0);
  expect(readingChord([], 150)).toBeNull();
});

it('finds the last chord that shows whole, in any column', () => {
  expect(lastChordAbove(places, 210)).toBe(1);
  expect(lastChordAbove([...places].reverse(), 220)).toBe(2);
  expect(lastChordAbove(places, 50)).toBeNull();
});

it('glides to a chord off the screen at a pace to follow', () => {
  expect(moveMs(300, 800, true)).toBe(600);
  expect(moveMs(-1200, 800, false)).toBe(900);
  expect(moveMs(40_000, 800, false)).toBe(1500);
});

it('eases from a start to an end', () => {
  expect([easeMove(-1), easeMove(0), easeMove(1), easeMove(2)]).toEqual([0, 0, 1, 1]);
  // Android's FastOutSlowInEasing is well over half way by then
  expect(easeMove(0.5)).toBeCloseTo(0.776, 2);
});

const content = '{ch:N.C.} {ch:C} {ch:G}\n[tab]{ch:Am}Hello {ch:F}there\nwithout any[/tab]\n[tab]{ch:C}again[/tab]';

it('spreads the chords down their blocks where only the lyrics show', () => {
  const { blocks } = parseTabContent(content);
  const sequence = chordSequence(blocks);
  // the view modes keep one block per block, so the chords' block indexes hold
  expect(blocksInMode('LyricsOnly', blocks)).toHaveLength(blocks.length);
  const shown = blocks.map((_, i) => ({ top: i * 100, bottom: i * 100 + 80 }));
  const spread = hiddenPlaces(sequence, shown);
  expect(spread.map(({ index }) => index)).toEqual([0, 1, 2, 3, 4]);
  expect(spread[3].top - spread[2].top).toBe(40);
  expect(hiddenPlaces(sequence, [])).toEqual([]);
});

it('marks each chord with its place in the sequence, also once lines are cut to fit', () => {
  const { blocks } = parseTabContent(content);
  const sequence = chordSequence(blocks);
  const marked = withEvents(blocks, sequence);
  const found = marked.flatMap((block) =>
    block.tab
      ? block.lines.flatMap((line) => line.chords.map(({ chord, event }) => [chord, event]))
      : block.lines.flat().flatMap((part) => (part.kind === 'chord' ? [[part.chord, part.event]] : [])),
  );
  // N.C. can't be followed
  expect(found).toEqual([['N.C.', undefined], ['C', 0], ['G', 1], ['Am', 2], ['F', 3], ['C', 4]]);
  const line = marked.flatMap((block) => (block.tab ? block.lines : []))[0];
  expect(sliceTabLine(line, { start: 3, end: 20 }).chords.map(({ event }) => event)).toEqual([3]);
  expect(toLyricUnits(line).flatMap((unit) => ('chords' in unit ? unit.chords.map(({ event }) => event) : []))).toEqual([2, 3]);
});
