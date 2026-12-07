import { describe, expect, it } from 'vitest';
import { transposeTablature } from '../src/model/tablature';

// Ported from the app's TablatureTransposeTest; keep them in step.
const transpose = (lines: string[], halfSteps: number) => transposeTablature(lines.join('\n'), halfSteps).split('\n');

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
    expect(transpose(['[tab]e|--9-|', 'B|--8-|[/tab]'], 2)).toEqual(['[tab]e|--11-|', 'B|--10-|[/tab]']);
  });

  // renames chords one half step up, with sharps, like transposeChord
  const upOne: Record<string, string> = { G: 'G#', B: 'C', C: 'C#', Cm: 'C#m', Am: 'A#m' };
  const chart = (lines: string[], halfSteps: number, rename: (chord: string) => string) =>
    transposeTablature(lines.join('\n'), halfSteps, rename).split('\n');

  it('transposes chord chart rows as chord shapes and renames them', () => {
    // Radiohead, Creep: each row is its own chord shape, renamed to match the song's chords
    expect(
      chart(['G       3-5-5-4-3-3', 'B       7-9-9-8-7-7', 'C       8-10-10-9-8-8', 'Cm      8-10-10-8-8-8'], 1, (c) => upOne[c]),
    ).toEqual(['G#      4-6-6-5-4-4', 'C       8-10-10-9-8-8', 'C#      9-11-11-10-9-9', 'C#m     9-11-11-9-9-9']);
  });

  it('moves chord chart rows an octave lower when their frets allow it', () => {
    expect(chart(['A  5-7-7-6-5-5'], 10, () => 'G')).toEqual(['G  3-5-5-4-3-3']);
    // an open string can't go lower, so this shape goes up
    expect(chart(['A  x-0-2-2-1-0'], 10, () => 'G')).toEqual(['G  x-10-12-12-11-10']);
  });

  it('keeps chord chart rows written one character per string in that form', () => {
    expect(chart(['[tab]Am  x02210[/tab]'], 1, (c) => upOne[c])).toEqual(['[tab]A#m x13321[/tab]']);
    // until a fret reaches 10
    expect(chart(['D   xx0232'], 8, () => 'Bb')).toEqual(['Bb  x-x-8-10-11-10']);
  });

  it('leaves chord tags in chord chart rows for the chord transposer', () => {
    // the space after the tag is measured with the name it'll get, so the frets stay where they were
    expect(chart(['{ch:G}  3-5-5-4-3-3'], 1, () => 'G#')).toEqual(['{ch:G} 4-6-6-5-4-4']);
  });

  it('treats a row that looks like a chord shape next to tablature as a string', () => {
    expect(chart(['e|--3--|', 'B 1-3-1-3-1-3'], 2, () => 'renamed')).toEqual(['e|--5--|', 'B 3-5-3-5-3-5']);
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
    const content = ['[Verse 1]', '[tab]{ch:C}Hello 3-4 {ch:G}world[/tab]', 'Capo on 2', 'Intro: 1-2-3-4', 'e|--3--|'];
    expect(transpose(content, 2)).toEqual([...content.slice(0, -1), 'e|--5--|']);
  });

  it('leaves the content unchanged with no transposition', () => {
    const content = 'e|--10--|\nB|--9---|';
    expect(transposeTablature(content, 0)).toBe(content);
    expect(transposeTablature(content, 12)).toBe(content);
  });

  it('keeps Windows line endings', () => {
    expect(transposeTablature('e|--9-|\r\nB|--8-|\r\nlyrics', 2)).toBe('e|--11-|\r\nB|--10-|\r\nlyrics');
  });

  it('lines up separate staves separately but gives them one shift', () => {
    expect(transpose(['e|--9-|', '', 'e|--0--|'], 2)).toEqual(['e|--11-|', '', 'e|--2--|']);
  });
});
