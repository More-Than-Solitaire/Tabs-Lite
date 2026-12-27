/**
 * The tab content as the visual editor edits it: one document of lines, split into sections of text to
 * write in and staves of tablature. Port of the app's `EditorContent.kt`; keep the two in step.
 *
 * Text is edited a whole section at a time (`editSection`), as a textarea reports it, and chords stay
 * above the character they were placed on. Convert from and to markup with `contentFromMarkup` and
 * `contentToMarkup`. Every operation returns new content; one that can't apply returns it unchanged.
 */
import { chordLine, commonAffix, emptyDocument, isBlankLine, rawLine, sanitizeChordName, shiftChords, type EditorBlock, type EditorLine, type PlacedChord, type TabDocument } from './tabDocument';
import { hasNotes, renameStrings } from './tabStaff';
import { isTablatureLine, parseLine, parseMarkup, serializeLine, serializeMarkup } from './tabMarkup';

/**
 * Which block of the stored markup a line belongs to: a `[tab]` block, or text between them. Lines keep
 * the block they were parsed from, so writing the content back gives the same blocks.
 */
export interface LineOrigin {
  block: number;
  inTab: boolean;
}

/** A line of the document and the block it belongs to */
export interface DocLine {
  line: EditorLine;
  origin: LineOrigin;
}

/** A place in the document: a line, and a character in it */
export interface DocPosition {
  line: number;
  column: number;
}

/**
 * A run of the document's lines that the editor shows as one piece: text to write in, or tablature,
 * which keeps its alignment. Lines are `[start, end)`; a text section after the last staff can be
 * empty, to give somewhere to type below it.
 */
export interface EditorSection {
  kind: 'text' | 'staff';
  start: number;
  end: number;
}

export interface EditorContent {
  lines: DocLine[];
  sections: EditorSection[];
}

export function editorContent(lines: DocLine[]): EditorContent {
  return { lines, sections: buildSections(lines) };
}

export function contentFromDocument(document: TabDocument): EditorContent {
  return editorContent(document.blocks.flatMap((block, index) => block.lines.map((line) => ({ line, origin: { block: index, inTab: block.inTab } }))));
}

export function contentFromMarkup(markup: string): EditorContent {
  return contentFromDocument(parseMarkup(markup));
}

export function contentToDocument(content: EditorContent): TabDocument {
  const { lines } = content;
  if (lines.length === 0) return emptyDocument();
  const blocks: EditorBlock[] = [];
  let current: EditorLine[] = [];
  let origin = lines[0].origin;
  for (const docLine of lines) {
    if (!sameOrigin(docLine.origin, origin)) {
      blocks.push({ inTab: origin.inTab, lines: current });
      current = [];
      origin = docLine.origin;
    }
    current.push(docLine.line);
  }
  blocks.push({ inTab: origin.inTab, lines: current });
  return { blocks };
}

export function contentToMarkup(content: EditorContent): string {
  return serializeMarkup(contentToDocument(content));
}

/** The distinct chord names used anywhere, in order of first appearance */
export function contentChords(content: EditorContent): string[] {
  return [...new Set(content.lines.flatMap(({ line }) => (line.kind === 'chord' ? line.chords.map((c) => c.name) : [])))];
}

/** The text of a section, its lines joined with line breaks */
export function textOf(content: EditorContent, section: EditorSection): string {
  return content.lines
    .slice(section.start, section.end)
    .map(({ line }) => line.text)
    .join('\n');
}

/** The index of the section a position is in, or null if there's none */
export function sectionIndexOf(content: EditorContent, position: DocPosition): number | null {
  const index = content.sections.findIndex((s) => position.line >= s.start && position.line < s.end);
  if (index !== -1) return index;
  // an empty section is where its own position is
  const empty = content.sections.findIndex((s) => s.start === s.end && s.start === position.line);
  return empty === -1 ? null : empty;
}

/** The offset of `position` in the text of `section` (see `textOf`) */
export function offsetIn(content: EditorContent, section: EditorSection, position: DocPosition): number {
  let offset = 0;
  for (let i = section.start; i < Math.min(position.line, section.end); i++) offset += content.lines[i].line.text.length + 1;
  const lineLength = content.lines[position.line]?.line.text.length ?? 0;
  return offset + clamp(position.column, 0, lineLength);
}

/** The position of `offset` in `text`, the text of a section whose first line is `firstLine` */
export function positionIn(text: string, firstLine: number, offset: number): DocPosition {
  const at = clamp(offset, 0, text.length);
  let line = 0;
  let lineStart = 0;
  for (let i = 0; i < at; i++) {
    if (text[i] === '\n') {
      line++;
      lineStart = i + 1;
    }
  }
  return { line: firstLine + line, column: at - lineStart };
}

