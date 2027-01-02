/**
 * Showing a song in columns beside each other, and the biggest text at which all of it fits on the screen. Ports of the app's
 * `SongColumnsLayout.kt` and `TabPageLayout.largestTextSize`, with their tests in test/songColumns.test.ts. Sizes are in CSS px.
 */
import type { ContentBlock } from './tabContent';

/** How many columns songs are shown in where there's room for them, with the app's names; `Auto` is as many as suit the song */
export const SONG_COLUMNS = ['One', 'Two', 'Three', 'Auto'] as const;
export type SongColumns = (typeof SONG_COLUMNS)[number];

/** The most columns each choice gives */
export const MOST_COLUMNS: Record<SongColumns, number> = { One: 1, Two: 2, Three: 3, Auto: 3 };

/** The narrowest a column gets */
const MIN_WIDTH = 296;
/** The room between columns; the stylesheet takes it from `--column-gap` */
export const COLUMN_GAP = 16;
/** The narrowest column `Auto` picks, in text sizes: about a line of lyrics */
const AUTO_WIDTH_IN_TEXT_SIZES = 20;
/** How wide a character of a monospace font is, in text sizes */
const MONOSPACE_CHARACTER_WIDTH = 0.6;
/** How much of the user's text size `Auto` lets tablature need to shrink to */
const AUTO_MIN_TABLATURE_SCALE = 0.75;

/** How many columns at least `narrowest` wide fit in `width`, with gaps between them */
const columnsThatFit = (width: number, narrowest: number) => Math.floor((width + COLUMN_GAP) / (narrowest + COLUMN_GAP));

/** The width `count` columns need */
export const narrowestFor = (count: number): number => count * (MIN_WIDTH + COLUMN_GAP) - COLUMN_GAP;

/** The most columns the user can pick in `width`, however big the text is; at least 1 */
export const mostColumns = (width: number): number => Math.max(1, columnsThatFit(width, MIN_WIDTH));

/**
 * How many columns fit in `width` for `chosen`, with text `textSize` big and `longestFixedLine` characters in the longest line of
 * tablature (0 if there's none), which only `Auto` makes room for
 */
export function columnCount(chosen: SongColumns, width: number, textSize: number, longestFixedLine: number): number {
  const narrowest =
    chosen === 'Auto'
      ? Math.max(MIN_WIDTH, AUTO_WIDTH_IN_TEXT_SIZES * textSize, longestFixedLine * MONOSPACE_CHARACTER_WIDTH * AUTO_MIN_TABLATURE_SCALE * textSize)
      : MIN_WIDTH;
  return Math.min(MOST_COLUMNS[chosen], Math.max(1, columnsThatFit(width, narrowest)));
}

/** How many characters the longest line whose columns must line up has, or 0 if there's none */
export function longestFixedLine(blocks: readonly ContentBlock[]): number {
  let longest = 0;
  for (const block of blocks) {
    if (block.tab && block.lines.length > 1) for (const { text } of block.lines) longest = Math.max(longest, text.trimEnd().length);
  }
  return longest;
}

/** The part of the screen a song has: `width`, and from `top`, under what sticks there, to `bottom` */
export interface SongRoom {
  width: number;
  top: number;
  bottom: number;
}

/**
 * Where a song's columns are. The song is one strip that scrolls: each column shows the part of it after the one before, from
 * `overlap` earlier, so a line cut at the end of a column is whole at the start of the next.
 */
export interface SongColumnsLayout {
  /** At least 1 */
  count: number;
  /** How wide each is */
  width: number;
  /** How much further down the strip each column is than the one before, once the song fills the screen */
  stride: number;
  overlap: number;
  /** How much of the strip can be read at once: a song this tall fits on the page */
  readableHeight: number;
}

/** The columns in `room`, for text `textSize` big, whose lines with chords are `lineHeight` text sizes tall. They're counted for text `countedTextSize` big. */
export function songColumnsLayout(
  chosen: SongColumns,
  room: SongRoom,
  textSize: number,
  lineHeight: number,
  longestLine: number,
  countedTextSize = textSize,
): SongColumnsLayout {
  const overlap = Math.ceil(lineHeight * textSize);
  const height = room.bottom - room.top;
  // text so big that a column is only a line or two would barely move on from one column to the next
  const count = height < overlap * 3 ? 1 : columnCount(chosen, room.width, countedTextSize, longestLine);
  const stride = height - overlap;
  return { count, width: (room.width - COLUMN_GAP * (count - 1)) / count, stride, overlap, readableHeight: (count - 1) * stride + height };
}

/** How tall the columns are on the page for a song `songHeight` tall: scrolled to their end, the last column ends with the song. */
export function columnsHeight({ count, stride, overlap }: SongColumnsLayout, songHeight: number): number {
  return Math.max(songHeight - (count - 1) * stride, Math.min(songHeight, stride + overlap));
}

/** The smallest and biggest text a song is fitted to the page with, as in the app */
export const FITTED_SIZES = { smallest: 6, biggest: 42 };
/** How much smaller each size `largestTextSize` tries first is than the one before */
const FIT_STEP = 1.12;
/** How many times it then halves the step, which gets within 1% */
const FIT_HALVINGS = 4;

/** The biggest text size at which the song `fits` on the page, or null if it doesn't even at the smallest. */
export function largestTextSize(fits: (size: number) => boolean): number | null {
  const { smallest, biggest } = FITTED_SIZES;
  let tooBig = biggest;
  if (fits(tooBig)) return tooBig;
  while (tooBig > smallest) {
    let size = Math.max(smallest, tooBig / FIT_STEP);
    if (fits(size)) {
      for (let i = 0; i < FIT_HALVINGS; i++) {
        const between = (size + tooBig) / 2;
        if (fits(between)) size = between;
        else tooBig = between;
      }
      return size;
    }
    tooBig = size;
  }
  return null;
}
