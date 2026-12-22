/** What touches on a tab mean: a pinch for the text size, or a swipe to another song of the playlist. */

/** How far from the screen's sides a swipe has to start, in px, to leave the edges to the system's Back gesture */
export const EDGE_PX = 40;
/** How far a finger moves, in px, before it's clear which way it's going */
const SLOP_PX = 10;
/** How much of the finger's way the tab follows where there's no song to go to */
const RESISTANCE = 0.2;

/** Whether a swipe can start at `x` on a screen `width` px wide. */
export const canSwipeFrom = (x: number, width: number): boolean => x >= EDGE_PX && x <= width - EDGE_PX;

/** What a finger that moved this far is doing, or null while it's too soon to tell. */
export function touchIntent(dx: number, dy: number): 'swipe' | 'scroll' | null {
  if (Math.hypot(dx, dy) < SLOP_PX) return null;
  return Math.abs(dx) > 2 * Math.abs(dy) ? 'swipe' : 'scroll';
}

/** How far the tab moves for a finger that moved `dx`: with it, or only a little if there's no song on that side. */
export const swipeOffset = (dx: number, hasSong: boolean): number => (hasSong ? dx : dx * RESISTANCE);

/** The text size in whole px for fingers now `ratio` times as far apart as when it was `size`, within the limits. */
export const pinchedSize = (size: number, ratio: number, min: number, max: number): number => Math.min(max, Math.max(min, Math.round(size * ratio)));
