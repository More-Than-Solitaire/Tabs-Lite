/**
 * How the tab page adapts to the screen: bigger text on tablets, and pinned chord diagrams in a
 * rail at the side in landscape. Same rules as the app.
 */
import type { ContentBlock } from './tabContent';

/** The viewport's shorter side (CSS px) from which it's a tablet: bigger text and a two-wide chord rail. */
export const TABLET_MIN_SIZE = 600;

/** How much bigger the default tab text is on tablets. */
export const TABLET_TEXT_SCALE = 1.3;

/** The default tab text size for the viewport, when the tab has no size of its own. */
export function defaultFontSize(phoneDefault: number, width: number, height: number): number {
  return Math.min(width, height) >= TABLET_MIN_SIZE ? Math.round(phoneDefault * TABLET_TEXT_SCALE) : phoneDefault;
}

/** Whether the viewport is landscape, which remembers whether chords are pinned apart from portrait. Same rule as the app. */
export function isLandscape(width: number, height: number): boolean {
  return width > height;
}

/**
 * The most chord diagrams wide the pinned chords' rail at the right of the tab can be until the
 * user chooses its width: none in portrait (they're a row above the tab), two on landscape tablets,
 * one on landscape phones.
 */
export function chordRailWidth(width: number, height: number): 0 | 1 | 2 {
  if (!isLandscape(width, height)) return 0;
  return Math.min(width, height) >= TABLET_MIN_SIZE ? 2 : 1;
}

/**
 * How many chord diagrams wide the rail is until the user chooses its width: one if the chords fit in one column of `oneColumnHeight`
 * in `availableHeight`, or else up to `maxColumns`, so a tablet shows them all without scrolling
 * where it can. Same rule as the app's `TabPageLayout.chordRailColumns`.
 */
export function chordRailColumns(maxColumns: number, oneColumnHeight: number, availableHeight: number): number {
  return oneColumnHeight > availableHeight ? Math.max(1, maxColumns) : 1;
}

/**
 * The most chord diagrams wide the user can make the rail: as many as fit in `availableWidth` (each
 * `chordWidth` wide, `gap` apart), but no more than the tab's `chordCount`, and at least one.
 */
export function widestChordRail(availableWidth: number, chordWidth: number, gap: number, chordCount: number): number {
  return Math.max(1, Math.min(chordCount, Math.floor((availableWidth + gap) / (chordWidth + gap))));
}

/**
 * How many chord diagrams wide the rail becomes when its edge is dragged `distance` outwards
 * (negative makes it narrower) from `startColumns`: the nearest whole number of chords, each
 * `columnWidth` including the space between them, up to `widest`. 0 means dragged shut, which unpins the chords.
 */
export function draggedChordRailColumns(startColumns: number, distance: number, columnWidth: number, widest: number): number {
  return Math.max(0, Math.min(Math.max(1, widest), Math.round(startColumns + distance / columnWidth)));
}

/**
 * The most rows the user can make the chords pinned above the tab: as many as fit in `availableHeight`, but no more than
 * the tab's `chordCount`, and at least one.
 */
export function tallestPinnedChords(availableHeight: number, rowHeight: number, gap: number, chordCount: number): number {
  return widestChordRail(availableHeight, rowHeight, gap, chordCount);
}

/** How many chords go across each of `rows` rows, so only the last row can have fewer */
export function pinnedChordsPerRow(rows: number, chordCount: number): number {
  return Math.max(1, Math.ceil(chordCount / Math.max(1, rows)));
}

/** Like [draggedChordRailColumns], for the rows of the chords pinned above the tab: `distance` is downwards */
export function draggedPinnedChordRows(startRows: number, distance: number, rowHeight: number, tallest: number): number {
  return draggedChordRailColumns(startRows, distance, rowHeight, tallest);
}

/** A phone's layout: `bar` upright, with controls at the bottom; `rail` on its side, with navigation at the left */
export type PhoneLayout = 'bar' | 'rail';

/** The media queries of the phone layouts. The stylesheet repeats them, so change both. */
export const PHONE_QUERIES: Record<PhoneLayout, string> = {
  bar: '(max-width: 599.98px)',
  // only touch screens: a computer's window can be this short too
  rail: '(min-width: 600px) and (max-height: 499.98px) and (pointer: coarse)',
};

/** Where the installed app is on a tablet, and gets navigation at the left; phones have layouts of their own */
export const TABLET_APP_QUERY = '(min-width: 600px) and (min-height: 500px) and (pointer: coarse)';

/** Whether the viewport is a tablet's, for the styles that follow the rules above. */
export function isTablet(width: number, height: number): boolean {
  return Math.min(width, height) >= TABLET_MIN_SIZE;
}

/**
 * The line height of tab text, as a multiple of its font size. A row with chords is about twice as
 * high, for the chords above it. The stylesheet takes it from `--tab-line-height`.
 */
export const TAB_LINE_HEIGHT = 1.4;

/** Heights in the tab's text sizes, as the stylesheet has them: the gap between blocks, the one before a `tight` one, the one after a blank line, a line, a blank line, and the chords over a line */
const NORMAL_SPACING = { gap: 0.75, tight: 0, spaceBefore: 2, line: TAB_LINE_HEIGHT, blank: TAB_LINE_HEIGHT, chords: TAB_LINE_HEIGHT };
/** `NORMAL_SPACING` with compact spacing */
const COMPACT_SPACING = { gap: 0.375, tight: 0, spaceBefore: 1, line: 1.25, blank: 0.625, chords: 0.75 };

/** How tall a line of lyrics with its chords is, with the gap before it, in the tab's text sizes */
export function chordLineHeight(compact: boolean): number {
  const { line, chords } = compact ? COMPACT_SPACING : NORMAL_SPACING;
  return line + chords;
}

/** The least `heightRatio`, so autoscroll never all but stops */
const MIN_HEIGHT_RATIO = 0.1;

/**
 * About how tall `shown`, the tab's `blocks` in the view mode picked, are next to all of them with normal spacing, from
 * 0.1 to 1, so autoscroll can take as long for either
 */
export function heightRatio(shown: readonly ContentBlock[], blocks: readonly ContentBlock[], compact: boolean): number {
  const height = (of: readonly ContentBlock[], spacing: typeof NORMAL_SPACING) => {
    let sum = 0;
    of.forEach((block, i) => {
      if (block.lines.length === 0) return;
      if (i > 0) sum += block.spaceBefore ? spacing.spaceBefore : block.tight ? spacing.tight : spacing.gap;
      if (block.tab) for (const line of block.lines) sum += spacing.line + (line.chords.length > 0 ? spacing.chords : 0);
      else for (const parts of block.lines) sum += parts.every((part) => part.kind === 'text' && part.text.trim() === '') ? spacing.blank : spacing.line;
    });
    return sum;
  };
  const whole = height(blocks, NORMAL_SPACING);
  return whole > 0 ? Math.min(1, Math.max(MIN_HEIGHT_RATIO, height(shown, compact ? COMPACT_SPACING : NORMAL_SPACING) / whole)) : 1;
}