/**
 * Replace the text of the section at `sectionIndex` with `newText`, keeping each chord above the
 * character it was placed on. Lines that turn into tablature (or stop being tablature) move to the
 * matching kind of section. With `clip`, text that was cut and pasted takes its chords along. `cursor` is
 * where the cursor is after the edit, as an offset in `newText`, if that's known.
 */
export function editSection(content: EditorContent, sectionIndex: number, newText: string, clip?: ClipState, cursor?: number): EditorContent {
  const section = content.sections[sectionIndex];
  if (!section) return content;
  const known = clip ? clipEdit(content, section, newText, clip) : null;
  // the chords of the text that was cut or pasted over go with it
  const positionOf = (offset: number) => positionIn(textOf(content, section), section.start, offset);
  const source = known && known.start < known.end ? withoutChords(content, positionOf(known.start), positionOf(known.end)) : content;
  const old = source.lines.slice(section.start, section.end);
  const newOrigin = old.length > 0 ? newTabBlock(content) : neighbourOrigin(content, section.start);
  const edited = editLines(old, newText, newOrigin, known ?? undefined, cursor).map((line) => reclassify(content, line));
  return editorContent([...content.lines.slice(0, section.start), ...edited, ...content.lines.slice(section.end)]);
}

/** Text copied or cut in the editor, with the chords above it, which the system's clipboard doesn't keep */
export interface CopiedText {
  /** The content it was copied from, to tell a cut from a later edit; null if it was copied in another editor */
  from: EditorContent | null;
  start: DocPosition;
  end: DocPosition;
  /** The lines copied, the first and last only as far as they were selected */
  lines: DocLine[];
}

/** Copied text read back from storage, for another editor to paste, or null if it isn't one */
export function parseCopied(value: unknown): CopiedText | null {
  if (!Array.isArray(value) || value.length === 0) return null;
  const lines: DocLine[] = [];
  for (const item of value as { text?: unknown; chords?: unknown; inTab?: unknown }[]) {
    if (typeof item?.text !== 'string') return null;
    const origin = { block: 0, inTab: item.inTab !== false };
    if (item.chords === undefined) {
      lines.push({ line: rawLine(item.text), origin });
      continue;
    }
    if (!Array.isArray(item.chords)) return null;
    const chords = (item.chords as Partial<PlacedChord>[]).filter((c) => typeof c?.name === 'string' && Number.isInteger(c.offset) && c.offset! >= 0);
    lines.push({ line: chordLine(item.text, chords.map((c) => ({ offset: c.offset!, name: sanitizeChordName(c.name!) }))), origin });
  }
  const last = lines[lines.length - 1].line.text.length;
  return { from: null, start: { line: 0, column: 0 }, end: { line: lines.length - 1, column: last }, lines };
}

/** `copied` as `parseCopied` reads it */
export function storableCopied(copied: CopiedText): unknown {
  return copied.lines.map(({ line, origin }) => ({ text: line.text, inTab: origin.inTab, ...(line.kind === 'chord' ? { chords: line.chords } : {}) }));
}

/** What `editSection` needs to tell whether an edit cut or pasted `copied` */
export interface ClipState {
  copied: CopiedText;
  /** What was selected before the edit, or null if nothing had the cursor */
  selection: { start: DocPosition; end: DocPosition } | null;
  /** Where the cursor is after the edit, as an offset in the section's new text */
  cursor: number;
}

/** The text from `start` to `end` with its chords, or null if it has none (then the system's clipboard is enough) */
export function copyText(content: EditorContent, start: DocPosition, end: DocPosition): CopiedText | null {
  const lines: DocLine[] = [];
  for (let i = start.line; i <= end.line; i++) {
    const docLine = content.lines[i];
    if (!docLine) return null;
    const { text } = docLine.line;
    const from = i === start.line ? start.column : 0;
    const to = i === end.line ? end.column : text.length;
    if (docLine.line.kind === 'raw') {
      lines.push({ ...docLine, line: rawLine(text.substring(from, to)) });
      continue;
    }
    const chords = docLine.line.chords.filter((c) => isCopied(c, text, from, to)).map((c) => ({ ...c, offset: c.offset - from }));
    lines.push({ ...docLine, line: chordLine(text.substring(from, to), chords) });
  }
  return lines.some(({ line }) => line.kind === 'chord' && line.chords.length > 0) ? { from: content, start, end, lines } : null;
}

/** Whether a chord of a line with `text` is above its characters `[from, to)`; one past the last character goes with that character */
function isCopied(chord: PlacedChord, text: string, from: number, to: number): boolean {
  return chord.offset >= from && (chord.offset < to || to === text.length);
}

/** `content` without the chords of the text from `start` to `end` */
function withoutChords(content: EditorContent, start: DocPosition, end: DocPosition): EditorContent {
  return editorContent(
    content.lines.map((docLine, i) => {
      const { line } = docLine;
      if (i < start.line || i > end.line || line.kind !== 'chord') return docLine;
      const from = i === start.line ? start.column : 0;
      const to = i === end.line ? end.column : line.text.length;
      return { ...docLine, line: { ...line, chords: line.chords.filter((c) => !isCopied(c, line.text, from, to)) } };
    }),
  );
}

