/** How much of a tab is shown. Port of the app's `TabViewMode.kt` (keep both, and their tests, in step). */
import { isStaffLine } from './tablature';
import { linkify, type ContentBlock, type InlinePart } from './tabContent';
import { sectionName } from './tabFile';

/**
 * `Default` is everything in the tab, `LyricsOnly` the lyrics and section names, and `ChordMap` each section's name and
 * the chords it's played with. They're stored, and reported as a setting, by the app's names.
 */
export const TAB_VIEW_MODES = ['Default', 'LyricsOnly', 'ChordMap'] as const;
export type TabViewMode = (typeof TAB_VIEW_MODES)[number];

/** A chord as shown, and the one the tab has there if it's simplified */
interface ShownChord {
  chord: string;
  original?: string;
}

/** One line of a block */
interface ShownLine {
  /** The line as shown, without its inline chords */
  text: string;
  /** The chords on the line, in order */
  chords: ShownChord[];
  /** The line without chords and the room made for them */
  lyrics: string;
  /** Whether it's a section header, such as `[Chorus]` */
  isSection: boolean;
  /** Whether it's one string of tablature */
  isTablature: boolean;
  /** Whether there are words to sing (or a note about playing, which looks the same) */
  hasLyrics: boolean;
}

/** Two letters in a row, which chords' names and punctuation left on a line of chords don't have */
const WORD = /\p{L}{2,}/u;
/** What can be left on a line of chords that isn't lyrics: a repeat count, or no chord */
const PLAYING_MARK = /\b(?:x\s?\d+|\d+\s?x|N\.?C\b\.?)/gi;
/** Two spaces or more, which made room for chords */
const WIDE_SPACE = /[ \u00A0]{2,}/g;
/** The longest name, in characters, a section without one gets from its lyrics */
const MAX_LYRICS_NAME_LENGTH = 32;
/** Between the chords of two lines of the tab. Not a bar line, since tabs don't say where the bars are. */
const LINE_SEPARATOR = '· ';
/** A block with nothing to show, keeping the place of one that has nothing in this mode */
const EMPTY_BLOCK: ContentBlock = { tab: false, lines: [], spaceBefore: false };

/**
 * `blocks` as shown in `mode`: as many blocks, those with nothing left to show without lines, since casting counts on a
 * place in the tab having the same block index in every mode.
 */
export function blocksInMode(mode: TabViewMode, blocks: ContentBlock[]): ContentBlock[] {
  switch (mode) {
    case 'Default':
      return blocks;
    case 'LyricsOnly':
      return lyricsOnly(blocks);
    case 'ChordMap':
      return chordMap(blocks);
  }
}

/** The modes that leave something of `blocks` to show: a tab without lyrics has no `LyricsOnly`, and one without chords no `ChordMap` */
export function availableViewModes(blocks: readonly ContentBlock[]): TabViewMode[] {
  const lines = blocks.flatMap(shownLines);
  const available: Record<TabViewMode, boolean> = {
    Default: true,
    LyricsOnly: lines.some((line) => line.hasLyrics),
    ChordMap: lines.some((line) => line.chords.length > 0),
  };
  return TAB_VIEW_MODES.filter((mode) => available[mode]);
}

/** A block's lines, each with its chords */
function shownLines(block: ContentBlock): ShownLine[] {
  return block.tab
    ? block.lines.map(({ text, chords }) => shownLine(text, chords))
    : block.lines.map((parts) =>
        shownLine(
          parts.map((part) => (part.kind === 'chord' ? '' : part.text)).join(''),
          parts.filter((part) => part.kind === 'chord'),
        ),
      );
}

function shownLine(text: string, chords: readonly ShownChord[]): ShownLine {
  const lyrics = chords.length ? text.replace(WIDE_SPACE, ' ').trim() : text;
  const isSection = chords.length === 0 && sectionName(text) !== null;
  const isTablature = isStaffLine(text);
  return {
    text,
    chords: chords.map(({ chord, original }) => (original ? { chord, original } : { chord })),
    lyrics,
    isSection,
    isTablature,
    hasLyrics: !isSection && !isTablature && WORD.test(lyrics.replace(PLAYING_MARK, '')),
  };
}

/** `LyricsOnly`'s blocks */
function lyricsOnly(blocks: readonly ContentBlock[]): ContentBlock[] {
  let spacePending = false;
  return blocks.map((block) => {
    const lines = shownLines(block);
    const shown: ShownLine[] = [];
    for (const line of lines) {
      if (line.isTablature || (line.chords.length > 0 && !line.hasLyrics)) continue;
      // a line left out between two blank ones would leave both
      if (line.text.trim() === '' && (shown.at(-1)?.text ?? '').trim() === '') continue;
      shown.push(line);
    }
    while (shown.at(-1)?.text.trim() === '') shown.pop();

    const space = spacePending || block.spaceBefore;
    spacePending = shown.length === 0 && space;
    if (shown.length === 0) return EMPTY_BLOCK;
    // nothing taken out of it, so what's lined up in it still is
    if (block.tab && lines.length > 1 && shown.length === lines.length && lines.every((line) => line.chords.length === 0)) return { ...block, spaceBefore: space };
    return { tab: false, lines: shown.map((line) => linkify(line.lyrics)), spaceBefore: space || shown[0].isSection, tight: true };
  });
}

