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

/** How far outside a chord a tap still opens it, in px: a chord is only as big as its name, and fingers land a little low */
const CHORD_REACH = { side: 16, above: 8, below: 12 };

/** The index of the chord a tap at `x`, `y` is for, the nearest of those within reach, or -1 if there's none. */
export function chordTapped(x: number, y: number, chords: readonly { left: number; top: number; right: number; bottom: number }[]): number {
  let nearest = -1;
  let least = Infinity;
  chords.forEach(({ left, top, right, bottom }, i) => {
    const dx = Math.max(left - x, 0, x - right);
    const dy = Math.max(top - y, 0, y - bottom);
    const distance = Math.hypot(dx, dy);
    if (dx > CHORD_REACH.side || dy > (y < top ? CHORD_REACH.above : CHORD_REACH.below) || distance >= least) return;
    nearest = i;
    least = distance;
  });
  return nearest;
}

/** How far the tab moves for a finger that moved `dx`: with it, or only a little if there's no song on that side. */
export const swipeOffset = (dx: number, hasSong: boolean): number => (hasSong ? dx : dx * RESISTANCE);

/** The text size in whole px for fingers now `ratio` times as far apart as when it was `size`, within the limits. */
export const pinchedSize = (size: number, ratio: number, min: number, max: number): number => Math.min(max, Math.max(min, Math.round(size * ratio)));