/** An edit whose place is known, rather than worked out from the text: `[start, end)` of the old text was replaced */
interface KnownEdit {
  start: number;
  end: number;
  /** The lines pasted there, with their chords */
  pasted: DocLine[];
}

/** The edit that made the section's text `newText`, if it cut or pasted what was copied; otherwise null */
function clipEdit(content: EditorContent, section: EditorSection, newText: string, { copied, selection, cursor }: ClipState): KnownEdit | null {
  const oldText = textOf(content, section);
  const inSection = (range: { start: DocPosition; end: DocPosition }) => range.start.line >= section.start && range.end.line < section.end;

  if (copied.from === content && inSection(copied)) {
    const start = offsetIn(content, section, copied.start);
    const end = offsetIn(content, section, copied.end);
    if (newText === oldText.substring(0, start) + oldText.substring(end)) return { start, end, pasted: [] };
  }

  const text = copied.lines.map(({ line }) => line.text).join('\n');
  const start = cursor - text.length;
  const end = oldText.length - (newText.length - cursor);
  // a single letter is more likely typed than pasted
  if (text.length < 2 || start < 0 || end < start) return null;
  if (newText !== oldText.substring(0, start) + text + oldText.substring(end)) return null;
  // finishing a word that was copied also ends with its text; only a paste replaces what was selected, or nothing
  const replacesSelection =
    !!selection && inSection(selection) && offsetIn(content, section, selection.start) === start && offsetIn(content, section, selection.end) === end;
  return start === end || replacesSelection ? { start, end, pasted: copied.lines } : null;
}

export function addChordAt(content: EditorContent, line: number, column: number, name: string): EditorContent {
  const cleanName = sanitizeChordName(name);
  if (!cleanName) return content;
  return updateChordLine(chordsAbove(content, line), line, (l) => ({ ...l, chords: [...l.chords, { offset: characterStart(l.text, Math.max(0, column)), name: cleanName }].sort(byOffset) }));
}

/**
 * The content with a line of text to put a chord on, and where on it: `position` itself if it's on text, or else the line
 * below its staff (a new one, unless an empty one is there already) or a new line at the end.
 */
export function withTextLineAt(content: EditorContent, position: DocPosition): [EditorContent, DocPosition] {
  const current = content.lines[position.line]?.line;
  if (current?.kind === 'chord') return [content, position];
  const at = current ? indexBelow(content, position.line) : content.lines.length;
  const below = content.lines[at]?.line;
  if (below?.kind === 'chord' && isBlankLine(below)) return [content, { line: at, column: 0 }];
  const lines = [...content.lines];
  lines.splice(at, 0, { line: chordLine(''), origin: neighbourOrigin(content, at) });
  return [editorContent(lines), { line: at, column: 0 }];
}

/** Whether `column` of `text` is between the two halves of a character such as an emoji, which a chord written there would break */
const splitsCharacter = (text: string, column: number) => /^[\uD800-\uDBFF][\uDC00-\uDFFF]$/.test(text.slice(Math.max(0, column - 1), column + 1));

/** `column`, or the start of the character of `text` it's in the middle of */
export const characterStart = (text: string, column: number): number => (splitsCharacter(text, column) ? column - 1 : column);

/** `column`, or the end of the character of `text` it's in the middle of */
const characterEnd = (text: string, column: number): number => (splitsCharacter(text, column) ? column + 1 : column);

/** Empty columns after each chord in a row, enough that none is drawn wider than its room */
const ROW_GAP = 2;

/** The chords of a line with no words under or after them, in order */
function chordRow(line: ChordLine): PlacedChord[] {
  const wordsEnd = line.text.trimEnd().length;
  return line.chords.filter((c) => c.offset >= wordsEnd);
}

/** The first column after a chord's room in a row */
const endOf = (chord: PlacedChord) => chord.offset + chord.name.length + ROW_GAP;

/** `row` with each chord moved right as far as the one before needs */
function spread(row: PlacedChord[]): PlacedChord[] {
  let free = 0;
  return row.map((chord) => {
    const moved = { ...chord, offset: Math.max(chord.offset, free) };
    free = endOf(moved);
    return moved;
  });
}

/** `line` with its row of chords replaced by `row`, and spaces to the end of it */
function withRow(line: ChordLine, row: PlacedChord[]): ChordLine {
  const others = line.chords.slice(0, line.chords.length - chordRow(line).length);
  return { ...line, text: line.text.padEnd(endOf(row[row.length - 1])), chords: [...others, ...row] };
}

/**
 * Add a chord at the cursor, returning where the cursor goes. Lyrics can be typed under a chord, so the cursor
 * stays, but after another chord with no words between them it's a row of chords: the cursor goes past each one.
 */
