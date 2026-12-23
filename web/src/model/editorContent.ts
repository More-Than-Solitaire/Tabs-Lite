/**
 * The tab content as the visual editor edits it: one document of lines, split into sections of text to
 * write in and staves of tablature. Port of the app's `EditorContent.kt`; keep the two in step.
 *
 * Text is edited a whole section at a time (`editSection`), as a textarea reports it, and chords stay
 * above the character they were placed on. Convert from and to markup with `contentFromMarkup` and
 * `contentToMarkup`. Every operation returns new content; one that can't apply returns it unchanged.
 */
import { chordLine, emptyDocument, isBlankLine, isSectionHeader, rawLine, sanitizeChordName, shiftChords, type EditorBlock, type EditorLine, type PlacedChord, type TabDocument } from './tabDocument';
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

/** Whether a click above the letters of `line` adds a chord; above a heading or an empty line it's meant to place the cursor */
export function clickAddsChord(content: EditorContent, line: number): boolean {
  const editorLine = content.lines[line]?.line;
  return editorLine?.kind === 'chord' && !isBlankLine(editorLine) && !isSectionHeader(editorLine);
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
 * matching kind of section.
 */
export function editSection(content: EditorContent, sectionIndex: number, newText: string): EditorContent {
  const section = content.sections[sectionIndex];
  if (!section) return content;
  const old = content.lines.slice(section.start, section.end);
  const newOrigin = old[0]?.origin ?? neighbourOrigin(content, section.start);
  const edited = editLines(old, newText, newOrigin).map((line) => reclassify(content, line));
  return editorContent([...content.lines.slice(0, section.start), ...edited, ...content.lines.slice(section.end)]);
}

export function addChordAt(content: EditorContent, line: number, column: number, name: string): EditorContent {
  const cleanName = sanitizeChordName(name);
  if (!cleanName) return content;
  return updateChordLine(content, line, (l) => ({ ...l, chords: [...l.chords, { offset: Math.max(0, column), name: cleanName }].sort(byOffset) }));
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
      for (let i = chordIndex + 1; i < offsets.length; i++) offsets[i] = Math.max(offsets[i], offsets[i - 1] + 1);
    } else {
      for (let i = chordIndex - 1; i >= 0; i--) offsets[i] = Math.min(offsets[i], offsets[i + 1] - 1);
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
  const column = Math.max(0, to.column);
  if (to.line === line && column === chord.offset) return content;
  return updateChordLine(removeChordAt(content, line, chordIndex), to.line, (l) => {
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

/** Remove the lines from `start` up to `end` */
export function removeLines(content: EditorContent, start: number, end: number): EditorContent {
  if (start < 0 || start > end || end > content.lines.length) return content;
  return editorContent([...content.lines.slice(0, start), ...content.lines.slice(end)]);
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
 * New lines join the block of the line the edit started on, or `newOrigin` if there were no lines.
 */
export function editLines(old: DocLine[], newText: string, newOrigin: LineOrigin): DocLine[] {
  const oldText = old.map(({ line }) => line.text).join('\n');
  if (oldText === newText && old.length > 0) return old;
  const newTexts = newText.split('\n');
  if (old.length === 0) return newTexts.map((text) => ({ line: chordLine(text), origin: newOrigin }));

  const [prefix, suffix] = commonAffix(oldText, newText);
  const oldEnd = oldText.length - suffix;
  const newEnd = newText.length - suffix;

  const start = positionIn(oldText, 0, prefix);
  const oldStop = positionIn(oldText, 0, oldEnd);
  const newStop = positionIn(newText, 0, newEnd);
  const first = start.line;
  const replacedSpansLines = oldText.substring(prefix, oldEnd).includes('\n');
  const startsAtLineEnd = start.column === old[first].line.text.length;

  const chordsByLine: PlacedChord[][] = Array.from({ length: newStop.line - first + 1 }, () => []);
  const chordsOf = (i: number) => {
    const line = old[i].line;
    return line.kind === 'chord' ? line.chords : [];
  };

  if (first === oldStop.line && first === newStop.line) {
    // the edit is within one line
    chordsByLine[0].push(...shiftChords(old[first].line.text, newTexts[first], chordsOf(first)));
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

  const origin = old[first].origin;
  const middle: DocLine[] = [];
  for (let i = first; i <= newStop.line; i++) {
    const previous = i <= oldStop.line ? old[i]?.line : undefined;
    const chords = [...chordsByLine[i - first]].sort(byOffset);
    // raw lines (tablature) stay raw; whether they still are tablature is decided afterwards
    const line = previous?.kind === 'raw' && chords.length === 0 ? rawLine(newTexts[i]) : chordLine(newTexts[i], chords);
    middle.push({ line, origin });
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
    const origin = docLine.origin.inTab ? docLine.origin : { block: nextBlockId(content), inTab: true };
    return { line: rawLine(serializeLine(line)), origin };
  }
  if (line.kind === 'raw' && !isTablatureLine(line.text)) return { ...docLine, line: parseLine(line.text) };
  return docLine;
}

/** For lines added at `index` with nothing to replace: the block of the line before, or a new `[tab]` block */
function neighbourOrigin(content: EditorContent, index: number): LineOrigin {
  const before = content.lines[index - 1]?.origin;
  return before?.inTab ? before : { block: nextBlockId(content), inTab: true };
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

/** The lengths of the longest common prefix and (not overlapping it) suffix of two strings */
function commonAffix(a: string, b: string): [number, number] {
  const max = Math.min(a.length, b.length);
  let prefix = 0;
  while (prefix < max && a[prefix] === b[prefix]) prefix++;
  let suffix = 0;
  while (suffix < max - prefix && a[a.length - 1 - suffix] === b[b.length - 1 - suffix]) suffix++;
  return [prefix, suffix];
}

const sameOrigin = (a: LineOrigin, b: LineOrigin) => a.block === b.block && a.inTab === b.inTab;

const byOffset = (a: PlacedChord, b: PlacedChord) => a.offset - b.offset;

const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), max);

const inRange = (index: number, list: unknown[]) => Number.isInteger(index) && index >= 0 && index < list.length;
