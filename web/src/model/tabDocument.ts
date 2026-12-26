/**
 * Structured representation of tab content markup, used by the visual tab editor. Port of the
 * app's `TabDocument.kt` and `TabDocumentOps.kt`.
 *
 * The document mirrors the block structure the tab view renders: content is split into blocks
 * that are either inside a `[tab]...[/tab]` wrapper (chords drawn above the following character)
 * or outside one (chords drawn inline). Each block holds one or more lines.
 *
 * Use `parseMarkup` and `serializeMarkup` (tabMarkup.ts) to convert to and from the stored string.
 */

/** A chord drawn above the character at `offset`. At or past the end of the text, it sits after the last character. */
export interface PlacedChord {
  offset: number;
  name: string;
}

/**
 * A line of lyrics (or any text) with chords placed above specific characters (`chord`), or a line
 * kept verbatim as markup, e.g. tablature or a line with a malformed chord tag (`raw`).
 *
 * A chord line's chords are sorted by offset; chords sharing an offset keep their relative order.
 */
export type EditorLine = { kind: 'chord'; text: string; chords: PlacedChord[] } | { kind: 'raw'; text: string };

/** A run of lines that are either all inside a `[tab]` wrapper or all outside one. */
export interface EditorBlock {
  inTab: boolean;
  lines: EditorLine[];
}

export interface TabDocument {
  blocks: EditorBlock[];
}

export function chordLine(text: string, chords: PlacedChord[] = []): EditorLine {
  return { kind: 'chord', text, chords };
}

export function rawLine(text: string): EditorLine {
  return { kind: 'raw', text };
}

/** A document with a single empty line, ready for the user to start typing. */
export function emptyDocument(): TabDocument {
  return { blocks: [{ inTab: true, lines: [chordLine('')] }] };
}

/**
 * The columns chords are drawn at, given the `row` of the screen and the `column` of the character each is above: at least
 * a space apart, as in the tab view (e.g. `{ch:Em7}   {ch:G}   {ch:Dsus4}`), and within the `widest` columns the screen has
 * if a row's chords fit in them. Only the display moves; offsets are unchanged.
 */
export function chordColumns(chords: { row: number; column: number; name: string }[], widest = Infinity): number[] {
  const columns = new Array<number>(chords.length);
  const order = chords.map((_, i) => i).sort((a, b) => chords[a].row - chords[b].row || chords[a].column - chords[b].column || a - b);
  for (let first = 0; first < order.length; ) {
    let end = first;
    let nextFree = 0;
    for (; end < order.length && chords[order[end]].row === chords[order[first]].row; end++) {
      const { column, name } = chords[order[end]];
      columns[order[end]] = Math.max(column, nextFree);
      nextFree = columns[order[end]] + name.length + 1;
    }
    const row = order.slice(first, end);
    const needed = row.reduce((sum, i) => sum + chords[i].name.length + 1, -1);
    let limit = needed <= widest ? widest : Infinity;
    for (const i of row.reverse()) {
      columns[i] = Math.min(columns[i], limit - chords[i].name.length);
      limit = columns[i] - 1;
    }
    first = end;
  }
  return columns;
}

export function isBlankLine(line: EditorLine): boolean {
  return !/\S/.test(line.text) && (line.kind !== 'chord' || line.chords.length === 0);
}

/** Remove characters that would break the chord markup from a chord name. */
export function sanitizeChordName(name: string): string {
  return name.replace(/[{}\n\r]/g, '').trim();
}

const COMMON_CHORD_ROOTS = ['C', 'D', 'E', 'F', 'G', 'A', 'B', 'Bb', 'Eb', 'F#', 'C#', 'Ab'];
const COMMON_CHORD_QUALITIES = ['', 'm', '7', 'm7', 'maj7', 'sus2', 'sus4', 'add9', 'dim', 'aug'];
const COMMON_CHORDS = COMMON_CHORD_QUALITIES.flatMap((q) => COMMON_CHORD_ROOTS.map((root) => root + q));
const MAX_CHORD_SUGGESTIONS = 18;

/**
 * Chord picker suggestions (`ChordPickerDialog`): chords already in the tab first, then common
 * chords, filtered by what has been typed.
 */
export function chordSuggestions(typed: string, used: string[]): string[] {
  const prefix = typed.trim().toLowerCase();
  return [...new Set([...used, ...COMMON_CHORDS])].filter((c) => c.toLowerCase().startsWith(prefix)).slice(0, MAX_CHORD_SUGGESTIONS);
}

/**
 * The lengths of the start and (not overlapping it) end two strings have in common, the longest start first.
 * Which of several equal characters (spaces, line breaks) was typed or deleted only shows from `cursor`, where it
 * is in `newText`.
 */
export function commonAffix(oldText: string, newText: string, cursor?: number): [number, number] {
  const maxCommon = Math.min(oldText.length, newText.length);
  const after = cursor === undefined ? 0 : newText.length - cursor;
  const afterCursor = after >= 0 && after <= maxCommon && oldText.endsWith(newText.substring(newText.length - after)) ? after : 0;
  let prefix = 0;
  while (prefix < maxCommon - afterCursor && oldText[prefix] === newText[prefix]) prefix++;
  let suffix = afterCursor;
  while (suffix < maxCommon - prefix && oldText[oldText.length - 1 - suffix] === newText[newText.length - 1 - suffix]) suffix++;
  return [prefix, suffix];
}

/**
 * The chords of a line whose text changed, each above the same character where possible.
 *
 * The edit kept the line's first and last characters, as many as `affix` says. Chords before the
 * edit stay put, chords after it shift by the change in length, and chords inside a replaced range
 * move to its start. Chords at or past the end of the line stay put when the edit is at the end of
 * the line, so typing after a chord placed at the end of the text puts the new characters under it.
 */
export function shiftChords(oldText: string, newText: string, chords: PlacedChord[], affix = commonAffix(oldText, newText)): PlacedChord[] {
  if (oldText === newText) return chords;
  const [prefix, suffix] = affix;
  const oldRegionEnd = oldText.length - suffix;
  const delta = newText.length - oldText.length;
  return chords.map((chord) => {
    let newOffset: number;
    if (chord.offset < prefix) newOffset = chord.offset;
    else if (suffix === 0 && chord.offset >= oldText.length) newOffset = chord.offset;
    else if (chord.offset >= oldRegionEnd) newOffset = chord.offset + delta;
    else newOffset = prefix;
    return { ...chord, offset: Math.max(0, newOffset) };
  });
}