export function addChordAtCursorOf(content: EditorContent, cursor: DocPosition, name: string): [EditorContent, DocPosition] {
  const cleanName = sanitizeChordName(name);
  const line = content.lines[cursor.line]?.line;
  const row = line?.kind === 'chord' ? chordRow(line) : [];
  const before = row.filter((c) => c.offset <= cursor.column).length;
  if (!cleanName || before === 0) return [addChordAt(content, cursor.line, cursor.column, name), cursor];
  const spaced = spread([...row.slice(0, before), { offset: cursor.column, name: cleanName }, ...row.slice(before)]);
  return [updateChordLine(content, cursor.line, (l) => withRow(l, spaced)), { ...cursor, column: endOf(spaced[before]) }];
}

/**
 * Make room under each chord of the row the cursor is in, so the cursor can get to where the chords are drawn: a
 * crowded row is drawn wider than its text. Returns where the cursor goes; past the row if it was at the line's end.
 */
export function spreadChordRow(content: EditorContent, cursor: DocPosition): [EditorContent, DocPosition] {
  const line = content.lines[cursor.line]?.line;
  if (line?.kind !== 'chord') return [content, cursor];
  const row = chordRow(line);
  if (row.length < 2 || cursor.column < row[0].offset) return [content, cursor];
  const spaced = withRow(line, spread(row));
  if (spaced.text === line.text && spaced.chords.every((c, i) => c.offset === line.chords[i].offset)) return [content, cursor];
  const atCursor = row.findIndex((c) => c.offset === cursor.column);
  let { column } = cursor;
  if (column >= line.text.length) column = spaced.text.length;
  else if (atCursor !== -1) column = chordRow(spaced)[atCursor].offset;
  return [updateChordLine(content, cursor.line, () => spaced), { ...cursor, column }];
}

/**
 * What Backspace does just after a chord in a row, which the text field reports as `newText` with the cursor at
 * `newCursor`: delete the chord and its space, rather than one of the spaces or the line break. Returns where the
 * cursor goes too, or null if this edit isn't that.
 */
export function backspaceChord(
  content: EditorContent,
  sectionIndex: number,
  newText: string,
  selection: { start: DocPosition; end: DocPosition } | null,
  newCursor: number,
): [EditorContent, DocPosition] | null {
  const section = content.sections[sectionIndex];
  const cursor = selection?.start;
  if (!section || !cursor || cursor.line < section.start || cursor.line >= section.end) return null;
  if (selection.end.line !== cursor.line || selection.end.column !== cursor.column) return null;
  const offset = offsetIn(content, section, cursor);
  const text = textOf(content, section);
  if (offset === 0 || newCursor !== offset - 1 || newText !== text.substring(0, offset - 1) + text.substring(offset)) return null;

  const { line } = content.lines[cursor.line];
  if (line.kind !== 'chord') return null;
  const row = chordRow(line);
  const wordless = !/\S/.test(line.text);
  // after words, a single chord is above where the next word goes, so its spaces are deleted like any others
  if (row.length < 2 && !wordless) return null;
  const last = row.filter((c) => c.offset < cursor.column).pop();
  const chord =
    last && cursor.column <= endOf(last) ? last : wordless && row[0]?.offset === cursor.column ? row.filter((c) => c.offset === cursor.column).pop() : undefined;
  if (!chord) return null;
  const removed = cursor.column - chord.offset;
  const edited: ChordLine = {
    ...line,
    text: line.text.substring(0, chord.offset) + line.text.substring(cursor.column),
    chords: line.chords.filter((c) => c !== chord).map((c) => (c.offset >= cursor.column ? { ...c, offset: c.offset - removed } : c)),
  };
  return [updateChordLine(content, cursor.line, () => edited), { ...cursor, column: chord.offset }];
}

/** The end of the content, always in a text section */
export function endOfContent(content: EditorContent): DocPosition {
  const section = content.sections[content.sections.length - 1];
  const text = textOf(content, section);
  return positionIn(text, section.start, text.length);
}

/** Which chord of the document it is: the `index`th of `line` */
export interface ChordPlace {
  line: number;
  index: number;
}

/** Where the letter of `text` that a chord at `offset` is above starts and ends, or null if it's above a space or past the end */
const letterUnder = (text: string, offset: number): [number, number] | null => (/\S/.test(text[offset] ?? '') ? [offset, characterEnd(text, offset + 1)] : null);

/**
 * The chord above the letter after `cursor` (or past the end of its line, if the cursor is there), or else above the one
 * before it, as a tap on a letter can put the cursor at either side; null if there's none
 */
