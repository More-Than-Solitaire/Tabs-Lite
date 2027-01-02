/** Where Smart Scroll keeps the chord being played, and how it moves there. Port of the app's `FollowChordsScroll.kt`; keep the numbers in step. */
import type { ChordSequence } from './chordSequence';

/** How far down the visible part of the song (0 to 1) the chord being played is kept, leaving lines below it to read ahead */
const READING_LINE = 0.3;
/** How long a move to the next line takes, in ms */
const SCROLL_MS = 600;
/** The longest a move to a chord off the screen takes, in ms, however far it is */
const MAX_GLIDE_MS = 1500;
/** Moves smaller than this many px (another chord on the same line) are skipped */
export const MIN_MOVE_PX = 12;
/** How long after the user scrolls by hand it follows again from where they left it, in ms */
export const MANUAL_SCROLL_SETTLE_MS = 700;

/** Where a chord is, in px from the top of the screen */
export interface ChordPlace {
  /** The chord's index in the `ChordSequence` */
  index: number;
  top: number;
  bottom: number;
}

/** How far down the screen the chord being played is kept, in px, with `covered` px of its top under the pinned chords */
export const readingLine = (covered: number, screenHeight: number): number => covered + (screenHeight - covered) * READING_LINE;

/** The index of the first chord of the line at the reading `line`, or of the song's first if that's further down; null without chords. */
export function readingChord(places: readonly ChordPlace[], line: number): number | null {
  const at = places.filter(({ top }) => top <= line + MIN_MOVE_PX).at(-1) ?? places[0];
  return places.find(({ top }) => Math.abs(top - at.top) <= 1)?.index ?? null;
}

/** The index of the last chord wholly above `bottom`, or null if there's none */
export const lastChordAbove = (places: readonly ChordPlace[], bottom: number): number | null =>
  places.reduce<number | null>((last, place) => (place.bottom <= bottom && place.index > (last ?? -1) ? place.index : last), null);

/** The chords' places where they aren't shown (only the lyrics are): spread evenly down the block each is in, from `blocks`' places. */
export function hiddenPlaces({ events }: ChordSequence, blocks: readonly { top: number; bottom: number }[]): ChordPlace[] {
  const counts = new Map<number, number>();
  for (const { blockIndex } of events) counts.set(blockIndex, (counts.get(blockIndex) ?? 0) + 1);
  const placed = new Map<number, number>();
  return events.flatMap(({ index, blockIndex }) => {
    const block = blocks[blockIndex];
    if (!block) return [];
    const nth = placed.get(blockIndex) ?? 0;
    placed.set(blockIndex, nth + 1);
    const each = (block.bottom - block.top) / counts.get(blockIndex)!;
    return [{ index, top: block.top + each * nth, bottom: block.top + each * (nth + 1) }];
  });
}

/** How long a move of `distance` px takes, in ms: a chord off the screen is glided to at a pace the player can follow */
export function moveMs(distance: number, screenHeight: number, onScreen: boolean): number {
  return onScreen ? SCROLL_MS : Math.min(MAX_GLIDE_MS, SCROLL_MS * Math.max(1, Math.abs(distance) / Math.max(1, screenHeight)));
}

/** How far along (0 to 1) a move is after `time` (0 to 1) of it: Android's FastOutSlowIn, which is `cubic-bezier(0.4, 0, 0.2, 1)` */
export function easeMove(time: number): number {
  if (time <= 0) return 0;
  if (time >= 1) return 1;
  /** A coordinate of the curve, whose control points have `a` and `b` */
  const curve = (t: number, a: number, b: number) => 3 * (1 - t) ** 2 * t * a + 3 * (1 - t) * t ** 2 * b + t ** 3;
  let from = 0;
  let to = 1;
  for (let i = 0; i < 20; i++) {
    const middle = (from + to) / 2;
    if (curve(middle, 0.4, 0.2) < time) from = middle;
    else to = middle;
  }
  return curve((from + to) / 2, 0, 1);
}
