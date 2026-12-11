/**
 * Laying a tab out in columns on tablets, like a printed songbook: pages as tall as the screen,
 * each with side-by-side columns that read down the first, then the next. Ported from the app's
 * tab column layout, with the same rules and semantics.
 */
import { isTablatureLine } from './pageTurner';
import type { ContentBlock } from './tabContent';

/** The "Tab columns" setting. */
export type TabColumnsSetting = 'auto' | 'one' | 'two';

/** Width (CSS px) from which the Two setting shows two columns, and the viewport's shorter side from which the tab text is bigger. */
export const TABLET_MIN_WIDTH = 600;
/** Width (CSS px) from which Auto shows two columns (in landscape), and the chord diagrams move to a side rail. */
export const WIDE_MIN_WIDTH = 840;

/** Viewports shorter than this (CSS px; phones in landscape) always show one column and no chord rail. */
export const SHORT_MAX_HEIGHT = 480;

/** How many columns the tab is shown in, for the setting and the viewport's size. */
export function tabColumnCount(setting: TabColumnsSetting, width: number, height: number): 1 | 2 {
  if (height < SHORT_MAX_HEIGHT) return 1;
  switch (setting) {
    case 'one':
      return 1;
    case 'two':
      return width >= TABLET_MIN_WIDTH ? 2 : 1;
    case 'auto':
      return width >= WIDE_MIN_WIDTH && width > height ? 2 : 1;
  }
}

/** Whether the chord diagrams are shown in a rail at the side instead of a strip above the tab. */
export function showChordRail(columns: number, width: number, height: number): boolean {
  return columns >= 2 || (width >= WIDE_MIN_WIDTH && height >= SHORT_MAX_HEIGHT);
}

/** How much bigger the default tab text is on tablets (the viewport's shorter side >= 600 px). */
export const TABLET_TEXT_SCALE = 1.3;

/** The default tab text size for the viewport, when the tab has no size of its own. */
export function defaultFontSize(phoneDefault: number, width: number, height: number): number {
  return Math.min(width, height) >= TABLET_MIN_WIDTH ? Math.round(phoneDefault * TABLET_TEXT_SCALE) : phoneDefault;
}

/** Blocks `start` (inclusive) to `end` (exclusive). */
export interface BlockRange {
  start: number;
  end: number;
}

/**
 * Splits blocks of the given heights into columns of at most `columnHeight`, never splitting a
 * block, and groups the columns into pages of `columns` columns. A block taller than a column gets
 * a column of its own. A heading (`keepWithNext`) isn't left alone at the bottom of a column: it
 * moves to the next column with the block after it.
 */
export function paginate(
  heights: number[],
  columnHeight: number,
  columns: number,
  keepWithNext: (index: number) => boolean = () => false,
): BlockRange[][] {
  if (heights.length === 0) return [];
  if (columnHeight <= 0 || columns < 1) return [[{ start: 0, end: heights.length }]];
  const allColumns: BlockRange[] = [];
  let start = 0;
  let used = 0;
  let i = 0;
  while (i < heights.length) {
    const height = heights[i];
    const doesntFit = used + height > columnHeight;
    const headingAlone = keepWithNext(i) && i + 1 < heights.length && used + height + heights[i + 1] > columnHeight;
    if (i > start && (doesntFit || headingAlone)) {
      allColumns.push({ start, end: i });
      start = i;
      used = 0;
      continue;
    }
    used += height;
    i++;
  }
  allColumns.push({ start, end: heights.length });
  const pages: BlockRange[][] = [];
  for (let c = 0; c < allColumns.length; c += columns) pages.push(allColumns.slice(c, c + columns));
  return pages;
}

const MAX_HEADING_LENGTH = 40;

/** Whether a block is a heading like "[Verse 1]" or "Chorus:", kept in the same column as the block after it. */
export function isHeading(block: ContentBlock): boolean {
  if (block.tab || block.lines.length !== 1) return false;
  const text = block.lines[0]
    .map((part) => (part.kind === 'chord' ? part.chord : part.text))
    .join('')
    .trim();
  return text.length > 0 && text.length <= MAX_HEADING_LENGTH && !text.includes('\n') && !isTablatureLine(text);
}

/**
 * Where a page turner press scrolls to in column mode: the top of the next page going forward, or
 * of the previous one going back, or null if there's none (past the last page, or before the first).
 *
 * @param pageTops Where the window scrolls to show each page from its top, in order
 * @param slop How far (px) the scroll position can be from a page's top and still count as at it
 */
export function pageTurnTarget(pageTops: number[], scrollOffset: number, direction: 'forward' | 'back', slop = 8): number | null {
  if (direction === 'forward') return pageTops.find((top) => top > scrollOffset + slop) ?? null;
  for (let i = pageTops.length - 1; i >= 0; i--) if (pageTops[i] < scrollOffset - slop) return pageTops[i];
  return null;
}
