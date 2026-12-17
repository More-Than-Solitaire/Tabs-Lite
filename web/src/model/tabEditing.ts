/**
 * The visual editor's edits that move the cursor or follow a chord: each returns the new document
 * with where the edit ended up, so the editor doesn't have to work that out from how the edit is made.
 */
import { TAB_END, TAB_START } from './markup';
import {
  appendEmptyLine,
  chordLine,
  editLineText,
  insertLineAfter,
  moveChord,
  splitLine,
  type LineAddress,
  type TabDocument,
} from './tabDocument';
import { parseLine, serializeLine } from './tabMarkup';

/** Splits a line at `offset`. Returns the address of its second half, where typing goes on. */
export function splitLineAt(document: TabDocument, address: LineAddress, offset: number): [TabDocument, LineAddress] {
  return [splitLine(document, address, offset), { ...address, line: address.line + 1 }];
}

/**
 * Pastes several lines of `text` over the characters from `start` to `end` of a line, reading chord tags
 * and tablature as markup. Returns the address of the last line and the cursor after the paste, or null
 * if it's only one line, which the text field can paste itself.
 */
export function pasteLines(document: TabDocument, address: LineAddress, start: number, end: number, text: string): [TabDocument, LineAddress, number] | null {
  // everything goes in one block, so block tags would be left in the text
  const pasted = text.replace(/\r\n?/g, '\n').replaceAll(TAB_START, '').replaceAll(TAB_END, '').replace(/\n$/, '').split('\n');
  const line = document.blocks[address.block]?.lines[address.line];
  if (!line || pasted.length < 2) return null;

  const [split] = splitLineAt(editLineText(document, address, line.text.slice(0, start) + line.text.slice(end)), address, start);
  const [before, after] = split.blocks[address.block].lines.slice(address.line, address.line + 2).map(serializeLine);
  const last = pasted[pasted.length - 1];
  const lines = [before + pasted[0], ...pasted.slice(1, -1), last + after].map(parseLine);
  const blocks = split.blocks.map((block, i) =>
    i === address.block ? { ...block, lines: [...block.lines.slice(0, address.line), ...lines, ...block.lines.slice(address.line + 2)] } : block,
  );
  return [{ blocks }, { ...address, line: address.line + lines.length - 1 }, parseLine(last).text.length];
}

/** Inserts a section header (e.g. `[Chorus]`) and an empty line after `after`. Returns the empty line's address. */
export function insertSection(document: TabDocument, after: LineAddress, sectionName: string): [TabDocument, LineAddress] {
  const header = { ...after, line: after.line + 1 };
  const firstLine = { ...header, line: header.line + 1 };
  const withHeader = insertLineAfter(document, after, chordLine(`[${sectionName}]`));
  return [insertLineAfter(withHeader, header, chordLine('')), firstLine];
}

/** Appends an empty line to the document. Returns its address. */
export function appendLine(document: TabDocument): [TabDocument, LineAddress] {
  const appended = appendEmptyLine(document);
  const block = appended.blocks.length - 1;
  return [appended, { block, line: appended.blocks[block].lines.length - 1 }];
}

/**
 * Moves a chord by `delta` characters. Returns the chord's index afterwards, since the line's chords
 * are kept in order of their offsets: it lands after the chords before it that share its new offset.
 */
export function moveChordBy(document: TabDocument, address: LineAddress, chordIndex: number, delta: number): [TabDocument, number] {
  const line = document.blocks[address.block]?.lines[address.line];
  const chord = line?.kind === 'chord' ? line.chords[chordIndex] : undefined;
  if (line?.kind !== 'chord' || !chord) return [document, chordIndex];
  const offset = Math.max(0, chord.offset + delta);
  const before = line.chords.filter((c, i) => i !== chordIndex && (c.offset < offset || (c.offset === offset && i < chordIndex)));
  return [moveChord(document, address, chordIndex, delta), before.length];
}
