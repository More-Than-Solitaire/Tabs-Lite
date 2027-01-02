import { describe, expect, it } from 'vitest';
import { EmptyTabFileError, formOfTab, MAX_TAB_FILE_BYTES, readTabFile, songOfTabFile, tabFileProblem } from '../src/model/tabFile';
import { parseTabContent } from '../src/model/tabContent';
import { parseMarkup, serializeMarkup } from '../src/model/tabMarkup';

// Ported from the import cases of the app's TabFileTest. The app's exports, which this file doesn't
// write, are written out as text here.

/** Content as the editor writes it */
const sample = [
  '[Verse 1]',
  '[tab]      {ch:Bb}Even if the {ch:F}sun refused to shine[/tab]',
  '[tab]Even if we {ch:Gm}lived in different {ch:F}times[/tab]',
  '',
  '[Chorus]',
  '{ch:C}   {ch:G}',
  '',
  '[tab]e|-----0-----|',
  'B|---1---1---|[/tab]',
  '[tab]Outro: {ch:C}[/tab]',
].join('\n');

/** The app's ChordPro export of `sample` (TabFile.toChordPro(sample, "Even If", "Someone", 2)) */
const sampleChordPro = [
  '{title: Even If}',
  '{artist: Someone}',
  '{capo: 2}',
  '',
  '{comment: Verse 1}',
  '[Bb]Even if the [F]sun refused to shine',
  'Even if we [Gm]lived in different [F]times',
  '',
  '{comment: Chorus}',
  '[C]   [G]',
  '',
  '{start_of_tab}',
  'e|-----0-----|',
  'B|---1---1---|',
  '{end_of_tab}',
  'Outro: [C]',
  '',
].join('\n');

/** The app's Ultimate Guitar export of `sample` (TabFile.toUgMarkup(sample)) */
const sampleUg = [
  '[Verse 1]',
  '[tab]      [ch]Bb[/ch]          [ch]F[/ch]',
  '      Even if the sun refused to shine[/tab]',
  '[tab]           [ch]Gm[/ch]                 [ch]F[/ch]',
  'Even if we lived in different times[/tab]',
  '',
  '[Chorus]',
  '[ch]C[/ch]   [ch]G[/ch]',
  '',
  '[tab]e|-----0-----|',
  'B|---1---1---|[/tab]',
  '[tab]       [ch]C[/ch]',
  'Outro:[/tab]',
].join('\n');

/** The app's plain text export of `sample` (TabFile.toPlainText(sample)) */
const samplePlainText = [
  '[Verse 1]',
  '      Bb          F',
  '      Even if the sun refused to shine',
  '           Gm                 F',
  'Even if we lived in different times',
  '',
  '[Chorus]',
  'C   G',
  '',
  'e|-----0-----|',
  'B|---1---1---|',
  '       C',
  'Outro:',
].join('\n');

function canonical(content: string): string {
  return serializeMarkup(parseMarkup(content));
}

