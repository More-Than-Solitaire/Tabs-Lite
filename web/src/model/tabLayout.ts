/**
 * How the tab page adapts to the screen: bigger text on tablets, and pinned chord diagrams in a
 * rail at the side in landscape. Same rules as the app.
 */

/** The viewport's shorter side (CSS px) from which it's a tablet: bigger text and a two-wide chord rail. */
export const TABLET_MIN_SIZE = 600;

/** How much bigger the default tab text is on tablets. */
export const TABLET_TEXT_SCALE = 1.3;

/** The default tab text size for the viewport, when the tab has no size of its own. */
export function defaultFontSize(phoneDefault: number, width: number, height: number): number {
  return Math.min(width, height) >= TABLET_MIN_SIZE ? Math.round(phoneDefault * TABLET_TEXT_SCALE) : phoneDefault;
}

/**
 * How many chord diagrams wide the pinned chords' rail at the right of the tab is: none in portrait
 * (they're a row above the tab), two on landscape tablets, one on landscape phones.
 */
export function chordRailWidth(width: number, height: number): 0 | 1 | 2 {
  if (width <= height) return 0;
  return Math.min(width, height) >= TABLET_MIN_SIZE ? 2 : 1;
}
