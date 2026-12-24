import { parseLine, serializeLine } from './tabMarkup';

/**
 * Structured representation of tab content markup, used by the visual tab editor. Port of the
 * app's `TabDocument.kt` and `TabDocumentOps.kt`.
 *
 * The document mirrors the block structure the tab view renders: content is split into blocks
 * that are either inside a `[tab]...[/tab]` wrapper (chords drawn above the following character)
 * or outside one (chords drawn inline). Each block holds one or more lines.
 *
 * Use `parseMarkup` and `serializeMarkup` (tabMarkup.ts) to convert to and from the stored string.
 * Every operation returns a new document; an invalid address returns the document unchanged.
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

export interface LineAddress {
  block: number;
  line: number;
}

export interface LineRef {
  address: LineAddress;
  line: EditorLine;
  inTab: boolean;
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

/** Every line in the document in display order, with its address. */
export function documentLines(document: TabDocument): LineRef[] {
  return document.blocks.flatMap((block, b) => block.lines.map((line, l) => ({ address: { block: b, line: l }, line, inTab: block.inTab })));
}

/** The distinct chord names used anywhere in the document, in order of first appearance. */
export function usedChords(document: TabDocument): string[] {
  const names = document.blocks.flatMap((b) => b.lines.flatMap((l) => (l.kind === 'chord' ? l.chords.map((c) => c.name) : [])));
  return [...new Set(names)];
}

const SECTION_HEADER = /^\[[^[\]]+\]$/;

/**
 * The column each chord is drawn at in the editor, by index into `chords`. A chord sits above
 * its offset unless the chord before it would overlap, in which case it moves right to leave one
 * space, as the tab view does with crowded chords (e.g. a chord-only line like
 * `{ch:Em7}   {ch:G}   {ch:Dsus4}`). Only the display moves; offsets are unchanged. `startOf` is the
 * column a character starts at, for lines with characters wider than one column.
 */
export function chordColumns(chords: PlacedChord[], startOf: (offset: number) => number = (offset) => offset): number[] {
  const order = chords.map((_, i) => i).sort((a, b) => chords[a].offset - chords[b].offset || a - b);
  const columns = new Array<number>(chords.length);
  let nextFree = 0;
  for (const i of order) {
    columns[i] = Math.max(startOf(chords[i].offset), nextFree);
    nextFree = columns[i] + chords[i].name.length + 1;
  }
  return columns;
}

/** Whether a line looks like a section header such as `[Chorus]`. */
export function isSectionHeader(line: EditorLine): boolean {
  return line.kind === 'chord' && line.chords.length === 0 && SECTION_HEADER.test(line.text.trim());
}

export function isBlankLine(line: EditorLine): boolean {
  return !/\S/.test(line.text) && (line.kind !== 'chord' || line.chords.length === 0);
}