export function chordAt(content: EditorContent, cursor: DocPosition): ChordPlace | null {
  const line = content.lines[cursor.line]?.line;
  if (line?.kind !== 'chord') return null;
  let index = line.chords.findIndex(({ offset }) => Math.min(offset, line.text.length) === cursor.column);
  if (index < 0) index = line.chords.findIndex(({ offset }) => letterUnder(line.text, offset)?.[1] === cursor.column);
  return index < 0 ? null : { line: cursor.line, index };
}

/** Whether the edit that made `section`'s text `newText`, leaving the cursor at `newCursor`, deleted the letter under `chord`, and maybe more */
export function deletesLetterUnder(content: EditorContent, chord: ChordPlace, section: EditorSection, newText: string, newCursor: number): boolean {
  const line = content.lines[chord.line]?.line;
  const placed = line?.kind === 'chord' ? line.chords[chord.index] : undefined;
  const letter = line && placed && letterUnder(line.text, placed.offset);
  if (!letter) return false;
  const lineStart = offsetIn(content, section, { line: chord.line, column: 0 });
  const oldText = textOf(content, section);
  const end = newCursor + oldText.length - newText.length;
  return newCursor <= lineStart + letter[0] && end >= lineStart + letter[1] && newText === oldText.slice(0, newCursor) + oldText.slice(end);
}

/** Where the cursor goes for `chord`: before the letter it's above, or at the end of its line; null if there's no such chord */
export function cursorAtChord(content: EditorContent, { line, index }: ChordPlace): DocPosition | null {
  const editorLine = content.lines[line]?.line;
  const chord = editorLine?.kind === 'chord' ? editorLine.chords[index] : undefined;
  return chord && editorLine ? { line, column: Math.min(chord.offset, editorLine.text.length) } : null;
}

export function renameChordAt(content: EditorContent, line: number, chordIndex: number, name: string): EditorContent {
  const cleanName = sanitizeChordName(name);
  if (!cleanName) return content;
  return updateChordLine(content, line, (l) =>
    inRange(chordIndex, l.chords) ? { ...l, chords: l.chords.map((c, i) => (i === chordIndex ? { ...c, name: cleanName } : c)) } : l,
  );
}

/**
 * Move a chord by `delta` characters (negative moves left). Columns never go below zero. A chord that
 * lands on another chord's column pushes it, and any in the way of that one, further in the same
 * direction. If a chord pushed left would go below column zero, nothing moves.
 */
export function moveChordBy(content: EditorContent, line: number, chordIndex: number, delta: number): EditorContent {
  return updateChordLine(content, line, (l) => {
    if (!inRange(chordIndex, l.chords) || delta === 0) return l;
    const offsets = l.chords.map((c) => c.offset);
    offsets[chordIndex] = Math.max(0, offsets[chordIndex] + delta);
    if (delta > 0) {
      offsets[chordIndex] = characterEnd(l.text, offsets[chordIndex]);
      for (let i = chordIndex + 1; i < offsets.length; i++) offsets[i] = characterEnd(l.text, Math.max(offsets[i], offsets[i - 1] + 1));
    } else {
      offsets[chordIndex] = characterStart(l.text, offsets[chordIndex]);
      for (let i = chordIndex - 1; i >= 0; i--) offsets[i] = characterStart(l.text, Math.min(offsets[i], offsets[i + 1] - 1));
    }
    if (offsets.some((o) => o < 0)) return l;
    return { ...l, chords: l.chords.map((c, i) => ({ ...c, offset: offsets[i] })).sort(byOffset) };
  });
}

/**
 * Move a chord to `to`, on the same line or another one, as when it's dragged there. A chord already at
 * that column, and any in the way of that one, are pushed right. Nothing moves if `to` isn't on a line
 * of text.
 */
export function moveChordTo(content: EditorContent, line: number, chordIndex: number, to: DocPosition): EditorContent {
  const from = content.lines[line]?.line;
  const chord = from?.kind === 'chord' ? from.chords[chordIndex] : undefined;
  if (!chord || content.lines[to.line]?.line.kind !== 'chord') return content;
  const column = characterStart(content.lines[to.line].line.text, Math.max(0, to.column));
  if (to.line === line && column === chord.offset) return content;
  return updateChordLine(chordsAbove(removeChordAt(content, line, chordIndex), to.line), to.line, (l) => {
    const before = l.chords.filter((c) => c.offset < column);
    let free = column + 1;
    const after = l.chords
      .filter((c) => c.offset >= column)
      .map((c) => {
        const pushed = { ...c, offset: Math.max(c.offset, free) };
        free = pushed.offset + 1;
        return pushed;
      });
    return { ...l, chords: [...before, { ...chord, offset: column }, ...after] };
  });
}

export function removeChordAt(content: EditorContent, line: number, chordIndex: number): EditorContent {
  return updateChordLine(content, line, (l) => (inRange(chordIndex, l.chords) ? { ...l, chords: l.chords.filter((_, i) => i !== chordIndex) } : l));
}

