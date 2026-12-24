import { describe, expect, it } from 'vitest';
import {
  addChord,
  chordColumns,
  chordLine,
  chordSuggestions,
  deleteLine,
  editLineText,
  emptyDocument,
  insertSectionAfter,
  mergeWithPrevious,
  moveChord,
  rawLine,
  removeChord,
  renameChord,
  splitLine,
  usedChords,
  type EditorLine,
  type LineAddress,
  type TabDocument,
} from '../src/model/tabDocument';

// Ported from the app's TabDocumentOpsTest.

const first: LineAddress = { block: 0, line: 0 };

const doc = (...lines: EditorLine[]): TabDocument => ({ blocks: [{ inTab: true, lines }] });

const lineAt = (d: TabDocument, address: LineAddress = first) => d.blocks[address.block].lines[address.line];

const chordsAt = (d: TabDocument, address: LineAddress = first) => {
  const line = lineAt(d, address);
  if (line.kind !== 'chord') throw new Error('not a chord line');
  return line.chords;
};

describe('tabDocument', () => {
  it('shifts a chord when typing before it', () => {
    const d = editLineText(doc(chordLine('hello world', [{ offset: 6, name: 'G' }])), first, 'hello big world');
    expect(chordsAt(d)).toEqual([{ offset: 10, name: 'G' }]);
  });

  it('keeps a chord when typing after it', () => {
    const d = editLineText(doc(chordLine('hello world', [{ offset: 0, name: 'C' }])), first, 'hello world!');
    expect(chordsAt(d)).toEqual([{ offset: 0, name: 'C' }]);
  });

  it('puts text typed at the end under a trailing chord', () => {
    const d = editLineText(doc(chordLine('Even if the ', [{ offset: 12, name: 'F' }])), first, 'Even if the s');
    expect(chordsAt(d)).toEqual([{ offset: 12, name: 'F' }]);
  });

  it('moves chords over deleted characters to the edit start', () => {
    const d = editLineText(
      doc(
        chordLine('abcdef', [
          { offset: 3, name: 'G' },
          { offset: 5, name: 'D' },
        ]),
      ),
      first,
      'abf',
    );
    expect(chordsAt(d)).toEqual([
      { offset: 2, name: 'G' },
      { offset: 2, name: 'D' },
    ]);
  });

  it('adds, moves, renames and removes chords', () => {
    let d = doc(chordLine('abc'));
    d = addChord(d, first, 2, ' Am ');
    d = addChord(d, first, 0, 'C');
    expect(chordsAt(d)).toEqual([
      { offset: 0, name: 'C' },
      { offset: 2, name: 'Am' },
    ]);
    d = moveChord(d, first, 0, -1);
    expect(chordsAt(d)[0]).toEqual({ offset: 0, name: 'C' });
    d = moveChord(d, first, 0, 3);
    expect(chordsAt(d)).toEqual([
      { offset: 2, name: 'Am' },
      { offset: 3, name: 'C' },
    ]);
    d = renameChord(d, first, 0, 'A{m}');
    expect(chordsAt(d)[0]).toEqual({ offset: 2, name: 'Am' });
    d = removeChord(d, first, 0);
    expect(chordsAt(d)).toEqual([{ offset: 3, name: 'C' }]);
    expect(addChord(d, first, 1, ' {} ')).toEqual(d);
    expect(usedChords(addChord(d, first, 0, 'G'))).toEqual(['G', 'C']);
  });

  it('carries chords through split and merge', () => {
    const original = doc(
      chordLine('hello world', [
        { offset: 0, name: 'C' },
        { offset: 6, name: 'G' },
      ]),
    );
    const split = splitLine(original, first, 6);
    expect(lineAt(split, first)).toEqual(chordLine('hello ', [{ offset: 0, name: 'C' }]));
    expect(lineAt(split, { block: 0, line: 1 })).toEqual(chordLine('world', [{ offset: 0, name: 'G' }]));
    expect(mergeWithPrevious(split, { block: 0, line: 1 })).toEqual(original);
  });

  it('merges across blocks and deletes the emptied block', () => {
    const d: TabDocument = {
      blocks: [
        { inTab: false, lines: [chordLine('a')] },
        { inTab: true, lines: [chordLine('b')] },
      ],
    };
    const merged = mergeWithPrevious(d, { block: 1, line: 0 });
    expect(merged).toEqual({ blocks: [{ inTab: false, lines: [chordLine('ab')] }] });
    expect(mergeWithPrevious(merged, first)).toEqual(merged);
  });

  it('leaves an empty document after deleting the last line', () => {
    expect(deleteLine(doc(chordLine('x')), first)).toEqual(emptyDocument());
  });

  it('inserts a section header and then an empty line', () => {
    const d = insertSectionAfter(doc(chordLine('x')), first, 'Chorus');
    expect(d.blocks[0].lines).toEqual([chordLine('x'), chordLine('[Chorus]'), chordLine('')]);
  });

  it('suggests used chords first, then common ones, by prefix', () => {
    expect(chordSuggestions('', ['Am', 'F']).slice(0, 4)).toEqual(['Am', 'F', 'C', 'D']);
    expect(chordSuggestions('', [])).toHaveLength(18);
    expect(chordSuggestions('bb', [])).toEqual(['Bb', 'Bbm', 'Bb7', 'Bbm7', 'Bbmaj7', 'Bbsus2', 'Bbsus4', 'Bbadd9', 'Bbdim', 'Bbaug']);
    expect(chordSuggestions(' f#m', ['F#m7b5'])).toEqual(['F#m7b5', 'F#m', 'F#m7', 'F#maj7']);
  });

  it('edits raw lines verbatim', () => {
    const d = addChord(editLineText(doc(rawLine('e|--0--|')), first, 'e|--3--|'), first, 0, 'C');
    expect(lineAt(d)).toEqual(rawLine('e|--3--|'));
  });
});

describe('chordColumns', () => {
  it('keeps chords above their offsets when there is room', () => {
    expect(chordColumns([{ offset: 0, name: 'Em7' }, { offset: 10, name: 'G' }])).toEqual([0, 10]);
  });

  it('moves crowded chords right so they do not overlap', () => {
    // {ch:Em7}   {ch:G}   {ch:Dsus4}   {ch:A7sus4}  x4
    const chords = [
      { offset: 0, name: 'Em7' },
      { offset: 3, name: 'G' },
      { offset: 6, name: 'Dsus4' },
      { offset: 9, name: 'A7sus4' },
    ];
    expect(chordColumns(chords)).toEqual([0, 4, 6, 12]);
  });

  it('follows characters wider than a column', () => {
    // Japanese lyrics, each character about 1.8 columns wide
    const chords = [{ offset: 0, name: 'C' }, { offset: 5, name: 'Am' }, { offset: 6, name: 'G' }];
    expect(chordColumns(chords, (offset) => offset * 1.8)).toEqual([0, 9, 12]);
  });

  it('answers by index even when chords are out of order', () => {
    expect(chordColumns([{ offset: 5, name: 'D' }, { offset: 0, name: 'Cadd9' }])).toEqual([6, 0]);
  });
});
