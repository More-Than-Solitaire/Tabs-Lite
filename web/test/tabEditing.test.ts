import { describe, expect, it } from 'vitest';
import { chordLine, rawLine, type EditorLine, type LineAddress, type TabDocument } from '../src/model/tabDocument';
import { appendLine, insertSection, moveChordBy, pasteLines, splitLineAt } from '../src/model/tabEditing';

const doc = (...lines: EditorLine[]): TabDocument => ({ blocks: [{ inTab: true, lines }] });

const lineAt = (d: TabDocument, address: LineAddress) => d.blocks[address.block].lines[address.line];

const chordNames = (d: TabDocument, address: LineAddress) => {
  const line = lineAt(d, address);
  if (line.kind !== 'chord') throw new Error('not a chord line');
  return line.chords.map((c) => `${c.name}@${c.offset}`);
};

describe('tabEditing', () => {
  it('pastes several lines into a line, over the selection', () => {
    const d = doc(chordLine('Hello old world', [{ offset: 10, name: 'G' }]), chordLine('end'));
    const [pasted, address, cursor] = pasteLines(d, { block: 0, line: 0 }, 6, 9, '[tab]new\r\n{ch:Am}big\r\ne|--3--|\r\nlast[/tab]\r\n')!;
    expect(pasted.blocks[0].lines).toEqual([
      chordLine('Hello new'),
      chordLine('big', [{ offset: 0, name: 'Am' }]),
      rawLine('e|--3--|'),
      chordLine('last world', [{ offset: 5, name: 'G' }]),
      chordLine('end'),
    ]);
    expect([address, cursor]).toEqual([{ block: 0, line: 3 }, 4]);
  });

  it('leaves pasting a single line to the text field', () => {
    expect(pasteLines(doc(chordLine('')), { block: 0, line: 0 }, 0, 0, 'one line\n')).toBeNull();
  });

  it('returns the second half of a split line', () => {
    const [split, focus] = splitLineAt(doc(chordLine('hello world'), chordLine('next')), { block: 0, line: 0 }, 6);
    expect(focus).toEqual({ block: 0, line: 1 });
    expect(lineAt(split, focus).text).toBe('world');
  });

  it('returns the empty line after a new section header', () => {
    const after = { block: 0, line: 0 };
    const [withSection, focus] = insertSection(doc(chordLine('verse'), chordLine('more')), after, 'Chorus');
    expect(withSection.blocks[0].lines.map((l) => l.text)).toEqual(['verse', '[Chorus]', '', 'more']);
    expect(lineAt(withSection, focus).text).toBe('');
    expect(focus).toEqual({ block: 0, line: 2 });
  });

  it('returns the appended line, in the last block', () => {
    const document: TabDocument = { blocks: [{ inTab: true, lines: [chordLine('a')] }, { inTab: false, lines: [rawLine('b'), rawLine('c')] }] };
    const [appended, focus] = appendLine(document);
    expect(focus).toEqual({ block: 1, line: 2 });
    expect(lineAt(appended, focus)).toEqual(chordLine(''));
  });

  it('follows a moved chord past the chord it crosses', () => {
    const address = { block: 0, line: 0 };
    const document = doc(chordLine('hello', [{ offset: 0, name: 'C' }, { offset: 1, name: 'G' }]));
    const [moved, index] = moveChordBy(document, address, 0, 2);
    expect(chordNames(moved, address)).toEqual(['G@1', 'C@2']);
    expect(index).toBe(1);
  });

  it('tells two equal chords at one offset apart', () => {
    const address = { block: 0, line: 0 };
    const document = doc(chordLine('hello', [{ offset: 1, name: 'G' }, { offset: 2, name: 'G' }, { offset: 4, name: 'Am' }]));
    // the second G moves onto the first: it stays after it
    const [onto, index] = moveChordBy(document, address, 1, -1);
    expect(chordNames(onto, address)).toEqual(['G@1', 'G@1', 'Am@4']);
    expect(index).toBe(1);
    // and the first G, moved right, lands before the second
    expect(moveChordBy(document, address, 0, 1)[1]).toBe(0);
  });

  it('keeps the index of a chord that is already at the start of the line', () => {
    const address = { block: 0, line: 0 };
    const document = doc(chordLine('hello', [{ offset: 0, name: 'C' }, { offset: 3, name: 'G' }]));
    expect(moveChordBy(document, address, 0, -1)).toEqual([document, 0]);
  });
});