/**
 * Put a section heading such as `[Chorus]` at `line`: on it if it's empty, otherwise on a new line
 * below it. An empty line follows the heading to write the section in. Returns the new content and the
 * position of that empty line.
 */
export function insertSectionHeader(content: EditorContent, line: number, name: string): [EditorContent, DocPosition] {
  const origin = content.lines[line]?.origin ?? neighbourOrigin(content, line);
  const header: DocLine = { line: chordLine(`[${name}]`), origin };
  const empty: DocLine = { line: chordLine(''), origin };
  const current = content.lines[line];
  const lines = [...content.lines];
  let headerAt: number;
  if (current && isBlankLine(current.line)) {
    lines[line] = header;
    headerAt = line;
  } else {
    headerAt = indexBelow(content, line);
    lines.splice(headerAt, 0, header);
  }
  lines.splice(headerAt + 1, 0, empty);
  return [editorContent(lines), { line: headerAt + 1, column: 0 }];
}

/** Insert `staff` lines of tablature below `line`, or below its whole staff if it's in one. Returns the new content and the position at the start of the staff's first line. */
export function insertStaff(content: EditorContent, line: number, staff: string[]): [EditorContent, DocPosition] {
  const at = indexBelow(content, line);
  const lineOrigin = content.lines[line]?.origin;
  const origin = lineOrigin?.inTab ? lineOrigin : { block: nextBlockId(content), inTab: true };
  const lines = [...content.lines];
  // staves without an empty line between them count as one, so writing in either would change both
  const gap: DocLine = { line: chordLine(''), origin };
  const gapBefore = isStaffLine(content.lines, at - 1) ? [gap] : [];
  const gapAfter = isStaffLine(content.lines, at) ? [gap] : [];
  lines.splice(at, 0, ...gapBefore, ...staff.map((text) => ({ line: rawLine(text), origin })), ...gapAfter);
  return [editorContent(lines), { line: at + gapBefore.length, column: 0 }];
}

/** Whether the line at `index` is tablature; false if there's no such line */
function isStaffLine(lines: DocLine[], index: number): boolean {
  const line = lines[index]?.line;
  return line?.kind === 'raw' && isTablatureLine(line.text);
}

/** Where a line inserted below `line` goes: after the whole staff if `line` is in one */
function indexBelow(content: EditorContent, line: number): number {
  let index = clamp(line + 1, 0, content.lines.length);
  if (isStaffLine(content.lines, line)) while (isStaffLine(content.lines, index)) index++;
  return index;
}

/** Replace the text of the lines from `start` with `texts`, one for one, as tablature (raw lines). Each line keeps its block. */
export function replaceLines(content: EditorContent, start: number, texts: string[]): EditorContent {
  const lines = [...content.lines];
  texts.forEach((text, i) => {
    if (start + i < lines.length) lines[start + i] = { ...lines[start + i], line: rawLine(text) };
  });
  return editorContent(lines);
}

/** The text of each line of `section` */
const linesOf = (content: EditorContent, section: EditorSection): string[] => content.lines.slice(section.start, section.end).map(({ line }) => line.text);

/** The staves at `sectionIndex`, or all of them if it's null, changed from the strings `from` to `to` as `renameStrings` does */
export function renameStavesStrings(content: EditorContent, from: string[], to: string[], sectionIndex: number | null): EditorContent {
  return editorContent(
    content.sections.flatMap((section, index) => {
      const old = content.lines.slice(section.start, section.end);
      if (section.kind !== 'staff' || (sectionIndex !== null && sectionIndex !== index)) return old;
      const texts = renameStrings(linesOf(content, section), from, to);
      return texts.map((text, i) => ({ ...(texts.length === old.length ? old[i] : old[0]), line: text.trim() ? rawLine(text) : chordLine(text) }));
    }),
  );
}

/** Whether a staff other than the one at `sectionIndex` has notes written in it */
export function hasNotesOutside(content: EditorContent, sectionIndex: number): boolean {
  return content.sections.some((section, index) => index !== sectionIndex && section.kind === 'staff' && hasNotes(linesOf(content, section)));
}

/** Remove the lines from `start` up to `end` */
export function removeLines(content: EditorContent, start: number, end: number): EditorContent {
  if (start < 0 || start > end || end > content.lines.length) return content;
  return editorContent([...content.lines.slice(0, start), ...content.lines.slice(end)]);
}

/**
 * Puts `removed` back where it was: at `index` of `afterRemoval`, the content just after it was removed, which may have
 * been edited since. Returns where it is now too.
 */
export function restoreLines(content: EditorContent, index: number, removed: DocLine[], afterRemoval: EditorContent): [EditorContent, number] {
  const { lines } = content;
  const changed = lines.findIndex(({ line }, i) => JSON.stringify(line) !== JSON.stringify(afterRemoval.lines[i]?.line));
  const unchangedBefore = changed === -1 ? lines.length : changed;
  // with an edit above it, its place is counted from the end instead
  const at = index <= unchangedBefore ? index : Math.max(unchangedBefore, lines.length - (afterRemoval.lines.length - index));
  return [editorContent([...lines.slice(0, at), ...removed, ...lines.slice(at)]), at];
}