export function sameAddress(a: LineAddress | null | undefined, b: LineAddress | null | undefined): boolean {
  return !!a && !!b && a.block === b.block && a.line === b.line;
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

const byOffset =(a: PlacedChord, b: PlacedChord) => a.offset - b.offset;

export function addChord(document: TabDocument, address: LineAddress, offset: number, name: string): TabDocument {
  const cleanName = sanitizeChordName(name);
  if (!cleanName) return document;
  return updateChordLine(document, address, (line) => ({
    ...line,
    chords: [...line.chords, { offset: Math.max(0, offset), name: cleanName }].sort(byOffset),
  }));
}

export function renameChord(document: TabDocument, address: LineAddress, chordIndex: number, name: string): TabDocument {
  const cleanName = sanitizeChordName(name);
  if (!cleanName) return document;
  return updateChordLine(document, address, (line) => {
    if (!inRange(chordIndex, line.chords)) return line;
    return { ...line, chords: line.chords.map((c, i) => (i === chordIndex ? { ...c, name: cleanName } : c)) };
  });
}

/** Move a chord by `delta` characters (negative moves left). Offsets never go below zero. */
export function moveChord(document: TabDocument, address: LineAddress, chordIndex: number, delta: number): TabDocument {
  return updateChordLine(document, address, (line) => {
    if (!inRange(chordIndex, line.chords)) return line;
    const moved = line.chords.map((c, i) => (i === chordIndex ? { ...c, offset: Math.max(0, c.offset + delta) } : c));
    return { ...line, chords: moved.sort(byOffset) };
  });
}

export function removeChord(document: TabDocument, address: LineAddress, chordIndex: number): TabDocument {
  return updateChordLine(document, address, (line) => {
    if (!inRange(chordIndex, line.chords)) return line;
    return { ...line, chords: line.chords.filter((_, i) => i !== chordIndex) };
  });
}

/**
 * Replace a line's text, keeping each chord above the same character where possible.
 *
 * The edit is located by the common prefix and suffix of the old and new text. Chords before the
 * edit stay put, chords after it shift by the change in length, and chords inside a replaced range
 * move to its start. Chords at or past the end of the line stay put when the edit is at the end of
 * the line, so typing after a chord placed at the end of the text puts the new characters under it.
 */
export function editLineText(document: TabDocument, address: LineAddress, newText: string): TabDocument {
  return updateLine(document, address, (line) =>
    line.kind === 'raw' ? { ...line, text: newText } : { ...line, text: newText, chords: shiftChords(line.text, newText, line.chords) },
  );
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

/** The chords of a line whose text changed; the edit kept its first and last characters, as many as `affix` says */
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

/** Split a line in two at `offset`. Chords at or after the split point move to the new line. */
export function splitLine(document: TabDocument, address: LineAddress, offset: number): TabDocument {
  const block = document.blocks[address.block];
  const line = block?.lines[address.line];
  if (!block || !line) return document;
  const at = Math.min(Math.max(offset, 0), line.text.length);
  const [first, second]: [EditorLine, EditorLine] =
    line.kind === 'raw'
      ? [rawLine(line.text.substring(0, at)), rawLine(line.text.substring(at))]
      : [
          chordLine(
            line.text.substring(0, at),
            line.chords.filter((c) => c.offset < at),
          ),
          chordLine(
            line.text.substring(at),
            line.chords.filter((c) => c.offset >= at).map((c) => ({ ...c, offset: c.offset - at })),
          ),
        ];
  const newLines = [...block.lines];
  newLines.splice(address.line, 1, first, second);
  return replaceBlock(document, address.block, { ...block, lines: newLines });
}

/**
 * Append a line to the end of the line before it (in the same block, or the last line of the
 * previous block) and remove it. Returns the document unchanged for the first line.
 */
export function mergeWithPrevious(document: TabDocument, address: LineAddress): TabDocument {
  const previous = previousAddress(document, address);
  if (!previous) return document;
  const line = document.blocks[address.block]?.lines[address.line];
  if (!line) return document;
  const previousLine = document.blocks[previous.block].lines[previous.line];
  // round-trip through markup so the merged line is re-classified (e.g. tablature) and chords are re-positioned
  const merged = parseLine(serializeLine(previousLine) + serializeLine(line));
  return deleteLine(
    updateLine(document, previous, () => merged),
    address,
  );
}

export function previousAddress(document: TabDocument, address: LineAddress): LineAddress | null {
  if (address.line > 0) return { ...address, line: address.line - 1 };
  for (let b = address.block - 1; b >= 0; b--) {
    if (document.blocks[b].lines.length > 0) return { block: b, line: document.blocks[b].lines.length - 1 };
  }
  return null;
}

/** Insert `newLine` directly after `address`, in the same block. */
export function insertLineAfter(document: TabDocument, address: LineAddress, newLine: EditorLine): TabDocument {
  const block = document.blocks[address.block];
  if (!block) return document;
  const insertAt = Math.min(address.line + 1, block.lines.length);
  const newLines = [...block.lines];
  newLines.splice(insertAt, 0, newLine);
  return replaceBlock(document, address.block, { ...block, lines: newLines });
}

/** Insert a section header (e.g. `[Chorus]`) followed by an empty line after `address`. */
export function insertSectionAfter(document: TabDocument, address: LineAddress, sectionName: string): TabDocument {
  return insertLineAfter(insertLineAfter(document, address, chordLine('')), address, chordLine(`[${sectionName}]`));
}

export function deleteLine(document: TabDocument, address: LineAddress): TabDocument {
  const block = document.blocks[address.block];
  if (!block || !inRange(address.line, block.lines)) return document;
  const newLines = block.lines.filter((_, i) => i !== address.line);
  const newBlocks =
    newLines.length === 0
      ? document.blocks.filter((_, i) => i !== address.block)
      : document.blocks.map((b, i) => (i === address.block ? { ...block, lines: newLines } : b));
  return newBlocks.length === 0 ? emptyDocument() : { blocks: newBlocks };
}

/** Append a new block at the end of the document. */
export function appendBlock(document: TabDocument, block: EditorBlock): TabDocument {
  return { blocks: [...document.blocks, block] };
}

/** Append an empty line to the end of the last block (or a new chords-above block if the document has none). */
export function appendEmptyLine(document: TabDocument): TabDocument {
  if (document.blocks.length === 0) return emptyDocument();
  const lastIndex = document.blocks.length - 1;
  const last = document.blocks[lastIndex];
  return replaceBlock(document, lastIndex, { ...last, lines: [...last.lines, chordLine('')] });
}

/** A block of empty standard-tuning tablature staff lines. */
export function emptyTablatureBlock(): EditorBlock {
  const staff = '|' + '-'.repeat(24) + '|';
  return { inTab: true, lines: ['e', 'B', 'G', 'D', 'A', 'E'].map((s) => rawLine(s + staff)) };
}

function inRange(index: number, list: unknown[]): boolean {
  return Number.isInteger(index) && index >= 0 && index < list.length;
}

function updateLine(document: TabDocument, address: LineAddress, transform: (line: EditorLine) => EditorLine): TabDocument {
  const block = document.blocks[address.block];
  const line = block?.lines[address.line];
  if (!block || !line) return document;
  const newLines = block.lines.map((l, i) => (i === address.line ? transform(line) : l));
  return replaceBlock(document, address.block, { ...block, lines: newLines });
}

type ChordLine = Extract<EditorLine, { kind: 'chord' }>;

function updateChordLine(document: TabDocument, address: LineAddress, transform: (line: ChordLine) => EditorLine): TabDocument {
  return updateLine(document, address, (line) => (line.kind === 'chord' ? transform(line) : line));
}

function replaceBlock(document: TabDocument, index: number, block: EditorBlock): TabDocument {
  return { blocks: document.blocks.map((b, i) => (i === index ? block : b)) };
}
