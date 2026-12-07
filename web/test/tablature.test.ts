import { describe, expect, it } from 'vitest';
import { transposeTablature } from '../src/model/tablature';

// Ported from the app's TablatureTransposeTest; keep them in step.
/** Transposes `lines` as one `[tab]` block */
const transpose = (lines: string[], halfSteps: number) =>
  transposeTablature(`[tab]${lines.join('\n')}[/tab]`, halfSteps).slice('[tab]'.length, -'[/tab]'.length).split('\n');
const transposeRaw = (lines: string[], halfSteps: number) => transposeTablature(lines.join('\n'), halfSteps).split('\n');

describe('transposeTablature', () => {
  it('moves frets on the same string', () => {
    expect(transpose(['e|---3---5---|', 'B|-1---1-----|'], 2)).toEqual(['e|---5---7---|', 'B|-3---3-----|']);
  });

  it('widens the column on every string when a fret gets wider', () => {
    expect(transpose(['e|--9--|', 'B|--8--|', 'G|-----|'], 2)).toEqual(['e|--11--|', 'B|--10--|', 'G|------|']);
  });

  it('pads a fret that gets narrower so the column keeps its width', () => {
    expect(transpose(['e|--10--|', 'B|--9---|'], -2)).toEqual(['e|--8---|', 'B|--7---|']);
  });

  it('keeps overlapping columns across strings lined up', () => {
    // the B string's 9 sits in the first column of the e string's 10, so the whole column grows to fit 11
    expect(transpose(['e|--10--|', 'B|--9---|', 'G|------|'], 2)).toEqual(['e|--12---|', 'B|--11---|', 'G|-------|']);
  });

  it('keeps tab tags and measures columns without them', () => {
    expect(transposeRaw(['[tab]e|--9-|', 'B|--8-|[/tab]'], 2)).toEqual(['[tab]e|--11-|', 'B|--10-|[/tab]']);
  });

  it('does not treat string names followed by spaces as frets', () => {
    expect(transpose(['G     3-5-5-4-3-3', 'B     7-9-9-8-7-7'], 2)).toEqual([
      'G     5-7--7--6--5-5',
      'B     9-11-11-10-9-9',
    ]);
  });

  it('treats stave lines without bars as tablature', () => {
    expect(transpose(['E:--0-5h7--', '---3---5---'], 2)).toEqual(['E:--2-7h9--', '---5---7---']);
  });

  it('leaves chord charts outside a tab block alone', () => {
    const chart = ['G     3-5-5-4-3-3', 'Cm    8-10-10-8-8-8'];
    expect(transposeRaw(chart, 2)).toEqual(chart);
  });

  it('leaves tablature outside a tab block alone', () => {
    expect(transposeRaw(['e|--3--|', 'B|--1--|'], 2)).toEqual(['e|--3--|', 'B|--1--|']);
  });

  it('transposes every stave in a tab block', () => {
    expect(transposeRaw(['[tab]e|--3--|', '', 'e|--5--|[/tab]', 'e|--3--|'], 2)).toEqual([
      '[tab]e|--5--|',
      '',
      'e|--7--|[/tab]',
      'e|--3--|',
    ]);
  });

  it('goes an octave lower for large shifts when the frets allow it', () => {
    // up 10 half steps is the same note as down 2
    expect(transpose(['e|--5--7--|'], 10)).toEqual(['e|--3--5--|']);
  });

  it('keeps a large shift going up when there are open strings', () => {
    expect(transpose(['e|--0--2--|'], 10)).toEqual(['e|--10--12--|']);
  });

  it('goes up instead when a negative shift would go below zero', () => {
    // down 1 from an open string is up 11
    expect(transpose(['e|--0--2--|'], -1)).toEqual(['e|--11--13--|']);
    expect(transpose(['e|--3--5--|'], -1)).toEqual(['e|--2--4--|']);
  });

  it('keeps techniques and muted notes', () => {
    expect(transpose(['e|--3h5p3--5/7--x--(5)--|'], 2)).toEqual(['e|--5h7p5--7/9--x--(7)--|']);
  });

  it('does not treat repeat counts as frets', () => {
    expect(transpose(['e|--3--| x4'], 2)).toEqual(['e|--5--| x4']);
    expect(transpose(['e|--3--|(4x)'], 2)).toEqual(['e|--5--|(4x)']);
  });

  it('keeps chord tags inside a line next to their notes', () => {
    expect(transpose(['e|--{ch:Em7}9--|', 'B|--8--|'], 2)).toEqual(['e|--{ch:Em7}11--|', 'B|--10--|']);
    expect(transpose(['e|--9--{ch:G}3--|', 'B|--8--1--|'], 2)).toEqual(['e|--11--{ch:G}5--|', 'B|--10--3--|']);
  });

  it('leaves lyrics and chords alone', () => {
    const content = ['[Verse 1]', '[tab]{ch:C}Hello 3-4 {ch:G}world[/tab]', 'Capo on 2', 'Intro: 1-2-3-4', '[tab]e|--3--|[/tab]'];
    expect(transposeRaw(content, 2)).toEqual([...content.slice(0, -1), '[tab]e|--5--|[/tab]']);
  });

  it('leaves the content unchanged with no transposition', () => {
    const content = '[tab]e|--10--|\nB|--9---|[/tab]';
    expect(transposeTablature(content, 0)).toBe(content);
    expect(transposeTablature(content, 12)).toBe(content);
  });

  it('keeps Windows line endings', () => {
    expect(transposeTablature('[tab]e|--9-|\r\nB|--8-|[/tab]\r\nlyrics', 2)).toBe('[tab]e|--11-|\r\nB|--10-|[/tab]\r\nlyrics');
  });

  it('lines up separate staves separately but gives them one shift', () => {
    expect(transpose(['e|--9-|', '', 'e|--0--|'], 2)).toEqual(['e|--11-|', '', 'e|--2--|']);
  });
});