/**
 * A line counts as a staff line if it's tablature; empty lines between staff lines (the gap between
 * two staves) belong to the staff too. A text section follows a staff at the end of the document, so
 * there's always somewhere to type after it.
 */
function buildSections(lines: DocLine[]): EditorSection[] {
  const staff = lines.map((_, i) => isStaffLine(lines, i));
  // empty lines between two staff lines join the staff
  let i = 0;
  while (i < lines.length) {
    if (!staff[i] && isBlankLine(lines[i].line) && i > 0 && staff[i - 1]) {
      let j = i;
      while (j < lines.length && !staff[j] && isBlankLine(lines[j].line)) j++;
      if (j < lines.length && staff[j]) for (let k = i; k < j; k++) staff[k] = true;
      i = j;
    } else {
      i++;
    }
  }

  const sections: EditorSection[] = [];
  let start = 0;
  for (let index = 1; index <= lines.length; index++) {
    if (index === lines.length || staff[index] !== staff[start]) {
      sections.push({ kind: staff[start] ? 'staff' : 'text', start, end: index });
      start = index;
    }
  }
  if (sections.length === 0 || sections[sections.length - 1].kind === 'staff') sections.push({ kind: 'text', start: lines.length, end: lines.length });
  return sections;
}

/**
 * Replace `old` lines with the lines of `newText`, moving each chord with the character it's above.
 *
 * The edit is located by the common prefix and suffix of the old and new text:
 * - lines before and after it keep their chords
 * - on the line where it starts, chords before it stay; if it starts at the end of the line, chords at
 *   or past the end stay too, so typing there puts the new text under them
 * - on the line where it ends, chords after it move with the text that follows
 * - chords inside the replaced text are dropped if it spanned a line break, or otherwise move to its start
 *
 * A line stays in the block of the text it keeps: a `[tab]` block if it joins lines of both kinds, as
 * outside one the tab view would put its chords between the words. New text goes in the `[tab]` block it's
 * next to, or else in `newOrigin`. `known` says where the edit is, if that needn't be worked out from the text
 * and `cursor`.
 */
export function editLines(old: DocLine[], newText: string, newOrigin: LineOrigin, known?: KnownEdit, cursor?: number): DocLine[] {
  const oldText = old.map(({ line }) => line.text).join('\n');
  if (oldText === newText && old.length > 0) return old;
  const newTexts = newText.split('\n');
  if (old.length === 0) {
    return newTexts.map((text, i) => ({ line: chordLine(text, chordsIn(known?.pasted[i])), origin: newOrigin }));
  }

  const [prefix, suffix] = known ? [known.start, oldText.length - known.end] : commonAffix(oldText, newText, cursor);
  const oldEnd = oldText.length - suffix;
  const newEnd = newText.length - suffix;

  const start = positionIn(oldText, 0, prefix);
  const oldStop = positionIn(oldText, 0, oldEnd);
  const newStop = positionIn(newText, 0, newEnd);
  const first = start.line;
  const replacedSpansLines = oldText.substring(prefix, oldEnd).includes('\n');
  const startsAtLineEnd = start.column === old[first].line.text.length;

  const chordsByLine: PlacedChord[][] = Array.from({ length: newStop.line - first + 1 }, () => []);
  const chordsOf = (i: number) => chordsIn(old[i]);

  if (known) {
    // its place is certain, so the chords around it can't be mistaken for ones in it
    chordsByLine[0].push(...chordsOf(first).filter((c) => c.offset < start.column || (startsAtLineEnd && first === oldStop.line)));
    if (!(startsAtLineEnd && first === oldStop.line)) {
      const after = chordsOf(oldStop.line).filter((c) => c.offset >= oldStop.column);
      chordsByLine[chordsByLine.length - 1].push(...after.map((c) => ({ ...c, offset: c.offset - oldStop.column + newStop.column })));
    }
    known.pasted.forEach((line, i) => chordsByLine[i].push(...chordsIn(line).map((c) => ({ ...c, offset: c.offset + (i === 0 ? start.column : 0) }))));
  } else if (first === oldStop.line && first === newStop.line) {
    // the edit is within one line
    chordsByLine[0].push(...shiftChords(old[first].line.text, newTexts[first], chordsOf(first), [start.column, old[first].line.text.length - oldStop.column]));
  } else {
    const last = chordsByLine[chordsByLine.length - 1];
    for (let i = first; i <= oldStop.line; i++) {
      for (const chord of chordsOf(i)) {
        if (i === first && chord.offset < start.column) chordsByLine[0].push(chord);
        else if (i === first && startsAtLineEnd) chordsByLine[0].push(chord);
        else if (i === oldStop.line && chord.offset >= oldStop.column) last.push({ ...chord, offset: chord.offset - oldStop.column + newStop.column });
        else if (!replacedSpansLines) chordsByLine[0].push({ ...chord, offset: start.column });
      }
    }
  }

  const firstOrigin = old[first].origin;
  const lastOrigin = old[oldStop.line].origin;
  const keepsStart = /\S/.test(old[first].line.text.substring(0, start.column)) || chordsOf(first).some((c) => c.offset < start.column || startsAtLineEnd);
  const keepsEnd =
    /\S/.test(old[oldStop.line].line.text.substring(oldStop.column)) ||
    (!(startsAtLineEnd && first === oldStop.line) && chordsOf(oldStop.line).some((c) => c.offset >= oldStop.column));
  const originOf = (i: number, line: EditorLine): LineOrigin => {
    const kept = [...(i === first && keepsStart ? [firstOrigin] : []), ...(i === newStop.line && keepsEnd ? [lastOrigin] : [])];
    if (kept.length > 0) return kept.find((o) => o.inTab) ?? kept[0];
    // an empty line is only a gap, wherever it is
    if (isBlankLine(line)) return firstOrigin;
    const pasted = known?.pasted[i - first];
    if (pasted && !pasted.origin.inTab) return firstOrigin.inTab ? { block: newOrigin.block + 1, inTab: false } : firstOrigin;
    return [firstOrigin, lastOrigin].find((o) => o.inTab) ?? newOrigin;
  };
  const middle: DocLine[] = [];
  for (let i = first; i <= newStop.line; i++) {
    const previous = i <= oldStop.line ? old[i]?.line : undefined;
    const chords = [...chordsByLine[i - first]].sort(byOffset);
    // raw lines (tablature) stay raw; whether they still are tablature is decided afterwards
    const line = previous?.kind === 'raw' && chords.length === 0 ? rawLine(newTexts[i]) : chordLine(newTexts[i], chords);
    middle.push({ line, origin: originOf(i, line) });
  }
  return [...old.slice(0, first), ...middle, ...old.slice(oldStop.line + 1)];
}

