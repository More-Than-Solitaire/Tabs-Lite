import { describe, expect, it } from 'vitest';
import { diffLines, type DiffRow } from '../src/model/tabDiff';

/** Rows as text: `-`, `+` or two spaces, with chords as (G) and what differs in «» */
const shown = (rows: DiffRow[]) =>
  rows.map((row) => {
    if (row.kind === 'gap') return `… ${row.lines}`;
    const text = row.parts
      .map((p) => (p.isChord ? `(${p.text})` : p.text))
      .map((t, i) => (row.parts[i].changed && row.kind !== 'same' ? `«${t}»` : t))
      .join('');
    return `${{ same: ' ', removed: '-', added: '+' }[row.kind]} ${text}`;
  });

describe('diffLines', () => {
  it('shows the old and new version of a changed line, marking the words that differ', () => {
    expect(shown(diffLines('[Verse]\nHello darknes my old friend', '[Verse]\nHello darkness my old friend'))).toEqual([
      '  [Verse]',
      '- Hello «darknes» my old friend',
      '+ Hello «darkness» my old friend',
    ]);
  });

  it('marks a chord that was replaced or moved, in either way of writing chords', () => {
    expect(shown(diffLines('[tab]{ch:G}Hello my {ch:C}friend[/tab]', '[tab]{ch:G}Hello my {ch:D}friend[/tab]'))).toEqual([
      '- (G)Hello my «(C)»friend',
      '+ (G)Hello my «(D)»friend',
    ]);
    expect(shown(diffLines('[ch]G[/ch]    [ch]C[/ch]', '[ch]G[/ch]  [ch]C[/ch]'))).toEqual(['- (G)«    »(C)', '+ (G)«  »(C)']);
  });

  it("doesn't mark words that happen to be in both of two different lines", () => {
    expect(shown(diffLines('the end of all things is near', 'here comes the sun little darling'))).toEqual([
      '- «the end of all things is near»',
      '+ «here comes the sun little darling»',
    ]);
  });

  it('shows added and removed lines, and leaves out lines far from any change', () => {
    const lines = Array.from({ length: 20 }, (_, i) => `line ${i}`);
    const after = [...lines.slice(0, 10), 'new line', ...lines.slice(10, 19)];
    expect(shown(diffLines(lines.join('\n'), after.join('\n')))).toEqual([
      '… 7', '  line 7', '  line 8', '  line 9', '+ «new line»', '  line 10', '  line 11', '  line 12', '… 3', '  line 16', '  line 17', '  line 18', '- «line 19»',
    ]);
  });

  it('is empty when only spaces at line ends or the kind of line break differ', () => {
    expect(diffLines('a  \r\nb\n\n', 'a\nb')).toEqual([]);
    expect(diffLines('', ' ')).toEqual([]);
  });

  it('compares with nothing, and rewrites of thousands of lines without hanging', () => {
    expect(shown(diffLines('', 'Standard tuning'))).toEqual(['+ «Standard tuning»']);
    const many = (prefix: string) => Array.from({ length: 3000 }, (_, i) => `${prefix}${i}`).join('\n');
    expect(diffLines(many('a'), many('b'))).toHaveLength(6000);
  });
});
