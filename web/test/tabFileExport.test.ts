import { describe, expect, it } from 'vitest';
import { readTabFile, songOfTabFile } from '../src/model/tabFile';
import { exportFileName, safeFileName, toChordPro, toPlainText, toUgMarkup, writeTabFile } from '../src/model/tabFileExport';
import { parseMarkup, serializeMarkup } from '../src/model/tabMarkup';

// Ported from the export cases of the app's TabFileTest and TabFileNamesTest.

/** Markup with sections, lyrics with chords, a line of only chords, and tablature */
const sample = `[Verse 1]
[tab]      {ch:Bb}Even if the {ch:F}sun refused to shine[/tab]
[tab]Even if we {ch:Gm}lived in different {ch:F}times[/tab]

[Chorus]
{ch:C}   {ch:G}

[tab]e|-----0-----|
B|---1---1---|[/tab]
[tab]Outro: {ch:C}[/tab]`;

/** The song `sample` is from */
const song = { songName: 'Even If', artistName: 'Someone', capo: 2 };
/** A tab without a title, artist or capo */
const unnamed = { songName: '', artistName: '', capo: 0 };

/** `content` as the editor writes it */
const canonical = (content: string) => serializeMarkup(parseMarkup(content));

describe('toChordPro', () => {
  it('has a header, sections, inline chords and tablature', () => {
    expect(toChordPro(sample, song)).toBe(`{title: Even If}
{artist: Someone}
{capo: 2}

{comment: Verse 1}
[Bb]Even if the [F]sun refused to shine
Even if we [Gm]lived in different [F]times

{comment: Chorus}
[C]   [G]

{start_of_tab}
e|-----0-----|
B|---1---1---|
{end_of_tab}
Outro: [C]
`);
  });

  it('leaves out capo zero and empty names', () => {
    expect(toChordPro('[tab]{ch:G}Hello[/tab]', unnamed)).toBe('[G]Hello\n');
  });

  it('keeps chord charts lined up as tablature', () => {
    const chart = '[tab]G     3-5-5-4-3-3\nCm    8-10-10-8-8-8[/tab]\n[Intro]';
    const chordPro = toChordPro(chart, unnamed);
    expect(chordPro).toBe('{start_of_tab}\nG     3-5-5-4-3-3\nCm    8-10-10-8-8-8\n{end_of_tab}\n{comment: Intro}\n');
    expect(readTabFile(chordPro).content).toBe(chart);
  });

  it('reads back the same', () => {
    expect(readTabFile(toChordPro(sample, song))).toEqual({ content: canonical(sample), capo: 2 });
    expect(songOfTabFile(toChordPro(sample, song))).toEqual({ title: 'Even If', artist: 'Someone' });
  });
});

describe('toUgMarkup', () => {
  it('puts chords above the lyrics by column', () => {
    expect(toUgMarkup(sample)).toBe(`[Verse 1]
[tab]      [ch]Bb[/ch]          [ch]F[/ch]
      Even if the sun refused to shine[/tab]
[tab]           [ch]Gm[/ch]                 [ch]F[/ch]
Even if we lived in different times[/tab]

[Chorus]
[ch]C[/ch]   [ch]G[/ch]

[tab]e|-----0-----|
B|---1---1---|[/tab]
[tab]       [ch]C[/ch]
Outro:[/tab]`);
  });

  it('spaces out chords that would touch', () => {
    expect(toUgMarkup('[tab]{ch:C}a{ch:G}b[/tab]')).toBe('[tab][ch]C[/ch] [ch]G[/ch]\nab[/tab]');
  });

  it('keeps chords outside tab blocks in place', () => {
    expect(toUgMarkup('Intro: {ch:Bb}-{ch:F}')).toBe('Intro: [ch]Bb[/ch]-[ch]F[/ch]');
  });

  it('reads back the same', () => {
    expect(canonical(readTabFile(toUgMarkup(sample)).content)).toBe(canonical(sample));
  });
});

describe('toPlainText', () => {
  it('is Ultimate Guitar markup without its tags', () => {
    expect(toPlainText(sample)).toBe(`[Verse 1]
      Bb          F
      Even if the sun refused to shine
           Gm                 F
Even if we lived in different times

[Chorus]
C   G

e|-----0-----|
B|---1---1---|
       C
Outro:`);
  });
});

it('writes every text format so it can be read again', () => {
  for (const format of ['chordpro', 'ultimateguitar', 'plaintext'] as const) {
    expect(readTabFile(writeTabFile(format, sample, song)).content.trim(), format).not.toBe('');
  }
});

describe('file names', () => {
  it('replaces what file systems do not allow', () => {
    expect(safeFileName('AC/DC: live?', 'x')).toBe('AC_DC_ live_');
    expect(safeFileName('..Wait... ', 'x')).toBe('Wait');
    expect(safeFileName('CON', 'x')).toBe('_CON');
    for (const name of ['', '  ', '...', '???']) expect(safeFileName(name, 'x'), name).toBe('x');
  });

  it('cuts a long name between characters', () => {
    expect(safeFileName('🎸'.repeat(200), 'x')).toBe('🎸'.repeat(45));
  });

  it('names the song, its artist and the format', () => {
    expect(exportFileName('Creep', 'Radiohead', 'chordpro')).toBe('Creep - Radiohead.cho');
    expect(exportFileName('Creep', '', 'pdf')).toBe('Creep.pdf');
    expect(exportFileName('', '', 'plaintext')).toBe('tab.txt');
  });
});