/**
 * After an edit, a line that now looks like tablature becomes a raw line (in a `[tab]` block, so the tab
 * view keeps it aligned), and a raw line that no longer does is read for chords again
 */
function reclassify(content: EditorContent, docLine: DocLine): DocLine {
  const { line } = docLine;
  if (line.kind === 'chord' && isTablatureLine(line.text)) {
    const origin = docLine.origin.inTab ? docLine.origin : newTabBlock(content);
    return { line: rawLine(serializeLine(line)), origin };
  }
  if (line.kind === 'raw' && !isTablatureLine(line.text)) return { ...docLine, line: parseLine(line.text) };
  return docLine;
}

/** For lines added at `index` with nothing to replace: the block of the line before, or a new `[tab]` block */
function neighbourOrigin(content: EditorContent, index: number): LineOrigin {
  const before = content.lines[index - 1]?.origin;
  return before?.inTab ? before : newTabBlock(content);
}

/** A `[tab]` block no line is in yet */
function newTabBlock(content: EditorContent): LineOrigin {
  return { block: nextBlockId(content), inTab: true };
}

/**
 * `content` with `line` in a `[tab]` block, for its first chord: outside one the tab view would put the chord
 * between the words, not above them. A line that already has chords between its words stays as it is.
 */
function chordsAbove(content: EditorContent, line: number): EditorContent {
  const docLine = content.lines[line];
  if (docLine?.line.kind !== 'chord' || docLine.origin.inTab || docLine.line.chords.length > 0) return content;
  const lines = [...content.lines];
  lines[line] = { ...docLine, origin: newTabBlock(content) };
  return editorContent(lines);
}

/** The chords of a line; none if it's tablature or there's no line */
function chordsIn(docLine: DocLine | undefined): PlacedChord[] {
  return docLine?.line.kind === 'chord' ? docLine.line.chords : [];
}

function nextBlockId(content: EditorContent): number {
  return content.lines.reduce((max, { origin }) => Math.max(max, origin.block), -1) + 1;
}

type ChordLine = Extract<EditorLine, { kind: 'chord' }>;

function updateChordLine(content: EditorContent, line: number, transform: (line: ChordLine) => ChordLine): EditorContent {
  const docLine = content.lines[line];
  if (docLine?.line.kind !== 'chord') return content;
  const lines = [...content.lines];
  lines[line] = { ...docLine, line: transform(docLine.line) };
  return editorContent(lines);
}

const sameOrigin = (a: LineOrigin, b: LineOrigin) => a.block === b.block && a.inTab === b.inTab;

const byOffset = (a: PlacedChord, b: PlacedChord) => a.offset - b.offset;

const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), max);

const inRange = (index: number, list: unknown[]) => Number.isInteger(index) && index >= 0 && index < list.length;
