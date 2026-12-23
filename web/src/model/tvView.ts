/**
 * How the TV page (`/cast`) shows a tab the way the Android TV app does: its units, text sizes and autoscroll
 * speeds, ported from the app's `AutoscrollSpeed.kt` and `TabViewModel.kt` (keep them in step).
 */
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL, QUALITIES, type ChordCustomization, type ChordQuality } from './chordSimplify';

/** The height of a 1080p TV screen in dp (Android TVs are xhdpi), which the phone's sp sizes are meant for */
const TV_HEIGHT_DP = 540;
/** The text size a tab starts at on the TV, in sp: the app's default on a screen narrower than a tablet's 600 dp */
export const DEFAULT_TV_FONT_SIZE_SP = 16;
/** The smallest text size Zoom goes to, in sp, as in the app */
export const MIN_FONT_SIZE_SP = 6;
/** The largest text size Zoom goes to, in sp, as in the app */
export const MAX_FONT_SIZE_SP = 42;
/** The autoscroll slider's starting position, 0 to 1, as in the app's settings */
export const DEFAULT_AUTOSCROLL_SPEED = 0.5;
/** The simplify level a Simplify command without one starts at, as in the app */
export const SIMPLIFY_START_LEVEL = 1;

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

/** CSS px per dp (and per sp) for a window `windowHeight` CSS px tall, treating it as a TV screen, which is landscape */
export function pxPerDp(windowHeight: number): number {
  return Math.max(1, windowHeight / TV_HEIGHT_DP);
}

/** How fast autoscroll moves, in CSS px per second, for the slider at `slider` (0 to 1) with `pxPerDpValue`; 0 at the bottom, which pauses it */
export function autoscrollPxPerSecond(slider: number, pxPerDpValue: number): number {
  if (slider <= 0) return 0;
  const delayMs = MIN_AUTOSCROLL_DELAY_MS + (MAX_AUTOSCROLL_DELAY_MS - MIN_AUTOSCROLL_DELAY_MS) * (1 - Math.min(1, slider)) ** AUTOSCROLL_CURVE_EXPONENT;
  return (1000 / delayMs) * (pxPerDpValue / AUTOSCROLL_REFERENCE_PX_PER_DP);
}

/** `fontSizeSp` kept to the sizes the app allows */
export function clampFontSize(fontSizeSp: number): number {
  return Math.min(MAX_FONT_SIZE_SP, Math.max(MIN_FONT_SIZE_SP, fontSizeSp));
}

/** How chords are simplified on the TV: the slider level and the phone's changes to it, or null to show them as written */
export interface TvSimplify {
  level: number;
  customization: ChordCustomization | null;
}

/** What a Simplify command (or OpenTab's simplify fields) asks for */
export function simplifyFromCommand(enabled: boolean, level: number | undefined, customization: string | undefined): TvSimplify | null {
  if (!enabled) return null;
  return { level: Math.min(ORIGINAL_LEVEL, Math.max(0, Math.round(level ?? SIMPLIFY_START_LEVEL))), customization: parseCustomization(customization) };
}

/** The phone's `ChordCustomization` JSON, or null without one or if it can't be read (the app falls back to none too) */
export function parseCustomization(json: string | undefined): ChordCustomization | null {
  if (!json) return null;
  let value: unknown;
  try {
    value = JSON.parse(json);
  } catch {
    return null;
  }
  if (typeof value !== 'object' || value === null) return null;
  const v = value as Record<string, unknown>;
  const qualities = (list: unknown): ChordQuality[] => (Array.isArray(list) ? list.filter((q): q is ChordQuality => QUALITIES.includes(q)) : []);
  const flag = (f: unknown) => (typeof f === 'boolean' ? f : null);
  return { ...NO_CUSTOMIZATION, added: qualities(v.added), removed: qualities(v.removed), keepBass: flag(v.keepBass), keepRepeats: flag(v.keepRepeats) };
}

/** Half steps from how the tab is written, as the app's 0 to 11 */
export function normalizeSteps(steps: number): number {
  return ((Math.round(steps) % 12) + 12) % 12;
}