/** A section of the chord map */
interface MapSection {
  /** The index of the block the section starts in */
  block: number;
  /** The section's header as written, or null if it has none */
  header: string | null;
  /** The first line of lyrics, which stands for the name of a section that has none */
  firstLyrics: string | null;
  /** The chords of each line that has some, without a chord that's the same as the one before it on its line */
  chordLines: ShownChord[][];
}

/** `ChordMap`'s blocks: each section is in the block it starts in */
function chordMap(blocks: readonly ContentBlock[]): ContentBlock[] {
  const lines = blocks.map(shownLines);
  const hasHeaders = lines.some((block) => block.some((line) => line.isSection));
  const sections: MapSection[] = [];
  blocks.forEach((block, index) => {
    const start = (header: string | null) => sections.push({ block: index, header, firstLyrics: null, chordLines: [] });
    // without section headers, blank lines are what sets the sections apart
    let startsSection = sections.length === 0 || (!hasHeaders && block.spaceBefore);
    for (const line of lines[index]) {
      if (line.isSection) {
        start(line.text.trim());
        startsSection = false;
        continue;
      }
      if (line.text.trim() === '' && line.chords.length === 0) {
        if (!hasHeaders) startsSection = true;
        continue;
      }
      if (startsSection) start(null);
      startsSection = false;
      const section = sections[sections.length - 1];
      if (section.firstLyrics === null && line.hasLyrics) section.firstLyrics = line.lyrics;
      if (line.chords.length) section.chordLines.push(line.chords.filter(({ chord }, i) => chord !== line.chords[i - 1]?.chord));
    }
  });

  return blocks.map((_, index) => {
    const here = sections.filter((section) => section.block === index && (section.header !== null || section.chordLines.length > 0));
    if (here.length === 0) return EMPTY_BLOCK;
    return { tab: false, lines: here.flatMap((section, i) => [...(i > 0 ? [[]] : []), ...sectionLines(section)]), spaceBefore: true, tight: true };
  });
}

/** A section's name, then its chords on the next line */
function sectionLines(section: MapSection): InlinePart[][] {
  const name = section.header ?? (section.firstLyrics === null ? null : shortened(section.firstLyrics));
  const lines: InlinePart[][] = name === null ? [] : [[{ kind: 'text', text: name }]];
  if (section.chordLines.length === 0) return lines;
  const parts: InlinePart[] = [];
  const text = (shown: string) => parts.push({ kind: 'text', text: shown });
  foldRepeats(section.chordLines).forEach((group, i) => {
    if (i > 0) text(LINE_SEPARATOR);
    // without them, the count would seem to be only for the group's last line
    const brackets = group.count > 1 && group.lines.length > 1;
    if (brackets) text('( ');
    group.lines.forEach((line, j) => {
      if (j > 0) text(LINE_SEPARATOR);
      for (const chord of line) {
        parts.push({ kind: 'chord', ...chord });
        // room to tap each one, where the line can still wrap
        text('\u00A0 ');
      }
    });
    if (brackets) text(')');
    if (group.count > 1) text(`\u00A0×${group.count} `);
  });
  return [...lines, parts];
}

/** `lyrics`, cut after a word if it's too long for a name */
function shortened(lyrics: string): string {
  if (lyrics.length <= MAX_LYRICS_NAME_LENGTH) return lyrics;
  const cut = lyrics.slice(0, MAX_LYRICS_NAME_LENGTH);
  const space = cut.lastIndexOf(' ');
  return `${(space < 0 ? cut : cut.slice(0, space)).replace(/[,. ]+$/, '')}…`;
}

/** `lines` with those repeated right after themselves (one, or several together) only once, picking what shortens them the most from each line on */
function foldRepeats(lines: ShownChord[][]): { lines: ShownChord[][]; count: number }[] {
  const names = lines.map((line) => line.map(({ chord }) => chord).join(' '));
  const same = (a: number, b: number, length: number) => names.slice(a, a + length).every((name, i) => name === names[b + i]);
  const folded: { lines: ShownChord[][]; count: number }[] = [];
  let start = 0;
  while (start < lines.length) {
    let bestLength = 1;
    let bestCount = 1;
    for (let length = 1; length <= (lines.length - start) / 2; length++) {
      let count = 1;
      while (start + (count + 1) * length <= lines.length && same(start, start + count * length, length)) count++;
      if ((count - 1) * length > (bestCount - 1) * bestLength) {
        bestLength = length;
        bestCount = count;
      }
    }
    folded.push({ lines: lines.slice(start, start + bestLength), count: bestCount });
    start += bestLength * bestCount;
  }
  return folded;
}
