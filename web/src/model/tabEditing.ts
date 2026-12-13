/**
 * The visual editor's edits that move the cursor or follow a chord: each returns the new document
 * with where the edit ended up, so the editor doesn't have to work that out from how the edit is made.
 */
import {
  appendEmptyLine,
  chordLine,
  insertLineAfter,
  moveChord,
  splitLine,
  type LineAddress,
  type TabDocument,
} from './tabDocument';

/** Splits a line at `offset`. Returns the address of its second half, where typing goes on. */
export function splitLineAt(document: TabDocument, address: LineAddress, offset: number): [TabDocument, LineAddress] {
  return [splitLine(document, address, offset), { ...address, line: address.line + 1 }];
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
