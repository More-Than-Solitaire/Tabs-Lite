/** The longest pause between frames autoscroll makes up for, in ms: after a longer one (another browser tab) it carries on from where it was */
export const MAX_FRAME_MS = 100;

/** One frame of autoscroll */
export interface AutoscrollStep {
  /** Whole CSS px to scroll the page by */
  scroll: number;
  /** The distance not scrolled yet, 0 to 1 CSS px, to pass to the next frame */
  carry: number;
  /** How far to draw the content above where it's scrolled to, in CSS px: `carry` in whole device pixels, so text stays sharp */
  offset: number;
}

/**
 * How far to move after `elapsedMs` at `speed` (CSS px per second). Browsers may round scroll positions to whole CSS
 * px, which is visibly jerky at reading speed, so the rest is drawn as an offset. `pixelRatio` is device px per CSS px.
 */
export function autoscrollStep(carry: number, elapsedMs: number, speed: number, pixelRatio: number): AutoscrollStep {
  const distance = carry + (elapsedMs / 1000) * speed;
  const scroll = Math.floor(distance);
  const rest = distance - scroll;
  return { scroll, carry: rest, offset: Math.floor(rest * pixelRatio) / pixelRatio };
}