describe('readTabFile', () => {
  it('keeps chord charts from a ChordPro tab section lined up', () => {
    const chordPro = '{start_of_tab}\nG     3-5-5-4-3-3\nCm    8-10-10-8-8-8\n{end_of_tab}\n{comment: Intro}\n';
    expect(readTabFile(chordPro).content).toBe('[tab]G     3-5-5-4-3-3\nCm    8-10-10-8-8-8[/tab]\n[Intro]');
  });

  it('merges Ultimate Guitar chord lines into the lyrics below', () => {
    const ug = '[Intro]\n[ch]C[/ch] [ch]Em[/ch]\n[tab][ch]C[/ch]                [ch]Em[/ch]\nSome words here and more words[/tab]';
    const expected = '[Intro]\n{ch:C} {ch:Em}\n[tab]{ch:C}Some words here a{ch:Em}nd more words[/tab]';
    expect(readTabFile(ug)).toEqual({ content: expected, capo: null });
  });

  it('pads Ultimate Guitar lyrics shorter than their chords', () => {
    expect(readTabFile('[tab]     [ch]G[/ch]\nHi[/tab]').content).toBe('[tab]Hi   {ch:G}[/tab]');
  });

  it('reads the app’s Ultimate Guitar export back', () => {
    // the leading spaces of a [tab] block aren't shown, and the editor drops them
    expect(canonical(readTabFile(sampleUg).content)).toBe(canonical(sample));
  });

  it('reads ChordPro directives, sections and tablature', () => {
    const chordPro = [
      '{title: Song}',
      '{capo: 3}',
      '# a comment',
      '{start_of_chorus}',
      '[G]Hello [C]world',
      '{end_of_chorus}',
      '',
      '{c: Bridge}',
      'Plain lyric',
      '{sot}',
      'e|--0--|',
      '{eot}',
    ].join('\n');
    const expected = ['[Chorus]', '[tab]{ch:G}Hello {ch:C}world[/tab]', '', '[Bridge]', 'Plain lyric', '[tab]e|--0--|[/tab]'].join('\n');
    expect(readTabFile(chordPro)).toEqual({ content: expected, capo: 3 });
  });

  it('recognizes ChordPro without directives by its chords', () => {
    expect(readTabFile('[Am]Hello [F]there').content).toBe('[tab]{ch:Am}Hello {ch:F}there[/tab]');
  });

  it('reads chords spelled out as chords', () => {
    expect(readTabFile('[Cmajor]Hello [Aminor]there').content).toBe('[tab]{ch:Cmajor}Hello {ch:Aminor}there[/tab]');
    expect(readTabFile('{title: Creep}\n[Aminor]').content).toBe('{ch:Aminor}');
  });

  it('keeps bracketed words as text and lines of only chords inline', () => {
    const chordPro = '{title: Creep}\n[Chorus] (play loud)\n[Cm](x3)\n[G] [B] [Cmaj7]';
    const expected = '[Chorus] (play loud)\n[tab]{ch:Cm}(x3)[/tab]\n{ch:G} {ch:B} {ch:Cmaj7}';
    expect(readTabFile(chordPro).content).toBe(expected);
  });

  it('reads the app’s ChordPro export back', () => {
    const imported = readTabFile(sampleChordPro);
    expect(imported.capo).toBe(2);
    // the app's markup merges [tab] blocks next to each other, which the web's keeps apart: the lines are the same
    const lines = (content: string) => parseTabContent(content).blocks.flatMap((block): unknown[] => block.lines);
    expect(lines(imported.content)).toEqual(lines(canonical(sample)));
  });

  it('finds chord lines in plain text', () => {
    const plain = '[Verse]\nAm        F\nEven if the sun\nC  G   x2';
    const imported = readTabFile(plain);
    expect(imported.content).toBe('[Verse]\n[tab]{ch:Am}Even if th{ch:F}e sun[/tab]\n[tab]{ch:C}  {ch:G}   x2[/tab]');
    expect(imported.capo).toBeNull();
  });

  it('keeps plain text lines without chords', () => {
    expect(readTabFile('A day in the life\nof a song').content).toBe('A day in the life\nof a song');
  });

  it('takes the app’s markup as it is', () => {
    expect(readTabFile('﻿[tab]{ch:G}Hi[/tab]\r\n').content).toBe('[tab]{ch:G}Hi[/tab]');
  });

  it('rejects a file with no tab in it', () => {
    expect(() => readTabFile('{title: Nothing}\n\n')).toThrow(EmptyTabFileError);
  });

  it('reads every text export of the app', () => {
    for (const written of [sampleChordPro, sampleUg, samplePlainText]) {
      expect(readTabFile(written).content.trim()).not.toBe('');
    }
  });
});

describe('songOfTabFile', () => {
  it('reads a ChordPro title and artist', () => {
    expect(songOfTabFile(sampleChordPro)).toEqual({ title: 'Even If', artist: 'Someone' });
    expect(songOfTabFile('﻿{t: Wonderwall}\r\n{artist:Oasis}\r\n[Em]Today')).toEqual({ title: 'Wonderwall', artist: 'Oasis' });
    expect(songOfTabFile('{title: Wonderwall}\n[Em]Today')).toEqual({ title: 'Wonderwall', artist: null });
  });

  it('has no song for a file without a title', () => {
    expect(songOfTabFile('{artist: Oasis}\n[Em]Today')).toBeNull();
    expect(songOfTabFile(sampleUg)).toBeNull();
  });
});

describe('tabFileProblem', () => {
  it('accepts text', () => {
    expect(tabFileProblem(20, '{title: Song}\n[G]Hi')).toBeNull();
  });

  it('refuses files too big to be a tab', () => {
    expect(tabFileProblem(MAX_TAB_FILE_BYTES + 1, '')).toMatch(/too big/);
  });

  it('refuses PDFs and binary files', () => {
    expect(tabFileProblem(100, '%PDF-1.7\n')).toMatch(/isn’t text/);
    expect(tabFileProblem(100, 'PK\u0003\u0004\0\0')).toMatch(/isn’t text/);
  });
});

describe('formOfTab', () => {
  it('follows what the content has most of', () => {
    expect(formOfTab('{ch:C}Some lyrics\nmore lyrics')).toBe('Chords');
    expect(formOfTab('Intro\ne|--0--|\nB|--1--|')).toBe('Tabs');
    expect(formOfTab('e|--0--|\n{ch:C}Some lyrics\n{ch:G}more lyrics')).toBe('Chords');
    expect(formOfTab('Songs to learn\nbefore Friday')).toBeNull();
  });
});
