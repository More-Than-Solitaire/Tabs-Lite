// The speeds are ported from the app's `AutoscrollSpeed.kt` (keep them in step).

/** The autoscroll slider's starting position, 0 to 1, as in the app's settings */
export const DEFAULT_AUTOSCROLL_SPEED = 0.5;
/** Pixels per dp the app's autoscroll delays were tuned on: a delay is per 1/2.75 dp on every screen */
const AUTOSCROLL_REFERENCE_PX_PER_DP = 2.75;
/** Delay between autoscrolls of one reference pixel at the top of the slider, in ms */
const MIN_AUTOSCROLL_DELAY_MS = 1.8;
/** That delay with the slider in the middle (the default speed), in ms */
const MIDDLE_AUTOSCROLL_DELAY_MS = 17.2;
/** That delay just above the bottom of the slider, in ms */
const MAX_AUTOSCROLL_DELAY_MS = 78.5;
/** Chosen so the middle of the slider gives `MIDDLE_AUTOSCROLL_DELAY_MS` */
const AUTOSCROLL_CURVE_EXPONENT = Math.log2((MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) / (MIDDLE_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS));

/** How fast autoscroll moves, in CSS px per second, for the slider at `slider` (0 to 1) with `pxPerDp`; 0 at the bottom, which pauses it */
export function autoscrollPxPerSecond(slider: number, pxPerDp = 1): number {
  if (slider <= 0) return 0;
  const delayMs = MIN_AUTOSCROLL_DELAY_MS + (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * (1 - Math.min(1, slider)) ** AUTOSCROLL_CURVE_EXPONENT;
  return (1000 / delayMs) * (pxPerDp / AUTOSCROLL_REFERENCE_PX_PER_DP);
}

/** Speed steps along the whole slider; the curve makes a tenth of it over 50% faster from the middle, too much for fine adjustments */
const SPEED_STEPS = 50;

/** The slider position a step `faster` or slower than `slider`, on multiples of 0.02 from 0 to 1 */
export function autoscrollSpeedStep(slider: number, faster: boolean): number {
  return Math.min(SPEED_STEPS, Math.max(0, Math.round(slider * SPEED_STEPS) + (faster ? 1 : -1))) / SPEED_STEPS;
}

/** The slider position, to two decimals, whose speed is nearest `pxPerSecond` (CSS px per second, above 0) */
export function autoscrollSliderFor(pxPerSecond: number): number {
  const delayMs = 1000 / (pxPerSecond * AUTOSCROLL_REFERENCE_PX_PER_DP);
  const part = (delayMs - MIN_AUTOSCROLL_DELAY_MS) / (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS);
  const slider = 1 - Math.min(1, Math.max(0, part)) ** (1 / AUTOSCROLL_CURVE_EXPONENT);
  // not 0, which doesn't move
  return Math.max(0.01, Math.round(slider * 100) / 100);
}

/** The longest pause between frames autoscroll makes up for, in ms: after a longer one (another browser tab) it carries on from where it was */
export const MAX_FRAME_MS = 100;

/** How long the page has to be still after a finger leaves it before autoscroll carries on, in ms: longer than the gap between a fling's scroll events */
export const SETTLE_MS = 150;

/** Whether the user is scrolling by hand, which autoscroll waits for: from a finger going down until the page stops moving after it. */
export class HandScroll {
  private fingers = 0;
  /** When it's over, unless the page moves again first */
  private endsAt = -Infinity;

  /** `fingers` are now on the page. */
  touched(fingers: number, now: number): void {
    if (this.fingers > 0 && fingers === 0) this.endsAt = now + SETTLE_MS;
    this.fingers = fingers;
  }

  /** The page moved. While autoscrolling that's autoscroll itself, so it only counts in a scroll already under way. */
  scrolled(now: number): void {
    if (this.isActive(now)) this.endsAt = now + SETTLE_MS;
  }

  isActive(now: number): boolean {
    return this.fingers > 0 || now < this.endsAt;
  }
}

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
