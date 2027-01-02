/**
 * The tokens of stored tab content, for everything that reads or writes it (the app's
 * `TabContent.kt` and `TabMarkup.kt` read the same ones):
 * - `[tab]...[/tab]` wraps lyric lines, whose chords are drawn above them.
 * - `{ch:NAME}` marks a chord.
 */

export const TAB_START = '[tab]';
export const TAB_END = '[/tab]';
export const CHORD_START = '{ch:';
export const CHORD_END = '}';

/** A `[tab]...[/tab]` block; group 1 is what's inside it. */
export const TAB_BLOCK = /\[tab\]([\s\S]*?)\[\/tab\]/g;

/** Two line breaks with only spaces between them. */
export const BLANK_LINE = /\n[ \t\r]*\n/;

/** A line that's only a section header such as `[Chorus]`; group 1 is its name. */
export const SECTION_HEADER = /^\s*\[([^[\]]+)\]\s*$/;

/** A chord tag with a name; group 1 is the name. */
export const CHORD_TAG = /\{ch:([^}]+?)\}/g;

/**
 * The content of a `[tab]` block without blank lines or spaces around it. Several lines are kept
 * lined up with each other, so the first then keeps the spaces it starts with.
 */
export function trimTabBlock(raw: string): string {
  const text = raw.trim();
  if (!text.includes('\n')) return text;
  return raw.substring(raw.lastIndexOf('\n', raw.indexOf(text)) + 1).trimEnd();
}

export function chordTag(name: string): string {
  return CHORD_START + name + CHORD_END;
}

/** A chord tag found in a line: `start` inclusive, `end` exclusive. */
export interface FoundChord {
  start: number;
  end: number;
  chord: string;
}

/** The next closed `{ch:X}` tag at or after `from`, or null. A tag that never closes isn't one. */
export function nextChord(line: string, from: number): FoundChord | null {
  const start = line.indexOf(CHORD_START, from);
  if (start === -1) return null;
  const close = line.indexOf(CHORD_END, start + CHORD_START.length);
  if (close === -1) return null;
  return { start, end: close + CHORD_END.length, chord: line.substring(start + CHORD_START.length, close) };
}
