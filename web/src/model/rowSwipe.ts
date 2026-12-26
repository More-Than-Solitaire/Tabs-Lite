/** Swiping a row of a list to the left, to remove it. */

/** How far a row stays open to show its Remove button, in CSS px: the button's width (style.css: `.swipe-remove`) */
export const OPEN_PX = 88;
/** The part of its width a row has to be swiped to be removed at once */
const REMOVE_FRACTION = 0.55;
/** The least a row has to be moved to stay open, in px */
const OPEN_FROM_PX = 40;
/** How fast a flick is, in px per ms, and the least it has to move */
const FLICK_SPEED = 0.4;
const FLICK_FROM_PX = 16;

/** What a row does when it's let go `distance` px to the left of its place, moving left at `speed` px per ms (negative: back to the right). */
export function rowRelease(distance: number, speed: number, width: number): 'remove' | 'open' | 'close' {
  if (speed < -FLICK_SPEED) return 'close';
  if (distance > width * REMOVE_FRACTION) return 'remove';
  return distance > OPEN_FROM_PX || (distance > FLICK_FROM_PX && speed > FLICK_SPEED) ? 'open' : 'close';
}
